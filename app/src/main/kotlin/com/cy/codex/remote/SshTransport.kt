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
                                val network = Socket()
                                networkSocket.set(network)
                                if (!continuation.isActive) {
                                    network.close()
                                    throw IOException("SSH connection cancelled")
                                }
                                network.connect(InetSocketAddress(host, port), 15_000)
                                return network
                            }

                            override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()

                            override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
                        },
                    )
                    session.setConfig("StrictHostKeyChecking", "yes")
                    session.setConfig("PreferredAuthentications", "publickey,password")
                    session.setPassword(credentials.password.toByteArray(Charsets.UTF_8))
                    session.serverAliveInterval = 15_000
                    session.serverAliveCountMax = 4
                    session.connect(15_000)
                    val channel = session.openChannel("exec") as ChannelExec
                    channel.setPty(false)
                    val marker = ByteArray(24).also(SecureRandom()::nextBytes)
                    val markerText = Base64.getUrlEncoder().withoutPadding().encodeToString(marker)
                    channel.setCommand(proxyCommand(profile.codexCommand, markerText))
                    // Drain stderr without retaining shell output or credentials in diagnostics.
                    channel.setErrStream(
                        object : OutputStream() {
                            override fun write(value: Int) = Unit

                            override fun write(
                                bytes: ByteArray,
                                offset: Int,
                                length: Int,
                            ) = Unit
                        },
                    )
                    val input = channel.inputStream
                    val output = channel.outputStream
                    channel.connect(15_000)
                    consumeMarker(input, markerText.toByteArray(Charsets.US_ASCII))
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
        val executable = shellQuote(codexCommand)
        val script =
            $$"""
            set -eu
            PATH="$HOME/.local/bin:$PATH"; export PATH
            command -v $$executable >/dev/null || { echo 'Codex executable not found' >&2; exit 127; }
            control="${CODEX_HOME:-$HOME/.codex}/app-server-control"
            if [ ! -S "$control/app-server-control.sock" ]; then
                (unmask 077; mkdir -p "$control"; nohup $$executable app-server --listen Unix:// </dev/null >>"$control/android-bootstrap.log" 2>&1 &)
                attempt=0
                while [ ! -S "$control/app-server-control.sock" ]; do
                    attempt=$((attempt + 1))
                    [ "$attempt" -lt 100 ] || { echo 'App-server socket unavailable' >&2; exit 1; }
                    sleep 0.1
                done
            fi
            printf '%s' $${shellQuote(marker)}
            exec $$executable app-server proxy
            """.trimIndent()
        val inner = "exec /bin/sh -c ${shellQuote(script)}"
        // The login shell supplies PATH-managed installations; its stdout is marker-delimited.
        return $$"exec \"${SHELL:-/bin/sh}\" -l -i -c $${shellQuote(inner)}"
    }

    internal fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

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
