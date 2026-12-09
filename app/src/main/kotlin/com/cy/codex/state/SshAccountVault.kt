package com.cy.codex.state

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import com.cy.codex.protocol.string
import com.cy.codex.remote.SshCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

internal class SshIdentity(
    val username: String,
    val credentials: SshCredentials,
) {
    fun copyForConnection() =
        SshIdentity(username, SshCredentials(credentials.password, credentials.privateKey?.copyOf(), credentials.passphrase))
}

internal interface AccountVault {
    suspend fun seal(
        account: SshAccount,
        identity: () -> SshIdentity,
    ): SshIdentity

    suspend fun unlock(
        account: SshAccount,
        legacy: () -> SshIdentity,
    ): SshIdentity

    fun remove(id: String)
}

internal class SshAccountVault(
    private val context: Context,
    private val authentication: AccountAuthentication,
) : AccountVault {
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun file(id: String) = AtomicFile(File(context.noBackupFilesDir, "ssh-account-$id"))

    private fun key(
        id: String,
        create: Boolean,
    ) = hardwareAesKey(context, "codex.identity.$id", create, requireBiometric = true)

    override suspend fun seal(
        account: SshAccount,
        identity: () -> SshIdentity,
    ): SshIdentity {
        val cipher =
            withContext(Dispatchers.IO) {
                Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(account.id, true)) }
            }
        val authorized = authentication.authorize(cipher, account.label)
        return withContext(Dispatchers.IO) {
            // Read a legacy credential only after this hardware-backed operation was authorized.
            val value = identity()
            val plaintext =
                buildJsonObject {
                    put("username", value.username)
                    put("password", value.credentials.password)
                    put(
                        "key",
                        value.credentials.privateKey
                            ?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
                            .orEmpty(),
                    )
                    put("passphrase", value.credentials.passphrase)
                }.toString().encodeToByteArray()
            val encrypted =
                try {
                    authorized.doFinal(plaintext)
                } finally {
                    plaintext.fill(0)
                }
            val target = file(account.id)
            val output = target.startWrite()
            try {
                output.write(authorized.iv)
                output.write(encrypted)
                target.finishWrite(output)
            } catch (failure: Exception) {
                target.failWrite(output)
                throw failure
            }
            value
        }
    }

    override suspend fun unlock(
        account: SshAccount,
        legacy: () -> SshIdentity,
    ): SshIdentity {
        if (account.legacyUsername != null && !file(account.id).baseFile.exists()) return seal(account, legacy)
        val (cipher, bytes) =
            withContext(Dispatchers.IO) {
                val bytes = file(account.id).readFully()
                Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(Cipher.DECRYPT_MODE, key(account.id, false), GCMParameterSpec(128, bytes, 0, 12))
                } to bytes
            }
        val authorized = authentication.authorize(cipher, account.label)
        return withContext(Dispatchers.IO) {
            val plaintext = authorized.doFinal(bytes, 12, bytes.size - 12)
            val value =
                try {
                    Json.parseToJsonElement(plaintext.decodeToString()) as JsonObject
                } finally {
                    plaintext.fill(0)
                }
            SshIdentity(
                value.string("username"),
                SshCredentials(
                    value.string("password"),
                    value.string("key").takeIf(String::isNotBlank)?.let { Base64.decode(it, Base64.NO_WRAP) },
                    value.string("passphrase"),
                ),
            )
        }
    }

    override fun remove(id: String) {
        file(id).delete()
        keyStore.deleteEntry("codex.identity.$id")
    }
}
