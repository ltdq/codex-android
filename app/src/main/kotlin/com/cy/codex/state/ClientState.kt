package com.cy.codex.state

import com.cy.codex.remote.SshProfile
import kotlinx.serialization.Serializable

enum class ConnectionStatus { DISCONNECTED, CONNECTING, VERIFYING_HOST, CONNECTED }

data class HostChallenge(
    val host: String,
    val fingerprint: String,
    val changed: Boolean,
    val previousFingerprint: String = "",
)

data class SshAccount(
    val id: String,
    val label: String,
    val legacyUsername: String? = null,
)

data class SshAccountDetails(
    val username: String,
    val usesKey: Boolean,
    val hosts: List<Pair<String, String>>,
)

data class RemoteServer(
    val id: String,
    val name: String,
    val profile: SshProfile,
    val accountId: String = id,
)

data class RemoteDirectory(
    val path: String,
    val folders: List<String>,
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
    val parentThreadId: String? = null,
    val agentName: String? = null,
    val updatedAt: Long = 0,
    val gitBranch: String? = null,
)

data class AgentHistoryPage(
    val items: List<ConversationItem>,
    val olderCursor: String?,
)

internal fun ClientState.descendantsOf(rootId: String): List<ThreadSummary> {
    val children = threads.filter { it.serverId == activeServerId && it.parentThreadId != null }.groupBy { it.parentThreadId }
    val descendants = mutableListOf<ThreadSummary>()
    val parents = ArrayDeque(listOf(rootId))
    while (parents.isNotEmpty()) {
        children[parents.removeFirst()].orEmpty().forEach { thread ->
            descendants += thread
            parents += thread.id
        }
    }
    return descendants.sortedWith(compareByDescending<ThreadSummary> { it.updatedAt }.thenBy { it.id })
}

data class ModelOption(
    val id: String,
    val label: String,
    val efforts: List<String> = emptyList(),
    val defaultEffort: String? = null,
    val isDefault: Boolean = false,
)

@Serializable
data class PlanStep(
    val step: String,
    val status: String,
)

@Serializable
data class TurnPlan(
    val turnId: String,
    val explanation: String?,
    val steps: List<PlanStep>,
    val markdown: String? = null,
)

data class ThreadGoal(
    val objective: String,
    val status: String,
    val tokensUsed: Long,
    val tokenBudget: Long?,
    val timeUsedSeconds: Long,
)

data class ConversationItem(
    val id: String,
    val turnId: String,
    val kind: String,
    val text: String,
    val details: String = "",
    val status: String = "",
    val filePaths: List<String> = emptyList(),
)

data class InputOption(
    val label: String,
    val description: String,
)

data class InputQuestion(
    val id: String,
    val header: String,
    val question: String,
    val options: List<InputOption> = emptyList(),
    val secret: Boolean = false,
    val allowsOther: Boolean = false,
)

data class PendingApproval(
    val id: String,
    val threadId: String,
    val method: String,
    val title: String,
    val details: String,
    val questions: List<InputQuestion> = emptyList(),
    val decisions: List<String> = listOf("accept", "decline", "cancel"),
    val decisionLabels: Map<String, String> = emptyMap(),
    val command: String? = null,
    val itemId: String? = null,
    val turnId: String? = null,
)

data class DeviceLogin(
    val id: String,
    val url: String,
    val code: String,
)

data class ClientState(
    val sshAccounts: List<SshAccount> = emptyList(),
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
    val loginChallenge: DeviceLogin? = null,
    val threads: List<ThreadSummary> = emptyList(),
    val loadedThreadStatuses: Map<String, String> = emptyMap(),
    val selectedThreadId: String? = null,
    val items: List<ConversationItem> = emptyList(),
    val models: List<ModelOption> = emptyList(),
    val selectedModel: String? = null,
    val selectedEffort: String? = null,
    val planMode: Boolean? = null,
    val activeTurnId: String? = null,
    val executionStatus: String = "",
    val busy: Boolean = false,
    val approvals: List<PendingApproval> = emptyList(),
    val hasMore: Boolean = false,
    val hasOlder: Boolean = false,
    val draft: String = "",
    val backgroundConnections: Map<String, ConnectionStatus> = emptyMap(),
    val restoring: Boolean = false,
    val resumeFailed: Boolean = false,
    val plan: TurnPlan? = null,
    val goal: ThreadGoal? = null,
) {
    fun connectionFor(serverId: String): ConnectionStatus =
        if (serverId == activeServerId) connection else backgroundConnections[serverId] ?: ConnectionStatus.DISCONNECTED

    fun canArchiveThread(thread: ThreadSummary): Boolean {
        if (busy || connectionFor(thread.serverId) != ConnectionStatus.CONNECTED) return false
        val activeServer = activeServerId == thread.serverId
        if (activeServer &&
            (approvals.any { it.threadId == thread.id } || (selectedThreadId == thread.id && activeTurnId != null))
        ) {
            return false
        }
        val status = if (activeServer) loadedThreadStatuses[thread.id] ?: thread.status else thread.status
        return status !in setOf("active", "running", "inProgress", "waitingOnApproval", "waitingOnUserInput")
    }
}

interface ClientActions {
    fun saveServer(
        id: String?,
        name: String,
        profile: SshProfile,
        password: String,
        privateKey: ByteArray?,
        passphrase: String,
        accountId: String? = null,
        accountLabel: String? = null,
    )

    suspend fun createSshAccount(
        label: String,
        username: String,
        password: String,
        privateKey: ByteArray?,
        passphrase: String,
    )

    suspend fun viewSshAccount(id: String): SshAccountDetails

    suspend fun removeSshAccount(id: String)

    fun connectServer(id: String)

    fun startLogin()

    fun cancelLogin()

    fun removeServer(id: String)

    suspend fun readDirectory(
        serverId: String,
        path: String? = null,
    ): RemoteDirectory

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

    fun disconnectServer(id: String)

    fun forgetConnection()

    fun refresh()

    fun loadMore()

    fun loadOlder()

    fun selectThread(id: String)

    suspend fun readAgentHistory(
        id: String,
        cursor: String? = null,
    ): AgentHistoryPage

    fun renameThread(name: String)

    fun renameThread(
        serverId: String,
        threadId: String,
        name: String,
    )

    fun archiveThread()

    fun archiveThread(
        serverId: String,
        threadId: String,
    )

    fun newThread()

    fun selectModel(id: String)

    fun selectEffort(effort: String)

    fun updateDraft(text: String)

    fun updateDraft(
        serverId: String,
        threadId: String,
        text: String,
    )

    fun sendDraft(
        serverId: String,
        threadId: String,
    )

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
