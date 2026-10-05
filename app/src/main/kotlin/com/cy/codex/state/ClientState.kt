package com.cy.codex.state

import com.cy.codex.remote.SshProfile

enum class ConnectionStatus { DISCONNECTED, CONNECTING, VERIFYING_HOST, CONNECTED }

data class HostChallenge(
    val host: String,
    val fingerprint: String,
    val changed: Boolean,
)

data class RemoteServer(
    val id: String,
    val name: String,
    val profile: SshProfile,
)

data class ProjectWorkspace(
    val id: String,
    val serverId: String,
    val name: String,
    val cwd: String,
)

data class ThreadSummary(
    val id: String,
    val title: String,
    val preview: String,
    val cwd: String,
    val status: String,
    val serverId: String = "",
)

data class ModelOption(
    val id: String,
    val label: String,
    val efforts: List<String> = emptyList(),
)

data class ConversationItem(
    val id: String,
    val turnId: String,
    val kind: String,
    val text: String,
    val details: String = "",
    val status: String = "",
)

data class InputQuestion(
    val id: String,
    val header: String,
    val question: String,
    val options: List<String> = emptyList(),
    val secret: Boolean = false,
)

data class PendingApproval(
    val id: String,
    val threadId: String,
    val method: String,
    val title: String,
    val details: String,
    val questions: List<InputQuestion> = emptyList(),
    val decisions: List<String> = listOf("accept", "decline", "cancel"),
)

data class ClientState(
    val servers: List<RemoteServer> = emptyList(),
    val projects: List<ProjectWorkspace> = emptyList(),
    val serverSaveRevision: Int = 0,
    val activeServerId: String? = null,
    val selectedProjectId: String? = null,
    val connection: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val profile: SshProfile = SshProfile(host = "", username = ""),
    val cwd: String = "",
    val error: String? = null,
    val hostChallenge: HostChallenge? = null,
    val serverVersion: String = "",
    val account: String = "",
    val requiresLogin: Boolean = false,
    val threads: List<ThreadSummary> = emptyList(),
    val selectedThreadId: String? = null,
    val items: List<ConversationItem> = emptyList(),
    val models: List<ModelOption> = emptyList(),
    val selectedModel: String? = null,
    val selectedEffort: String? = null,
    val activeTurnId: String? = null,
    val executionStatus: String = "",
    val busy: Boolean = false,
    val approvals: List<PendingApproval> = emptyList(),
    val hasMore: Boolean = false,
    val hasOlder: Boolean = false,
    val draft: String = "",
)

interface ClientActions {
    fun saveServer(
        id: String?,
        name: String,
        profile: SshProfile,
        password: String,
        privateKey: ByteArray?,
        passphrase: String,
    )

    fun removeServer(id: String)

    fun openProject(id: String)

    fun createProject(
        serverId: String,
        name: String,
        cwd: String,
        startThread: Boolean = true,
    )

    fun selectProjectThread(
        projectId: String,
        threadId: String,
    )

    fun connect(
        profile: SshProfile,
        cwd: String,
        password: String,
        privateKey: ByteArray?,
        passphrase: String,
    )

    fun trustHost()

    fun rejectHost()

    fun disconnect()

    fun forgetConnection()

    fun refresh()

    fun loadMore()

    fun loadOlder()

    fun selectThread(id: String)

    fun newThread()

    fun selectModel(id: String)

    fun selectEffort(effort: String)

    fun updateDraft(text: String)

    fun send(text: String)

    fun interrupt()

    fun approval(
        id: String,
        decision: String,
    )

    fun answer(
        id: String,
        answers: Map<String, String>,
    )

    fun dismissError()
}
