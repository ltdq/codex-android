package com.cy.codex.state

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import com.cy.codex.protocol.array
import com.cy.codex.protocol.obj
import com.cy.codex.protocol.optional
import com.cy.codex.protocol.string
import com.cy.codex.remote.SshCredentials
import com.cy.codex.remote.SshProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.put
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Credentials are encrypted with a non-exportable Android Keystore key and excluded from backup. */
internal class ConnectionStore(
    context: Context,
) {
    private val preferences = context.getSharedPreferences("connection", Context.MODE_PRIVATE)
    private val directory = context.noBackupFilesDir

    fun initialState(): ClientState {
        migrateLegacy()
        val catalog = Json.parseToJsonElement(preferences.getString("catalog", "{}")!!) as JsonObject
        val servers =
            catalog.array("servers").map { value ->
                val row = value as JsonObject
                val profile = row.obj("profile")
                RemoteServer(
                    row.string("id"),
                    row.string("name"),
                    SshProfile(
                        host = profile.string("host"),
                        port = (profile["port"] as JsonPrimitive).int,
                        username = profile.string("username"),
                        fingerprint = profile.string("fingerprint"),
                        codexCommand = profile.string("command"),
                    ),
                )
            }
        val projects =
            catalog.array("projects").map { value ->
                val row = value as JsonObject
                ProjectWorkspace(row.string("id"), row.string("serverId"), row.string("name"), row.string("cwd"))
            }
        val threads =
            catalog.array("threads").map { value ->
                val row = value as JsonObject
                ThreadSummary(
                    row.string("id"),
                    row.string("title"),
                    row.string("preview"),
                    row.string("cwd"),
                    "",
                    row.string("serverId"),
                )
            }
        val server = servers.find { it.id == catalog.string("activeServer") }
        val project = projects.find { it.id == catalog.string("selectedProject") && it.serverId == server?.id }
        val thread = catalog.optional("selectedThread")?.takeIf { project != null }
        return ClientState(
            servers = servers,
            projects = projects,
            threads = threads,
            activeServerId = server?.id,
            selectedProjectId = project?.id,
            selectedThreadId = thread,
            cwd = project?.cwd.orEmpty(),
            profile = server?.profile ?: SshProfile(host = "", username = ""),
            draft = draft(server?.id, thread),
        )
    }

    fun saveCatalog(state: ClientState) {
        val catalog =
            buildJsonObject {
                state.activeServerId?.let { put("activeServer", it) }
                state.selectedProjectId?.let { put("selectedProject", it) }
                state.selectedThreadId?.let { put("selectedThread", it) }
                put(
                    "servers",
                    JsonArray(
                        state.servers.map { server ->
                            buildJsonObject {
                                put("id", server.id)
                                put("name", server.name)
                                put(
                                    "profile",
                                    buildJsonObject {
                                        put("host", server.profile.host)
                                        put("port", server.profile.port)
                                        put("username", server.profile.username)
                                        put("fingerprint", server.profile.fingerprint)
                                        put("command", server.profile.codexCommand)
                                    },
                                )
                            }
                        },
                    ),
                )
                put(
                    "projects",
                    JsonArray(
                        state.projects.map { project ->
                            buildJsonObject {
                                put("id", project.id)
                                put("serverId", project.serverId)
                                put("name", project.name)
                                put("cwd", project.cwd)
                            }
                        },
                    ),
                )
                put(
                    "threads",
                    JsonArray(
                        state.threads.map { thread ->
                            buildJsonObject {
                                put("id", thread.id)
                                put("serverId", thread.serverId)
                                put("title", thread.title)
                                put("preview", thread.preview)
                                put("cwd", thread.cwd)
                            }
                        },
                    ),
                )
            }
        preferences.edit { putString("catalog", catalog.toString()) }
    }

    fun draft(
        server: String?,
        thread: String?,
    ): String = if (server == null || thread == null) "" else preferences.getString("draft/$server/$thread", "").orEmpty()

    fun saveDraft(
        server: String,
        thread: String,
        value: String,
    ) {
        preferences.edit {
            val key = "draft/$server/$thread"
            if (value.isEmpty()) remove(key) else putString(key, value)
        }
    }

    private fun migrateLegacy() {
        if (preferences.contains("catalog")) return
        val host = preferences.getString("host", "").orEmpty()
        if (host.isBlank()) return
        val profile =
            SshProfile(
                host,
                preferences.getInt("port", 22),
                preferences.getString("username", "").orEmpty(),
                preferences.getString("fingerprint", "").orEmpty(),
                preferences.getString("command", "codex").orEmpty(),
            )
        val server = RemoteServer("legacy", host, profile)
        val cwd =
            preferences.getString("cwd", "").orEmpty().let {
                if (it.isBlank()) "" else it.trimEnd('/').ifBlank { "/" }
            }
        val projects =
            if (cwd.isBlank()) {
                emptyList()
            } else {
                listOf(
                    ProjectWorkspace("legacy-project", server.id, projectName(cwd), cwd),
                )
            }
        val legacyCredentials = File(directory, "ssh-credentials")
        if (legacyCredentials.exists()) check(legacyCredentials.renameTo(credentialsFile(server.id)))
        saveCatalog(ClientState(servers = listOf(server), projects = projects))
        preferences.edit {
            listOf("host", "port", "username", "fingerprint", "command", "cwd", "thread")
                .forEach(::remove)
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("codex.ssh", null) as? SecretKey)?.let { return it }
        return KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec
                        .Builder("codex.ssh", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build(),
                )
            }.generateKey()
    }

    private fun credentialsFile(serverId: String) = File(directory, "ssh-credentials-$serverId")

    fun saveCredentials(
        serverId: String,
        credentials: SshCredentials,
    ) {
        val plaintext =
            buildJsonObject {
                put("password", credentials.password)
                put("key", credentials.privateKey?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty())
                put("passphrase", credentials.passphrase)
            }.toString().toByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes =
            try {
                cipher.doFinal(plaintext)
            } finally {
                plaintext.fill(0)
            }
        val target = credentialsFile(serverId)
        val temporary = File(directory, "${target.name}.tmp")
        temporary.writeBytes(cipher.iv + bytes)
        check(temporary.renameTo(target))
    }

    fun removeCredentials(serverId: String) {
        credentialsFile(serverId).delete()
        preferences.edit {
            preferences.all.keys
                .filter { it.startsWith("draft/$serverId/") }
                .forEach(::remove)
        }
    }

    fun credentials(serverId: String): SshCredentials? {
        val file = credentialsFile(serverId)
        if (!file.exists()) return null
        val bytes = file.readBytes()
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            }
        val plaintext = cipher.doFinal(bytes.copyOfRange(12, bytes.size))
        val value =
            try {
                Json.parseToJsonElement(plaintext.decodeToString()) as JsonObject
            } finally {
                plaintext.fill(0)
            }
        return SshCredentials(
            value.string("password"),
            value.string("key").takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.NO_WRAP) },
            value.string("passphrase"),
        )
    }
}

internal fun projectName(cwd: String): String = cwd.trimEnd('/').substringAfterLast('/').ifBlank { "/" }
