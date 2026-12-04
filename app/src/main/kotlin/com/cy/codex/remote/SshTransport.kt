package com.cy.codex.remote

import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resumeWithException

private const val PREFERRED_KEX =
    "curve25519-sha256,curve25519-sha256@libssh.org,ecdh-sha2-nistp256,ecdh-sha2-nistp384," +
        "ecdh-sha2-nistp521,diffie-hellman-group-exchange-sha256,diffie-hellman-group16-sha512," +
        "diffie-hellman-group18-sha512,diffie-hellman-group14-sha256"

data class SshProfile(
    val host: String,
    val port: Int = 22,
    val username: String,
    val fingerprint: String = "",
    val codexCommand: String = "codex",
) {
    val isValid: Boolean
        get() =
            host.isNotBlank() && host.none { it.isWhitespace() || it == '\u0000' } &&
                port in 1..65535 && username.isNotBlank() && '\u0000' !in username &&
                codexCommand.isNotBlank() && '\u0000' !in codexCommand
}

/** Credentials are transient. The caller owns persistence and must never log this object. */
class SshCredentials(
    val password: String = "",
    val privateKey: ByteArray? = null,
    val passphrase: String = "",
)

class HostKeyRequired(
    val host: String,
    val fingerprint: String,
    val changed: Boolean,
) : IOException(if (changed) "SSH host key changed" else "SSH host key requires verification")

/** Callers validate the profile before connecting. Closing the channel never interrupts a turn. */
object SshTransport {
    init {
        // Android ignores the Java 15+ multi-release JAR classes jsch ships for Ed25519 and X25519.
        JSch.setConfig("ssh-ed25519", "com.cy.codex.remote.AndroidEd25519Signature")
        JSch.setConfig("keypairgen.eddsa", "com.cy.codex.remote.AndroidEd25519KeyPairGen")
        JSch.setConfig("keypairgen_fromprivate.eddsa", "com.cy.codex.remote.AndroidEd25519KeyPairGen")
        JSch.setConfig("xdh", "com.cy.codex.remote.AndroidX25519")
        // jsch implements its ML-KEM and SNTRUP hybrid key exchanges only on top of BouncyCastle.
        JSch.setConfig("kex", PREFERRED_KEX)
    }

    private val scope = CoroutineScope(SupervisorJob())
    private val timer =
        Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "codex-ssh-deadline").apply { isDaemon = true }
        }

    suspend fun connect(
        profile: SshProfile,
        credentials: SshCredentials,
    ): WebSocketConnection {
        return suspendCancellableCoroutine { continuation ->
            val activeSession = AtomicReference<Session?>()
            val networkSocket = AtomicReference<Socket?>()
            val socket = AtomicReference<WebSocketConnection?>()
            val finished = AtomicBoolean()
            val cleanupScheduled = AtomicBoolean()

            fun closeSession() {
                // Closing the socket releases a reader parked on it, but both the close and the JSch
                // teardown can block, so they never run on the caller's thread.
                if (cleanupScheduled.compareAndSet(false, true)) {
                    scope.launch(Dispatchers.IO) {
                        try {
                            networkSocket.get()?.close()
                        } catch (_: IOException) {
                        }
                        activeSession.get()?.disconnect()
                    }
                }
            }
            continuation.invokeOnCancellation {
                finished.set(true)
                socket.get()?.close()
                closeSession()
            }
            val deadline =
                timer.schedule({
                    if (finished.compareAndSet(false, true)) {
                        closeSession()
                        continuation.resumeWithException(IOException("SSH connection timed out after 45 s"))
                    }
                }, 45, TimeUnit.SECONDS)
            scope.launch(Dispatchers.IO) {
                val jsch = JSch()
                val repository = PinnedHostKeyRepository(profile)
                try {
                    jsch.hostKeyRepository = repository
                    credentials.privateKey?.let {
                        jsch.addIdentity(
                            "imported-key",
                            it,
                            null,
                            credentials.passphrase.takeIf(String::isNotEmpty)?.toByteArray(),
                        )
                    }
                    val session = jsch.getSession(profile.username, profile.host, profile.port)
                    activeSession.set(session)
                    if (!continuation.isActive) return@launch
                    session.setSocketFactory(
                        object : SocketFactory {
                            override fun createSocket(
                                host: String,
                                port: Int,
                            ): Socket {
                                var failure: IOException? = null
                                for (address in InetAddress.getAllByName(host)) {
                                    val network = Socket()
                                    networkSocket.set(network)
                                    try {
                                        if (!continuation.isActive) throw IOException("SSH connection cancelled")
                                        network.connect(InetSocketAddress(address, port), 10_000)
                                        return network
                                    } catch (error: IOException) {
                                        network.close()
                                        failure = error
                                    }
                                }
                                throw failure ?: IOException("No SSH address for $host")
                            }

                            override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()

                            override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
                        },
                    )
                    session.setConfig("StrictHostKeyChecking", "yes")
                    session.setConfig("PreferredAuthentications", "publickey,password,keyboard-interactive")
                    if (credentials.password.isNotEmpty()) session.setPassword(credentials.password)
                    session.serverAliveInterval = 15_000
                    session.serverAliveCountMax = 4
                    session.connect(15_000)
                    val channel = session.openChannel("exec") as ChannelExec
                    channel.setPty(false)
                    val marker = ByteArray(24).also(SecureRandom()::nextBytes)
                    val markerText = Base64.getUrlEncoder().withoutPadding().encodeToString(marker)
                    channel.setCommand(proxyCommand(profile.codexCommand, markerText))
                    channel.setErrStream(OutputStream.nullOutputStream())
                    val input = channel.inputStream
                    val output = channel.outputStream
                    channel.connect(15_000)
                    consumeMarker(input, markerText.toByteArray(Charsets.US_ASCII))
                    when (input.read()) {
                        '1'.code -> {
                            throw IOException("Codex executable not found. Set its absolute path in the server settings.")
                        }

                        '2'.code -> {
                            throw IOException(
                                "Cannot start the Codex daemon. Run ‘codex app-server daemon start’ on the server for details.",
                            )
                        }

                        '0'.code -> {
                            Unit
                        }

                        else -> {
                            throw IOException("Remote Codex startup was interrupted")
                        }
                    }
                    val connection = WebSocketConnection(input, output, ::closeSession)
                    socket.set(connection)
                    connection.handshake()
                    deadline.cancel(false)
                    if (finished.compareAndSet(false, true)) {
                        continuation.resume(connection) { _, abandoned, _ -> abandoned.close() }
                    } else {
                        connection.close()
                    }
                } catch (failure: Exception) {
                    deadline.cancel(false)
                    closeSession()
                    if (finished.compareAndSet(false, true)) {
                        continuation.resumeWithException(repository.rejection ?: failure)
                    }
                } finally {
                    jsch.removeAllIdentity()
                    if (!continuation.isActive && socket.get() == null) closeSession()
                }
            }
        }
    }

    internal fun proxyCommand(
        codexCommand: String,
        marker: String,
    ): String {
        // sshd executes this command with the account's shell, which may be fish. Keep the
        // launcher portable and let /bin/sh interpret the script after the login PATH is loaded.
        val script =
            $$"""
            PATH="$PATH:$HOME/.local/bin:$HOME/.bun/bin:$HOME/.npm-global/bin:/opt/homebrew/bin"
            export PATH
            if ! command -v "$1" >/dev/null; then printf '%s1' "$2"; exit 127; fi
            if ! "$1" app-server daemon start </dev/null >/dev/null; then printf '%s2' "$2"; exit 1; fi
            printf '%s0' "$2"
            exec "$1" app-server proxy
            """.trimIndent()
        val inner = "exec /bin/sh -c ${shellQuote(script)} sh ${shellQuote(codexCommand)} ${shellQuote(marker)}"
        return "exec \"\$SHELL\" -lc ${shellQuote(inner)}"
    }

    internal fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    internal fun consumeMarker(
        input: InputStream,
        marker: ByteArray,
    ) {
        val prefix = IntArray(marker.size)
        var matched = 0
        for (i in 1 until marker.size) {
            while (matched > 0 && marker[i] != marker[matched]) matched = prefix[matched - 1]
            if (marker[i] == marker[matched]) matched++
            prefix[i] = matched
        }
        matched = 0
        repeat(64 * 1024) {
            val value = input.read()
            if (value < 0) throw IOException("Remote Codex proxy exited before startup")
            while (matched > 0 && value.toByte() != marker[matched]) matched = prefix[matched - 1]
            if (value.toByte() == marker[matched]) matched++
            if (matched == marker.size) return
        }
        throw IOException("Remote shell output exceeds synchronization limit")
    }
}

internal class PinnedHostKeyRepository(
    private val profile: SshProfile,
) : HostKeyRepository {
    var rejection: HostKeyRequired? = null
        private set

    override fun check(
        host: String,
        key: ByteArray,
    ): Int {
        val fingerprint =
            "SHA256:" +
                Base64.getEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(key),
                )
        if (profile.fingerprint.isNotBlank() &&
            MessageDigest.isEqual(
                profile.fingerprint.toByteArray(),
                fingerprint.toByteArray(),
            )
        ) {
            return HostKeyRepository.OK
        }
        rejection = HostKeyRequired(profile.host, fingerprint, profile.fingerprint.isNotBlank())
        return if (profile.fingerprint.isBlank()) HostKeyRepository.NOT_INCLUDED else HostKeyRepository.CHANGED
    }

    override fun add(
        hostkey: HostKey,
        userInfo: UserInfo?,
    ) = Unit

    override fun remove(
        host: String,
        type: String,
    ) = Unit

    override fun remove(
        host: String,
        type: String,
        key: ByteArray,
    ) = Unit

    override fun getKnownHostsRepositoryID(): String = "Explicit SHA256 host pin"

    override fun getHostKey(): Array<HostKey> = emptyArray()

    override fun getHostKey(
        host: String?,
        type: String?,
    ): Array<HostKey> = emptyArray()
}
