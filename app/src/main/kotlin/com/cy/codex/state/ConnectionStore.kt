package com.cy.codex.state

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import com.cy.codex.protocol.array
import com.cy.codex.protocol.obj
import com.cy.codex.protocol.optional
import com.cy.codex.protocol.string
import com.cy.codex.protocol.threadGoal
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
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Credentials are encrypted with a non-exportable Android Keystore key and excluded from backup. */
internal class ConnectionStore(
    private val context: Context,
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
                    accountId = row.optional("accountId") ?: row.string("id"),
                )
            }
        val accounts =
            if ("accounts" in catalog) {
                catalog.array("accounts").map { value ->
                    val row = value as JsonObject
                    SshAccount(row.string("id"), row.string("label"), row.optional("legacyUsername"))
                }
            } else {
                servers.map { SshAccount(it.id, it.name, it.profile.username) }
            }
        servers.forEach { stageLegacyPin(it.profile) }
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
                    parentThreadId = row.optional("parentThreadId"),
                    agentName = row.optional("agentName"),
                    updatedAt = row.string("updatedAt").toLongOrNull() ?: 0,
                    gitBranch = row.optional("gitBranch"),
                )
            }
        val server = servers.find { it.id == catalog.string("activeServer") }
        val project = projects.find { it.id == catalog.string("selectedProject") && it.serverId == server?.id }
        val thread = catalog.optional("selectedThread")?.takeIf { project != null }
        return ClientState(
            servers = servers,
            sshAccounts = accounts,
            projects = projects,
            threads = threads,
            activeServerId = server?.id,
            selectedProjectId = project?.id,
            cwd = project?.cwd.orEmpty(),
            profile = server?.profile ?: SshProfile(host = "", username = ""),
        ).let { restoreThread(it, thread) }
    }

    fun restoreThread(
        state: ClientState,
        threadId: String?,
    ): ClientState {
        val server = state.activeServerId
        if (threadId == null) return state.copy(selectedThreadId = null, draft = "", planMode = null, plan = null, goal = null)
        val key = "$server/$threadId"
        return state.copy(
            selectedThreadId = threadId,
            planMode = null,
            draft = draft(server, threadId),
            plan = plan(server, threadId),
            goal = preferences.getString("goal/$key", null)?.let { (Json.parseToJsonElement(it) as JsonObject).threadGoal() },
        )
    }

    fun plan(
        server: String?,
        thread: String,
    ): TurnPlan? = preferences.getString("plan/$server/$thread", null)?.let { Json.decodeFromString<TurnPlan>(it) }

    fun savePlan(
        server: String,
        thread: String,
        plan: TurnPlan?,
    ) {
        preferences.edit { putString("plan/$server/$thread", plan?.let { Json.encodeToString(it) }) }
    }

    fun saveGoal(
        server: String,
        thread: String,
        goal: JsonObject?,
    ) {
        preferences.edit { putString("goal/$server/$thread", goal?.toString()) }
    }

    fun saveCatalog(state: ClientState) {
        val catalog =
            buildJsonObject {
                state.activeServerId?.let { put("activeServer", it) }
                state.selectedProjectId?.let { put("selectedProject", it) }
                state.selectedThreadId?.let { put("selectedThread", it) }
                put(
                    "accounts",
                    JsonArray(
                        state.sshAccounts.map { account ->
                            buildJsonObject {
                                put("id", account.id)
                                put("label", account.label)
                                account.legacyUsername?.let { put("legacyUsername", it) }
                            }
                        },
                    ),
                )
                put(
                    "servers",
                    JsonArray(
                        state.servers.map { server ->
                            buildJsonObject {
                                put("id", server.id)
                                put("name", server.name)
                                put("accountId", server.accountId)
                                put(
                                    "profile",
                                    buildJsonObject {
                                        put("host", server.profile.host)
                                        put("port", server.profile.port)
                                        put("username", server.profile.username)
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
                                thread.parentThreadId?.let { put("parentThreadId", it) }
                                thread.agentName?.let { put("agentName", it) }
                                put("updatedAt", thread.updatedAt)
                                thread.gitBranch?.let { put("gitBranch", it) }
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
        stageLegacyPin(profile)
        saveCatalog(
            ClientState(servers = listOf(server), projects = projects, sshAccounts = listOf(SshAccount(server.id, host, profile.username))),
        )
        preferences.edit {
            listOf("host", "port", "username", "fingerprint", "command", "cwd", "thread")
                .forEach(::remove)
        }
    }

    private fun stageLegacyPin(profile: SshProfile) {
        val address = hostKey(profile)
        if (profile.fingerprint.isNotEmpty() && !preferences.contains("pin/$address") && !preferences.contains("known-host/$address")) {
            preferences.edit { putString("known-host/$address", profile.fingerprint) }
        }
    }

    fun knownHost(profile: SshProfile): String {
        val address = hostKey(profile)
        val encoded = preferences.getString("pin/$address", null)
        if (encoded == null) {
            val legacy = preferences.getString("known-host/$address", null) ?: return ""
            trustHost(profile, legacy)
            return legacy
        }
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, hostKeyEncryptionKey(false), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(address.encodeToByteArray())
        return cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }

    fun trustHost(
        profile: SshProfile,
        fingerprint: String,
    ) {
        val address = hostKey(profile)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, hostKeyEncryptionKey(true))
        cipher.updateAAD(address.encodeToByteArray())
        val encoded = Base64.encodeToString(cipher.iv + cipher.doFinal(fingerprint.encodeToByteArray()), Base64.NO_WRAP)
        preferences.edit {
            putString("pin/$address", encoded)
            remove("known-host/$address")
        }
    }

    private fun hostKeyEncryptionKey(create: Boolean) = hardwareAesKey(context, "codex.known-hosts", create, requireBiometric = false)

    private fun hostKey(profile: SshProfile) = "${profile.host.removeSurrounding("[", "]").trimEnd('.').lowercase()}/${profile.port}"

    private fun credentialsFile(accountId: String) = File(directory, "ssh-credentials-$accountId")

    fun removeLegacyCredentials(id: String) {
        credentialsFile(id).delete()
    }

    fun removeThreadData(serverId: String) {
        preferences.edit {
            preferences.all.keys
                .filter { it.startsWith("draft/$serverId/") || it.startsWith("plan/$serverId/") || it.startsWith("goal/$serverId/") }
                .forEach(::remove)
        }
    }

    fun legacyCredentials(serverId: String): SshCredentials? {
        val file = credentialsFile(serverId)
        if (!file.exists()) return null
        val bytes = file.readBytes()
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(
                    Cipher.DECRYPT_MODE,
                    KeyStore
                        .getInstance("AndroidKeyStore")
                        .apply {
                            load(null)
                        }.getKey("codex.ssh", null) as SecretKey,
                    GCMParameterSpec(128, bytes.copyOfRange(0, 12)),
                )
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
