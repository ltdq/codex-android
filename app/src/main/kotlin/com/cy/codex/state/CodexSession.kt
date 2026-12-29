package com.cy.codex.state

import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.SessionService
import com.cy.codex.protocol.ConversationReducer
import com.cy.codex.protocol.RpcClient
import com.cy.codex.protocol.RpcEvent
import com.cy.codex.protocol.array
import com.cy.codex.protocol.collaborationMode
import com.cy.codex.protocol.conversationItem
import com.cy.codex.protocol.display
import com.cy.codex.protocol.latestHistoryPlan
import com.cy.codex.protocol.obj
import com.cy.codex.protocol.optional
import com.cy.codex.protocol.proposedPlan
import com.cy.codex.protocol.string
import com.cy.codex.protocol.threadGoal
import com.cy.codex.protocol.threadStatus
import com.cy.codex.protocol.threadSummary
import com.cy.codex.protocol.turnPlan
import com.cy.codex.remote.HostKeyRequired
import com.cy.codex.remote.SshCredentials
import com.cy.codex.remote.SshProfile
import com.cy.codex.remote.SshTransport
import com.cy.codex.remote.WebSocketConnection
import com.cy.codex.remote.serverDnsFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.UnknownHostException
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

class CodexSession internal constructor(
    private val application: CodexApplication,
    connectTransport: suspend (SshProfile, SshCredentials) -> WebSocketConnection = { profile, credentials ->
        SshTransport.connect(application, profile, credentials)
    },
    private val prepareConnection: suspend () -> Unit = {
        SessionService.start(application)
        application.localNetworkPermission.beforeFirstConnection()
    },
) : ClientActions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = ConnectionStore(application)
    private val vault get() = application.sshAccountVault
    private val mutableState = MutableStateFlow(store.initialState())
    val state = mutableState.asStateFlow()
    private var rpc: RpcClient? = null
    private var connectionJob: Job? = null
    private var goalRead: Job? = null
    private val operationScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private var reconnectJob: Job? = null
    private val links = ServerLinks(scope, store, connectTransport, ::onServerEvent)
    private val warming = mutableMapOf<String, Job>()
    private var startupJob: Job? = null
    private val startupServers = state.value.servers.mapTo(mutableSetOf()) { it.id }
    private var restored = false
    private var identity: SshIdentity? = null
    private var generation = 0
    private var retryCount = 0
    private var cursor: String? = null
    private var historyCursor: String? = null
    private var modelProvider: String? = null
    private val reducer = ConversationReducer()
    private val agentActivityTypes = setOf("collabAgentToolCall", "subAgentActivity")
    private val requests = mutableMapOf<String, RpcEvent.ServerRequest>()
    private var hydratingThread: String? = null
    private val deferredNotifications = ArrayList<Pair<String, JsonObject>>()
    private val closedTurns = mutableSetOf<String>()

    private fun message(id: Int) = application.getString(id)

    private sealed interface ProjectAction {
        data object Browse : ProjectAction

        data object CreateThread : ProjectAction

        data class Resume(
            val threadId: String,
        ) : ProjectAction
    }

    private var pendingAction: ProjectAction? = null

    override fun saveServer(
        id: String?,
        name: String,
        profile: SshProfile,
        password: String,
        privateKey: ByteArray?,
        passphrase: String,
        accountId: String?,
        accountLabel: String?,
    ) {
        if (state.value.busy) {
            privateKey?.fill(0)
            return
        }
        scope.launch {
            mutableState.update { it.copy(busy = true, error = null) }
            try {
                saveServerProfile(id, name, profile, password, privateKey, passphrase, accountId, accountLabel)
                mutableState.update { it.copy(serverSaveRevision = it.serverSaveRevision + 1) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(error = error.localizedMessage ?: message(R.string.ssh_key_unavailable)) }
            } finally {
                privateKey?.fill(0)
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun unlock(account: SshAccount): SshIdentity {
        val value =
            vault.unlock(account) {
                SshIdentity(
                    requireNotNull(account.legacyUsername) { message(R.string.ssh_key_unavailable) },
                    requireNotNull(store.legacyCredentials(account.id)) { message(R.string.client_credentials_required) },
                )
            }
        if (account.legacyUsername != null) {
            mutableState.update { state ->
                state.copy(
                    sshAccounts = state.sshAccounts.map { if (it.id == account.id) it.copy(legacyUsername = null) else it },
                    servers =
                        state.servers.map {
                            if (it.accountId == account.id) it.copy(profile = it.profile.copy(username = "")) else it
                        },
                )
            }
            store.saveCatalog(state.value)
            store.removeLegacyCredentials(account.id)
        }
        return value
    }

    private suspend fun newAccount(
        label: String,
        username: String,
        credentials: SshCredentials,
    ): SshAccount {
        require(label.isNotBlank() && username.isNotBlank() && '\u0000' !in username)
        require(credentials.password.isNotEmpty() || credentials.privateKey != null) { message(R.string.client_credentials_required) }
        val account = SshAccount(UUID.randomUUID().toString(), label.trim())
        try {
            vault.seal(account) { SshIdentity(username, credentials) }
        } catch (failure: Exception) {
            vault.remove(account.id)
            throw failure
        }
        return account
    }

    override suspend fun createSshAccount(
        label: String,
        username: String,
        password: String,
        privateKey: ByteArray?,
        passphrase: String,
    ) {
        try {
            val account = newAccount(label, username, SshCredentials(password, privateKey, passphrase))
            mutableState.update { it.copy(sshAccounts = it.sshAccounts + account) }
            store.saveCatalog(state.value)
        } finally {
            privateKey?.fill(0)
        }
    }

    override suspend fun viewSshAccount(id: String): SshAccountDetails {
        val account = state.value.sshAccounts.first { it.id == id }
        val identity = unlock(account)
        val servers = state.value.servers.filter { it.accountId == id }
        val hosts =
            withContext(Dispatchers.IO) {
                servers.map { it.profile.address to store.knownHost(it.profile) }.distinct()
            }
        identity.credentials.privateKey?.fill(0)
        return SshAccountDetails(identity.username, identity.credentials.privateKey != null, hosts)
    }

    override suspend fun removeSshAccount(id: String) {
        require(state.value.servers.none { it.accountId == id }) { message(R.string.ssh_account_in_use) }
        mutableState.update { it.copy(sshAccounts = it.sshAccounts.filterNot { row -> row.id == id }) }
        store.saveCatalog(state.value)
        vault.remove(id)
        store.removeLegacyCredentials(id)
    }

    private suspend fun saveServerProfile(
        id: String?,
        name: String,
        profile: SshProfile,
        password: String,
        privateKey: ByteArray?,
        passphrase: String,
        accountId: String? = null,
        accountLabel: String? = null,
    ): RemoteServer {
        val previous = state.value.servers.find { it.id == id }
        val supplied = password.isNotEmpty() || privateKey != null
        val account =
            if (supplied) {
                require(name.isNotBlank() && profile.isValid) { message(R.string.client_invalid_profile) }
                newAccount(accountLabel ?: name, profile.username, SshCredentials(password, privateKey, passphrase))
            } else {
                val saved =
                    state.value.sshAccounts.firstOrNull { it.id == (accountId ?: previous?.accountId) }
                        ?: error(message(R.string.client_credentials_required))
                val identity = unlock(saved)
                identity.credentials.privateKey?.fill(0)
                require(name.isNotBlank() && profile.copy(username = identity.username).isValid) {
                    message(R.string.client_invalid_profile)
                }
                saved
            }
        val server =
            RemoteServer(
                id ?: UUID.randomUUID().toString(),
                name.trim(),
                profile.copy(username = "", fingerprint = ""),
                account.id,
            )
        val endpointChanged =
            previous != null && (
                previous.profile.copy(username = "", fingerprint = "") != server.profile ||
                    previous.accountId != account.id
            )
        if (endpointChanged) disconnectServer(server.id)
        if (state.value.activeServerId == server.id && endpointChanged) {
            clearConversation()
            mutableState.update { it.copy(busy = true) }
        }
        mutableState.update { state ->
            state.copy(
                servers = state.servers.filterNot { it.id == server.id } + server,
                sshAccounts = if (supplied) state.sshAccounts + account else state.sshAccounts,
                threads = if (endpointChanged) state.threads.filterNot { it.serverId == server.id } else state.threads,
            )
        }
        store.saveCatalog(state.value)
        return server
    }

    override fun removeServer(id: String) {
        if (state.value.busy) return
        disconnectServer(id)
        if (state.value.activeServerId == id) {
            clearConversation()
            mutableState.update {
                it.copy(
                    activeServerId = null,
                    selectedProjectId = null,
                    profile = SshProfile(host = "", username = ""),
                    cwd = "",
                )
            }
        }
        store.removeThreadData(id)
        mutableState.update {
            it.copy(
                servers = it.servers.filterNot { server -> server.id == id },
                projects = it.projects.filterNot { project -> project.serverId == id },
                threads = it.threads.filterNot { thread -> thread.serverId == id },
            )
        }
        store.saveCatalog(state.value)
    }

    override fun createProject(
        serverId: String,
        name: String,
        cwd: String,
        startThread: Boolean,
    ) {
        if (state.value.busy) return
        if (state.value.servers.none { it.id == serverId }) return
        if (!cwd.startsWith('/') || '\u0000' in cwd) {
            mutableState.update { it.copy(error = message(R.string.client_absolute_cwd)) }
            return
        }
        val directory = cwd.trimEnd('/').ifBlank { "/" }
        val project =
            state.value.projects.find { it.serverId == serverId && it.cwd == directory }
                ?: ProjectWorkspace(
                    UUID.randomUUID().toString(),
                    serverId,
                    name.trim().ifBlank { projectName(directory) },
                    directory,
                ).also { project ->
                    mutableState.update { it.copy(projects = it.projects + project, error = null) }
                    store.saveCatalog(state.value)
                }
        if (startThread) activate(project, ProjectAction.CreateThread)
    }

    override suspend fun readDirectory(
        serverId: String,
        path: String?,
    ): RemoteDirectory {
        val link = links[serverId] ?: throw IOException(message(R.string.client_disconnected))
        val directory = path ?: "/home/${link.identity.username}"
        require(directory.startsWith('/') && '\u0000' !in directory) { message(R.string.client_absolute_cwd) }
        val result = link.client.request("fs/readDirectory", buildJsonObject { put("path", directory) }) as JsonObject
        return withContext(Dispatchers.Default) {
            val folders =
                result
                    .array("entries")
                    .mapNotNull { entry ->
                        val row = entry as JsonObject
                        row.optional("fileName")?.takeIf { row.string("isDirectory") == "true" }
                    }.sortedWith(String.CASE_INSENSITIVE_ORDER)
            RemoteDirectory(directory, folders)
        }
    }

    override fun openProject(id: String) {
        state.value.projects
            .find { it.id == id }
            ?.let { activate(it, ProjectAction.Browse) }
    }

    override fun selectProjectThread(
        projectId: String,
        threadId: String,
    ) {
        val project = state.value.projects.find { it.id == projectId } ?: return
        if (state.value.threads.none {
                it.serverId == project.serverId && it.cwd == project.cwd && it.id == threadId
            }
        ) {
            return
        }
        val current = state.value
        if (current.activeServerId == project.serverId && current.selectedThreadId == threadId &&
            current.connection == ConnectionStatus.CONNECTED && !current.resumeFailed
        ) {
            return
        }
        activate(project, ProjectAction.Resume(threadId))
    }

    override fun connectServer(id: String) {
        val state = state.value
        val server = state.servers.find { it.id == id } ?: return
        val project = state.projects.find { it.id == state.selectedProjectId && it.serverId == id }
        val action = if (state.activeServerId == id) state.selectedThreadId?.let(ProjectAction::Resume) else null
        activateServer(server, project, action ?: ProjectAction.Browse)
    }

    private fun activate(
        project: ProjectWorkspace,
        action: ProjectAction,
    ) {
        val server = state.value.servers.find { it.id == project.serverId } ?: return
        activateServer(server, project, action)
    }

    private fun activateServer(
        server: RemoteServer,
        project: ProjectWorkspace?,
        action: ProjectAction,
    ) {
        val threadId = (action as? ProjectAction.Resume)?.threadId
        val current = state.value
        if (current.busy && !current.restoring) return
        if (threadId != null && current.activeServerId == server.id && current.selectedThreadId == threadId &&
            current.connection == ConnectionStatus.DISCONNECTED
        ) {
            pendingAction = action
            retryCount = 0
            openConnection()
            return
        }
        if (current.activeServerId == server.id && current.restoring && current.connection == ConnectionStatus.CONNECTING) {
            pendingAction = action
            if (threadId != current.selectedThreadId) clearConversation()
            mutableState.update {
                store.restoreThread(it.copy(selectedProjectId = project?.id, cwd = project?.cwd.orEmpty()), threadId)
            }
            store.saveCatalog(state.value)
            return
        }
        if (current.activeServerId == server.id && current.connection == ConnectionStatus.CONNECTED && !current.restoring) {
            if (current.selectedProjectId != project?.id && action !is ProjectAction.Resume) clearConversation()
            mutableState.update { it.copy(selectedProjectId = project?.id, cwd = project?.cwd.orEmpty()) }
            store.saveCatalog(state.value)
            operation { runProjectAction(it, action) }
            return
        }
        val previous = current.activeServerId
        if (previous != null && current.restoring && current.connection == ConnectionStatus.CONNECTING) {
            startupServers.add(previous)
        }
        startupServers.remove(server.id)
        warming.remove(server.id)?.cancel()
        val sameAccount = current.servers.find { it.id == previous }?.accountId == server.accountId
        val authorizedLogin = if (sameAccount) identity?.copyForConnection() else null
        val keepPrevious = current.connection == ConnectionStatus.CONNECTED
        leaveActiveServer(keepPrevious)
        identity = authorizedLogin
        clearConversation()
        cursor = null
        mutableState.update {
            ClientState(
                servers = it.servers,
                sshAccounts = it.sshAccounts,
                projects = it.projects,
                threads = it.threads,
                serverSaveRevision = it.serverSaveRevision,
                activeServerId = server.id,
                backgroundConnections = it.backgroundConnections - server.id,
                selectedProjectId = project?.id,
                profile = server.profile,
                cwd = project?.cwd.orEmpty(),
            ).let { next -> store.restoreThread(next, threadId) }
        }
        store.saveCatalog(state.value)
        pendingAction = action
        retryCount = 0
        openConnection()
    }

    private suspend fun runProjectAction(
        client: RpcClient,
        action: ProjectAction,
    ) {
        when (action) {
            ProjectAction.Browse -> {
                listThreads(client, false)
            }

            ProjectAction.CreateThread -> {
                if (state.value.requiresLogin) pendingAction = action else startThread(client)
            }

            is ProjectAction.Resume -> {
                resume(client, action.threadId)
            }
        }
    }

    private fun resetHistory() {
        publishJob?.cancel()
        reducer.clear()
        closedTurns.clear()
        historyCursor = null
    }

    private fun selectLocalThread(id: String?) {
        resetHistory()
        mutableState.update {
            store.restoreThread(it, id).copy(
                items = emptyList(),
                activeTurnId = null,
                executionStatus = "",
                hasOlder = false,
                selectedModel = null,
                selectedEffort = null,
                resumeFailed = false,
            )
        }
    }

    private fun clearConversation() {
        modelProvider = null
        hydratingThread = null
        deferredNotifications.clear()
        selectLocalThread(null)
    }

    override fun connect(
        profile: SshProfile,
        cwd: String,
        password: String,
        privateKey: ByteArray?,
        passphrase: String,
    ) {
        if (state.value.busy) {
            privateKey?.fill(0)
            return
        }
        scope.launch {
            mutableState.update { it.copy(busy = true, error = null) }
            try {
                require(cwd.isBlank() || cwd.startsWith('/')) { message(R.string.client_absolute_cwd) }
                val existing =
                    state.value.servers.firstOrNull { candidate ->
                        if (!candidate.profile.host.equals(profile.host, ignoreCase = true) || candidate.profile.port != profile.port) {
                            return@firstOrNull false
                        }
                        val account = state.value.sshAccounts.first { it.id == candidate.accountId }
                        val username =
                            account.legacyUsername ?: unlock(account).let { login ->
                                login.credentials.privateKey?.fill(0)
                                login.username
                            }
                        username == profile.username
                    }
                val server =
                    saveServerProfile(
                        existing?.id,
                        existing?.name ?: profile.host,
                        profile,
                        password,
                        privateKey,
                        passphrase,
                    )
                val directory = cwd.ifBlank { "/" }.trimEnd('/').ifBlank { "/" }
                val project =
                    state.value.projects.find { it.serverId == server.id && it.cwd == directory }
                        ?: ProjectWorkspace(UUID.randomUUID().toString(), server.id, projectName(directory), directory)
                            .also { project -> mutableState.update { it.copy(projects = it.projects + project) } }
                store.saveCatalog(state.value)
                mutableState.update { it.copy(busy = false) }
                activate(project, ProjectAction.Browse)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(error = error.message, busy = false) }
            } finally {
                privateKey?.fill(0)
            }
        }
    }

    fun restoreConnections() {
        if (restored) return
        restored = true
        val current = state.value
        if (current.busy || current.connection != ConnectionStatus.DISCONNECTED) return
        val server = current.servers.firstOrNull { it.id == current.activeServerId } ?: current.servers.firstOrNull() ?: return
        startupServers.remove(server.id)
        mutableState.update { it.copy(activeServerId = server.id, profile = server.profile) }
        openConnection(restoring = true)
    }

    private fun openConnection(restoring: Boolean = false) {
        val epoch = ++generation
        val previousStartup = startupJob
        previousStartup?.cancel()
        connectionJob =
            scope.launch {
                mutableState.update {
                    it
                        .copy(
                            connection = ConnectionStatus.CONNECTING,
                            loadedThreadStatuses = emptyMap(),
                            busy = !restoring,
                            restoring = restoring,
                            hostChallenge = null,
                            loginChallenge = null,
                            approvals = emptyList(),
                        )
                }
                requests.clear()
                val serverId = requireNotNull(state.value.activeServerId)
                val server = state.value.servers.first { it.id == serverId }
                try {
                    previousStartup?.join()
                    if (retryCount == 0) prepareConnection()
                    val existing = links[serverId]
                    val login =
                        try {
                            identity ?: existing?.identity?.copyForConnection()
                                ?: unlock(state.value.sshAccounts.first { it.id == server.accountId })
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            warmStartupServers(server.accountId, null)
                            throw error
                        }
                    identity = login
                    warmStartupServers(server.accountId, login)
                    val link = existing ?: links.open(server, login)
                    val client = link.client
                    rpc = client
                    mutableState.update {
                        it.copy(connection = ConnectionStatus.CONNECTED, serverVersion = link.version, error = null, busy = true)
                    }
                    val pending = link.pendingRequests.values.toList()
                    link.pendingRequests.clear()
                    for (request in pending) handleRequest(request, client)
                    loadThreadStatuses()
                    store.saveCatalog(state.value)
                    try {
                        readAccount(client)
                        loadModels(client)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        mutableState.update { it.copy(error = error.message) }
                    }
                    try {
                        listThreads(client, false)
                        val action = pendingAction
                        pendingAction = null
                        when {
                            action != null && action != ProjectAction.Browse -> runProjectAction(client, action)
                            action == null -> state.value.selectedThreadId?.let { resume(client, it) }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        mutableState.update { it.copy(error = error.message) }
                    }
                    retryCount = 0
                    mutableState.update { it.copy(busy = false) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (challenge: HostKeyRequired) {
                    if (generation == epoch) {
                        mutableState.update {
                            it.copy(
                                connection = ConnectionStatus.VERIFYING_HOST,
                                busy = false,
                                hostChallenge =
                                    HostChallenge(
                                        challenge.host,
                                        challenge.fingerprint,
                                        challenge.changed,
                                        challenge.previousFingerprint,
                                    ),
                            )
                        }
                    }
                } catch (error: Exception) {
                    if (generation == epoch) {
                        pendingAction = null
                        generation++
                        state.value.activeServerId?.let(links::close)
                        rpc = null
                        val status = if (retryCount > 0) scheduleReconnect() else ConnectionStatus.DISCONNECTED
                        if (status == ConnectionStatus.DISCONNECTED) {
                            identity?.credentials?.privateKey?.fill(0)
                            identity = null
                        }
                        mutableState.update {
                            it
                                .copy(
                                    connection = status,
                                    loadedThreadStatuses = emptyMap(),
                                    loginChallenge = null,
                                    activeTurnId = null,
                                    executionStatus = "",
                                    approvals = emptyList(),
                                    busy = false,
                                    restoring = false,
                                    error =
                                        if (error is UnknownHostException) {
                                            application.serverDnsFailure(server.profile.host)
                                        } else {
                                            error.message ?: error.javaClass.simpleName
                                        },
                                )
                        }
                    }
                } finally {
                    if (generation == epoch && restoring) mutableState.update { it.copy(restoring = false) }
                }
            }
    }

    private fun setBackgroundStatus(
        id: String,
        status: ConnectionStatus,
    ) {
        mutableState.update {
            val statuses = it.backgroundConnections
            it.copy(backgroundConnections = if (status == ConnectionStatus.DISCONNECTED) statuses - id else statuses + (id to status))
        }
    }

    private fun warmStartupServers(
        accountId: String,
        login: SshIdentity?,
    ) {
        val groups =
            state.value.servers
                .filter { it.id in startupServers && it.id != state.value.activeServerId }
                .sortedBy { it.accountId != accountId }
                .groupBy { it.accountId }
        if (groups.isEmpty()) return
        val sharedLogin = if (accountId in groups) login?.copyForConnection() else null
        startupJob =
            scope.launch {
                for ((owner, servers) in groups) {
                    if (owner == accountId && sharedLogin == null) continue
                    warmAccountServers(owner, servers, sharedLogin.takeIf { owner == accountId })
                }
            }
    }

    private suspend fun warmAccountServers(
        accountId: String,
        servers: List<RemoteServer>,
        initialLogin: SshIdentity?,
    ) = coroutineScope {
        var login = initialLogin
        try {
            for (server in servers) {
                if (server.id !in startupServers) continue
                val job =
                    launch {
                        setBackgroundStatus(server.id, ConnectionStatus.CONNECTING)
                        try {
                            val authorized = login ?: unlock(state.value.sshAccounts.first { it.id == accountId }).also { login = it }
                            val link = links[server.id] ?: links.open(server, authorized)
                            setBackgroundStatus(server.id, ConnectionStatus.CONNECTED)
                            val page = threadListPage(link.client, null)
                            val threads = page.array("data").filterIsInstance<JsonObject>().map { scopedSummary(it, server.id) }
                            mutableState.update { it.copy(threads = mergeThreads(it.threads, threads, server.id, append = false)) }
                            saveThreads()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            // A declined biometric prompt applies to every host sharing that account.
                            if (login == null) servers.forEach { startupServers.remove(it.id) }
                        } finally {
                            if (links[server.id] == null) setBackgroundStatus(server.id, ConnectionStatus.DISCONNECTED)
                        }
                    }
                warming[server.id] = job
                try {
                    job.join()
                    startupServers.remove(server.id)
                } finally {
                    warming.remove(server.id)
                }
            }
        } finally {
            login?.credentials?.privateKey?.fill(0)
        }
    }

    private suspend fun onServerEvent(
        serverId: String,
        link: ServerLink,
        event: RpcEvent,
    ) {
        if (rpc === link.client) {
            processEvent(event, link.client)
            return
        }
        when (event) {
            is RpcEvent.Disconnected -> {
                setBackgroundStatus(serverId, ConnectionStatus.DISCONNECTED)
            }

            is RpcEvent.ServerRequest -> {
                if (event.method == "currentTime/read") {
                    link.client.respond(event.id, buildJsonObject { put("currentTimeAt", System.currentTimeMillis() / 1000) })
                } else {
                    link.pendingRequests[event.id.toString()] = event
                }
            }

            is RpcEvent.Notification -> {
                updateThreadSummary(serverId, event.method, event.params)
                if (event.method == "serverRequest/resolved") link.pendingRequests.remove(event.params["requestId"].toString())
                if (event.method == "turn/completed") {
                    val threadId = event.params.string("threadId")
                    val turnId = event.params.obj("turn").string("id")
                    link.pendingRequests.entries.removeAll {
                        it.value.params.string("threadId") == threadId && it.value.params.string("turnId") == turnId
                    }
                }
            }
        }
    }

    private suspend fun readAccount(client: RpcClient) {
        val account = client.request("account/read", buildJsonObject { put("refreshToken", false) }) as JsonObject
        val requiresLogin =
            account["requiresOpenaiAuth"] == JsonPrimitive(true) &&
                (account["account"] == null || account["account"] == JsonNull)
        mutableState.update {
            it
                .copy(
                    account = account.obj("account").optional("email") ?: account.obj("account").string("type"),
                    requiresLogin = requiresLogin,
                )
        }
    }

    private fun selectProvider(provider: String?) {
        if (modelProvider == provider) return
        modelProvider = provider
        operation(independent = true) { loadModels(it) }
    }

    private suspend fun loadModels(client: RpcClient) {
        val provider = modelProvider
        val modelList = mutableListOf<ModelOption>()
        var modelCursor: String? = null
        do {
            val models =
                client
                    .request(
                        "model/list",
                        buildJsonObject {
                            put("limit", 100)
                            provider?.let { put("modelProvider", it) }
                            modelCursor?.let { put("cursor", it) }
                        },
                    ) as JsonObject
            modelList +=
                models.array("data").mapNotNull { value ->
                    (value as? JsonObject)?.let {
                        ModelOption(
                            it.optional("model") ?: it.string("id"),
                            it.optional("displayName") ?: it.optional("model") ?: it.string("id"),
                            it.array("supportedReasoningEfforts").mapNotNull { effort ->
                                (effort as? JsonObject)?.optional("reasoningEffort")
                            },
                            defaultEffort = it.optional("defaultReasoningEffort"),
                            isDefault = it["isDefault"] == JsonPrimitive(true),
                        )
                    }
                }
            modelCursor = models.optional("nextCursor")
        } while (modelCursor != null)
        if (provider == modelProvider) mutableState.update { it.copy(models = modelList) }
    }

    override fun startLogin() =
        operation { client ->
            val response = client.request("account/login/start", buildJsonObject { put("type", "chatgptDeviceCode") }) as JsonObject
            val url = response.string("verificationUrl")
            require(java.net.URI(url).scheme == "https") { message(R.string.login_invalid_url) }
            mutableState.update { it.copy(loginChallenge = DeviceLogin(response.string("loginId"), url, response.string("userCode"))) }
        }

    override fun cancelLogin() =
        operation { client ->
            val id = state.value.loginChallenge?.id ?: return@operation
            client.request("account/login/cancel", buildJsonObject { put("loginId", id) })
            mutableState.update { it.copy(loginChallenge = null) }
        }

    override fun trustHost() {
        val challenge = state.value.hostChallenge ?: return
        retryCount = 0
        val profile = state.value.profile
        mutableState.update { it.copy(hostChallenge = null, busy = true) }
        connectionJob =
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { store.trustHost(profile, challenge.fingerprint) }
                    openConnection()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    disconnect()
                    mutableState.update { it.copy(error = error.localizedMessage) }
                }
            }
    }

    override fun rejectHost() {
        disconnect()
    }

    override fun disconnectServer(id: String) {
        startupServers.remove(id)
        warming.remove(id)?.cancel()
        if (id == state.value.activeServerId) {
            disconnect()
        } else {
            links.close(id)
            setBackgroundStatus(id, ConnectionStatus.DISCONNECTED)
        }
    }

    fun disconnectAll() {
        startupServers.clear()
        startupJob?.cancel()
        state.value.servers.forEach { disconnectServer(it.id) }
    }

    override fun disconnect() = leaveActiveServer(keepLink = false)

    private fun leaveActiveServer(keepLink: Boolean) {
        pendingAction = null
        generation++
        connectionJob?.cancel()
        reconnectJob?.cancel()
        operationScope.coroutineContext.cancelChildren()
        state.value.activeServerId?.let { id ->
            if (keepLink) {
                links[id]?.pendingRequests?.putAll(requests)
                setBackgroundStatus(id, ConnectionStatus.CONNECTED)
            } else {
                links.close(id)
            }
        }
        rpc = null
        requests.clear()
        identity?.credentials?.privateKey?.fill(0)
        identity = null
        mutableState.update {
            it.copy(
                connection = ConnectionStatus.DISCONNECTED,
                restoring = false,
                loadedThreadStatuses = emptyMap(),
                hostChallenge = null,
                loginChallenge = null,
                busy = false,
                approvals = emptyList(),
                activeTurnId = null,
                executionStatus = "",
            )
        }
    }

    override fun forgetConnection() {
        state.value.activeServerId?.let(::removeServer)
    }

    private fun scheduleReconnect(): ConnectionStatus {
        if (retryCount >= 5 || identity == null || state.value.activeServerId == null) return ConnectionStatus.DISCONNECTED
        val delayMs = (1000L shl retryCount++).coerceAtMost(20_000)
        reconnectJob?.cancel()
        reconnectJob =
            scope.launch {
                delay(delayMs.milliseconds)
                application.awaitNetwork()
                openConnection()
            }
        return ConnectionStatus.CONNECTING
    }

    private fun operation(
        independent: Boolean = false,
        serverId: String? = state.value.activeServerId,
        block: suspend (RpcClient) -> Unit,
    ) {
        if (serverId == null || (!independent && state.value.busy) ||
            state.value.connectionFor(serverId) != ConnectionStatus.CONNECTED
        ) {
            return
        }
        val client = links[serverId]?.client ?: return
        val epoch = generation
        operationScope.launch {
            if (!independent) mutableState.update { it.copy(busy = true, error = null) }
            try {
                block(client)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                error: Exception,
            ) {
                if (epoch == generation) mutableState.update { it.copy(error = error.message ?: error.javaClass.simpleName) }
            } finally {
                if (!independent && epoch == generation) mutableState.update { it.copy(busy = false) }
            }
        }
    }

    override fun refresh() = operation { listThreads(it, false) }

    override fun loadMore() = operation { if (cursor != null) listThreads(it, true) }

    private suspend fun listThreads(
        client: RpcClient,
        append: Boolean,
    ) {
        val response = threadListPage(client, if (append) cursor else null)
        cursor = response.optional("nextCursor")
        val serverId = requireNotNull(state.value.activeServerId)
        val values = response.array("data").filterIsInstance<JsonObject>().map { scopedSummary(it, serverId) }
        val loaded = values.filter { it.status.isNotBlank() && it.status != "notLoaded" }.associate { it.id to it.status }
        mutableState.update {
            it.copy(
                loadedThreadStatuses = loaded + it.loadedThreadStatuses,
                threads = mergeThreads(it.threads, values, serverId, append),
                hasMore = cursor != null,
            )
        }
        saveThreads()
    }

    private suspend fun threadListPage(
        client: RpcClient,
        cursor: String?,
    ): JsonObject =
        client.request(
            "thread/list",
            buildJsonObject {
                put("limit", 50)
                put("sortKey", "recency_at")
                put("modelProviders", JsonArray(emptyList()))
                cursor?.let { put("cursor", it) }
            },
        ) as JsonObject

    private fun mergeThreads(
        existing: List<ThreadSummary>,
        page: List<ThreadSummary>,
        serverId: String,
        append: Boolean,
    ): List<ThreadSummary> {
        val kept = if (append) existing else existing.filterNot { it.serverId == serverId && it.parentThreadId == null }
        return (kept + page).distinctBy { it.serverId to it.id }
    }

    private fun scopedSummary(
        thread: JsonObject,
        serverId: String = requireNotNull(state.value.activeServerId),
    ): ThreadSummary =
        threadSummary(thread).let {
            it.copy(
                serverId = serverId,
                cwd = it.cwd.trimEnd('/').ifBlank { "/" },
            )
        }

    private fun saveThreads() {
        val projects = state.value.projects.toMutableList()
        state.value.threads.filter { it.parentThreadId == null }.forEach { thread ->
            if (projects.none { it.serverId == thread.serverId && it.cwd == thread.cwd }) {
                projects +=
                    ProjectWorkspace(
                        UUID.randomUUID().toString(),
                        thread.serverId,
                        projectName(thread.cwd),
                        thread.cwd,
                    )
            }
        }
        mutableState.update { it.copy(projects = projects) }
        store.saveCatalog(state.value)
    }

    override fun selectThread(id: String) = operation { resume(it, id) }

    private fun loadThreadStatuses() =
        operation(independent = true) { client ->
            var cursor: String? = null
            do {
                val page =
                    client.request(
                        "thread/loaded/list",
                        buildJsonObject {
                            put("limit", 100)
                            cursor?.let { put("cursor", it) }
                        },
                    ) as JsonObject
                for (ids in page.array("data").map { it.display() }.chunked(8)) {
                    val statuses =
                        coroutineScope {
                            ids
                                .map { id ->
                                    async {
                                        try {
                                            val params = buildJsonObject { put("threadId", id) }
                                            val response = client.request("thread/read", params) as JsonObject
                                            id to threadStatus(response.obj("thread").obj("status"))
                                        } catch (_: IOException) {
                                            // A loaded ephemeral thread can disappear before its metadata is read.
                                            null
                                        }
                                    }
                                }.awaitAll()
                                .filterNotNull()
                                .toMap()
                        }
                    if (rpc !== client) return@operation
                    // Status notifications received during these reads are newer than the snapshot.
                    mutableState.update { it.copy(loadedThreadStatuses = statuses + it.loadedThreadStatuses) }
                }
                cursor = page.optional("nextCursor")
            } while (cursor != null)
        }

    private fun refreshAgentThreads(rootId: String) =
        operation(independent = true) { client ->
            val found = mutableListOf<ThreadSummary>()
            var next: String? = null
            do {
                val page =
                    client.request(
                        "thread/list",
                        buildJsonObject {
                            put("ancestorThreadId", rootId)
                            put("sourceKinds", JsonArray(listOf(JsonPrimitive("subAgentThreadSpawn"))))
                            put("modelProviders", JsonArray(emptyList()))
                            put("sortKey", "updated_at")
                            put("limit", 100)
                            next?.let { put("cursor", it) }
                        },
                    ) as JsonObject
                found +=
                    page
                        .array("data")
                        .filterIsInstance<JsonObject>()
                        .map(::scopedSummary)
                        .filter { it.parentThreadId != null }
                next = page.optional("nextCursor")
            } while (next != null)
            mutableState.update { current ->
                val previous = current.descendantsOf(rootId).toSet()
                current.copy(threads = (current.threads.filterNot { it in previous } + found).distinctBy { it.serverId to it.id })
            }
            store.saveCatalog(state.value)
        }

    private suspend fun resume(
        client: RpcClient,
        id: String,
    ) {
        val epoch = generation
        // Bind the header, editor and timeline to the selected row before the first suspension.
        val switching = state.value.selectedThreadId != id
        if (switching) selectLocalThread(id)
        hydratingThread = id
        deferredNotifications.clear()
        try {
            val response =
                client.request(
                    "thread/resume",
                    buildJsonObject {
                        put("threadId", id)
                        put("excludeTurns", true)
                        put(
                            "initialTurnsPage",
                            buildJsonObject {
                                put("limit", 20)
                                put("sortDirection", "desc")
                                put("itemsView", "full")
                            },
                        )
                    },
                ) as JsonObject
            if (!switching) resetHistory()
            val thread = response.obj("thread")
            val summary = scopedSummary(thread)
            mutableState.update {
                it.copy(
                    activeTurnId = null,
                    executionStatus = "",
                    hasOlder = false,
                    selectedModel = response.optional("model"),
                    planMode = true.takeIf { response.obj("collaborationMode").string("mode") == "plan" },
                    selectedEffort = response.optional("reasoningEffort"),
                    threads = (listOf(summary) + it.threads).distinctBy { thread -> thread.serverId to thread.id },
                    resumeFailed = false,
                )
            }
            saveThreads()
            selectThreadProject(summary)
            val page = response["initialTurnsPage"] as? JsonObject
            when {
                page != null -> {
                    applyHistory(page)
                }

                thread.array("turns").isNotEmpty() -> {
                    applyHistory(
                        buildJsonObject {
                            put("data", JsonArray(thread.array("turns").reversed()))
                        },
                    )
                }

                else -> {
                    loadHistory(client, id, false)
                }
            }
            selectProvider(response.optional("modelProvider"))
            refreshAgentThreads(id)
            readGoal(client, id)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            mutableState.update { it.copy(resumeFailed = true) }
            throw error
        } finally {
            if (epoch == generation) {
                hydratingThread = null
                val queued = deferredNotifications.toList()
                deferredNotifications.clear()
                queued.forEach { [method, params] -> notification(method, params) }
            }
        }
    }

    private fun readGoal(
        client: RpcClient,
        threadId: String,
    ) {
        goalRead?.cancel()
        goalRead =
            operationScope.launch {
                val response =
                    try {
                        client.request("thread/goal/get", buildJsonObject { put("threadId", threadId) }) as? JsonObject ?: return@launch
                    } catch (_: IOException) {
                        // Older app-servers do not implement thread goals.
                        return@launch
                    }
                val current = state.value
                if (rpc === client && current.selectedThreadId == threadId) {
                    val goal = response["goal"] as? JsonObject
                    store.saveGoal(requireNotNull(current.activeServerId), threadId, goal)
                    mutableState.update { it.copy(goal = goal?.threadGoal()) }
                }
            }
    }

    private suspend fun loadHistory(
        client: RpcClient,
        id: String,
        older: Boolean,
    ) {
        val response = readTurnsPage(client, id, historyCursor.takeIf { older })
        if (state.value.selectedThreadId == id) applyHistory(response, older)
    }

    private suspend fun readTurnsPage(
        client: RpcClient,
        id: String,
        cursor: String?,
    ): JsonObject =
        client.request(
            "thread/turns/list",
            buildJsonObject {
                put("threadId", id)
                put("limit", 20)
                put("sortDirection", "desc")
                put("itemsView", "full")
                cursor?.let { put("cursor", it) }
            },
        ) as JsonObject

    override suspend fun readAgentHistory(
        id: String,
        cursor: String?,
    ): AgentHistoryPage {
        val page = readTurnsPage(checkNotNull(rpc) { message(R.string.client_disconnected) }, id, cursor)
        return AgentHistoryPage(historyItems(page.array("data").filterIsInstance<JsonObject>().reversed()), page.optional("nextCursor"))
    }

    private fun historyItems(turns: List<JsonObject>): List<ConversationItem> =
        turns.flatMap { turn ->
            turn.array("items").filterIsInstance<JsonObject>().map { item -> conversationItem(item, turn.string("id")) }
        }

    private fun applyHistory(
        response: JsonObject,
        older: Boolean = false,
    ) {
        historyCursor = response.optional("nextCursor")
        val turns = response.array("data").filterIsInstance<JsonObject>().reversed()
        reducer.hydrate(historyItems(turns), turns.filter { it.string("status") != "inProgress" }.map { it.string("id") }.toSet())
        val running = turns.lastOrNull { it.string("status") == "inProgress" && it.string("id") !in closedTurns }
        val current = state.value
        val plan = latestHistoryPlan(turns, current.plan, older)
        if (plan != null && plan != current.plan) {
            store.savePlan(requireNotNull(current.activeServerId), requireNotNull(current.selectedThreadId), plan)
        }
        mutableState.update {
            it.copy(
                items = reducer.snapshot(),
                plan = plan,
                hasOlder = historyCursor != null,
                activeTurnId = it.activeTurnId ?: running?.string("id"),
                executionStatus =
                    it.executionStatus.ifEmpty {
                        turns
                            .lastOrNull()
                            ?.string("status")
                            .orEmpty()
                    },
            )
        }
    }

    override fun loadOlder() =
        operation { client -> state.value.selectedThreadId?.let { if (historyCursor != null) loadHistory(client, it, true) } }

    override fun renameThread(name: String) {
        val state = state.value
        renameThread(state.activeServerId ?: return, state.selectedThreadId ?: return, name)
    }

    override fun renameThread(
        serverId: String,
        threadId: String,
        name: String,
    ) {
        val title = name.trim().takeIf { it.isNotEmpty() } ?: return
        operation(serverId = serverId) { client ->
            client.request(
                "thread/name/set",
                buildJsonObject {
                    put("threadId", threadId)
                    put("name", title)
                },
            )
            updateThreadSummary(
                serverId,
                "thread/name/updated",
                buildJsonObject {
                    put("threadId", threadId)
                    put("threadName", title)
                },
            )
        }
    }

    override fun archiveThread() {
        val state = state.value
        archiveThread(state.activeServerId ?: return, state.selectedThreadId ?: return)
    }

    override fun archiveThread(
        serverId: String,
        threadId: String,
    ) {
        val current = state.value
        val thread = current.threads.firstOrNull { it.serverId == serverId && it.id == threadId } ?: return
        if (!current.canArchiveThread(thread)) return
        if (links[serverId]?.pendingRequests?.values?.any { it.params.string("threadId") == threadId } == true) return
        operation(serverId = serverId) { client ->
            val params = buildJsonObject { put("threadId", threadId) }
            client.request("thread/archive", params)
            updateThreadSummary(serverId, "thread/archived", params)
        }
    }

    override fun newThread() = operation { startThread(it) }

    private suspend fun startThread(client: RpcClient) {
        val response =
            client.request(
                "thread/start",
                buildJsonObject {
                    state.value.cwd
                        .takeIf { it.isNotBlank() }
                        ?.let { put("cwd", it) }
                    state.value.selectedModel?.let { put("model", it) }
                },
            ) as JsonObject
        val thread = response.obj("thread")
        val summary = scopedSummary(thread)
        selectLocalThread(summary.id)
        mutableState.update {
            it.copy(
                selectedModel = response.optional("model"),
                selectedEffort = response.optional("reasoningEffort"),
                threads = (listOf(summary) + it.threads).distinctBy { thread -> thread.serverId to thread.id },
            )
        }
        saveThreads()
        selectThreadProject(summary)
        selectProvider(response.optional("modelProvider"))
    }

    private fun selectThreadProject(thread: ThreadSummary) {
        val project =
            state.value.projects.first {
                it.serverId == thread.serverId && it.cwd == thread.cwd
            }
        mutableState.update { it.copy(selectedProjectId = project.id, cwd = project.cwd) }
        store.saveCatalog(state.value)
    }

    override fun selectModel(id: String) {
        mutableState.update { state ->
            val model = state.models.firstOrNull { it.id == id }
            state.copy(selectedModel = id, selectedEffort = model?.defaultEffort)
        }
    }

    override fun selectEffort(effort: String) {
        mutableState.update { it.copy(selectedEffort = effort) }
    }

    private fun setPlanMode(enabled: Boolean) {
        mutableState.update { it.copy(planMode = enabled) }
    }

    override fun updateDraft(text: String) {
        val current = state.value
        val server = current.activeServerId ?: return
        val thread = current.selectedThreadId ?: return
        updateDraft(server, thread, text)
    }

    override fun updateDraft(
        serverId: String,
        threadId: String,
        text: String,
    ) {
        val current = state.value
        if (current.activeServerId == serverId && current.selectedThreadId == threadId) {
            if (current.draft == text) return
            mutableState.update { it.copy(draft = text) }
        }
        store.saveDraft(serverId, threadId, text)
    }

    override fun sendDraft(
        serverId: String,
        threadId: String,
    ) {
        val current = state.value
        if (current.activeServerId == serverId && current.selectedThreadId == threadId) send(current.draft)
    }

    override fun send(text: String) {
        val current = state.value
        if (text.isBlank() || current.activeTurnId != null || current.resumeFailed || current.busy) return
        val id = current.selectedThreadId ?: return
        val command = text.trimEnd()
        val planCommand = command.takeWhile { !it.isWhitespace() } == "/plan"
        val message = if (planCommand) command.drop(5).trimStart() else text
        if (message.isEmpty()) {
            setPlanMode(current.planMode != true)
            if (current.draft == text) updateDraft("")
            return
        }
        if (planCommand) setPlanMode(true)
        val mode = if (planCommand) true else current.planMode
        operation { client ->
            val model = current.selectedModel ?: current.models.firstOrNull { it.isDefault }?.id
            val response =
                client.request(
                    "turn/start",
                    buildJsonObject {
                        put("threadId", id)
                        put(
                            "input",
                            JsonArray(
                                listOf(
                                    buildJsonObject {
                                        put("type", "text")
                                        put("text", message)
                                        put("text_elements", JsonArray(emptyList()))
                                    },
                                ),
                            ),
                        )
                        current.selectedModel?.let { put("model", it) }
                        current.selectedEffort?.let { put("effort", it) }
                        if (mode != null) {
                            requireNotNull(model) { application.getString(R.string.conversation_plan_needs_model) }
                            put("collaborationMode", collaborationMode(mode, model, current.selectedEffort))
                        }
                    },
                ) as JsonObject
            val turn = response.obj("turn")
            if (state.value.selectedThreadId ==
                id
            ) {
                if (state.value.draft == text) updateDraft("")
                mutableState.update {
                    it
                        .copy(
                            activeTurnId = turn.string("id").takeUnless { turnId -> turnId in closedTurns },
                            executionStatus = if (turn.string("id") in closedTurns) it.executionStatus else turn.string("status"),
                        )
                }
            }
        }
    }

    override fun interrupt() {
        val id = state.value.selectedThreadId ?: return
        val turn = state.value.activeTurnId ?: return
        operation {
            it.request(
                "turn/interrupt",
                buildJsonObject {
                    put("threadId", id)
                    put("turnId", turn)
                },
            )
        }
    }

    override fun dismissError() {
        mutableState.update { it.copy(error = null) }
    }

    private suspend fun processEvent(
        event: RpcEvent,
        client: RpcClient,
    ) {
        when (event) {
            is RpcEvent.Disconnected -> {
                generation++
                connectionJob?.cancel()
                operationScope.coroutineContext.cancelChildren()
                rpc = null
                requests.clear()
                val status = scheduleReconnect()
                mutableState.update {
                    it
                        .copy(
                            connection = status,
                            loadedThreadStatuses = emptyMap(),
                            loginChallenge = null,
                            activeTurnId = null,
                            executionStatus = "",
                            busy = false,
                            approvals = emptyList(),
                            restoring = false,
                            error = event.cause.message ?: message(R.string.client_disconnected),
                        )
                }
            }

            is RpcEvent.ServerRequest -> {
                handleRequest(event, client)
            }

            is RpcEvent.Notification -> {
                if (event.method == "model/list/changed") {
                    if (modelProvider == null || modelProvider == event.params.optional("modelProvider")) {
                        operation(independent = true) { loadModels(it) }
                    }
                } else if (event.method == "account/login/completed" || event.method == "account/updated") {
                    if (event.method == "account/login/completed") {
                        mutableState.update { it.copy(loginChallenge = null, error = event.params.optional("error") ?: it.error) }
                    }
                    operation(independent = true) {
                        readAccount(it)
                        if (!state.value.requiresLogin) {
                            loadModels(it)
                            if (pendingAction == ProjectAction.CreateThread) {
                                pendingAction = null
                                startThread(it)
                            }
                        }
                    }
                } else {
                    notification(event.method, event.params)
                }
            }
        }
    }

    private fun notification(
        method: String,
        params: JsonObject,
    ) {
        if (hydratingThread != null && params.string("threadId") == hydratingThread) {
            check(deferredNotifications.size < 4096) { "History synchronization event buffer exceeded" }
            deferredNotifications.add(method to params)
            return
        }
        if (method == "serverRequest/resolved") {
            val key = params["requestId"].toString()
            requests.remove(key)
            mutableState.update { it.copy(approvals = it.approvals.filterNot { approval -> approval.id == key }) }
            return
        }
        if (method == "thread/started") {
            val summary = scopedSummary(params.obj("thread"))
            mutableState.update {
                it.copy(
                    loadedThreadStatuses = it.loadedThreadStatuses + (summary.id to summary.status),
                    threads =
                        (listOf(summary) + it.threads)
                            .distinctBy { thread -> thread.serverId to thread.id },
                )
            }
            saveThreads()
            return
        }
        val threadId = params.string("threadId")
        updateThreadSummary(requireNotNull(state.value.activeServerId), method, params)
        if (method == "thread/closed") {
            mutableState.update { it.copy(loadedThreadStatuses = it.loadedThreadStatuses + (threadId to "notLoaded")) }
            return
        }
        if (method == "turn/completed") {
            val turn = params.obj("turn").string("id")
            val resolved = requests.filterValues { it.params.string("threadId") == threadId && it.params.string("turnId") == turn }.keys
            if (resolved.isNotEmpty()) {
                requests.keys.removeAll(resolved)
                mutableState.update { it.copy(approvals = it.approvals.filterNot { approval -> approval.id in resolved }) }
            }
        }
        if (threadId != state.value.selectedThreadId) {
            if (method == "item/completed" || method == "turn/started" || method == "turn/completed") {
                mutableState.update { state ->
                    val agent = state.threads.find { it.id == threadId && it.serverId == state.activeServerId && it.parentThreadId != null }
                    if (agent == null) {
                        state
                    } else {
                        state.copy(
                            threads = state.threads.map { if (it == agent) it.copy(updatedAt = System.currentTimeMillis() / 1000) else it },
                        )
                    }
                }
            }
            return
        }
        val turnId = params.string("turnId")
        when (method) {
            "thread/settings/updated" -> {
                val settings = params.obj("threadSettings")
                selectProvider(settings.optional("modelProvider"))
                mutableState.update {
                    it.copy(
                        selectedModel = settings.optional("model"),
                        selectedEffort = settings.optional("effort"),
                        planMode = settings.obj("collaborationMode").string("mode") == "plan",
                    )
                }
            }

            "turn/started", "turn/completed" -> {
                val turn = params.obj("turn")
                val id = turn.string("id")
                val finished = method == "turn/completed"
                if (finished) closedTurns.add(id)
                turn.array("items").forEach { (it as? JsonObject)?.let { item -> reducer.item(item, id, finished) } }
                mutableState.update {
                    it.copy(
                        activeTurnId = if (finished) it.activeTurnId.takeUnless { active -> active == id } else id,
                        executionStatus =
                            if (!finished || it.activeTurnId == null ||
                                it.activeTurnId == id
                            ) {
                                turn.string("status")
                            } else {
                                it.executionStatus
                            },
                        items = reducer.snapshot(),
                        error = turn.obj("error").optional("message") ?: it.error,
                    )
                }
            }

            "item/started", "item/completed" -> {
                val item = params.obj("item")
                if (method == "item/completed" && item.string("type") in agentActivityTypes) refreshAgentThreads(threadId)
                reducer.item(item, turnId, method == "item/completed")
                if (item.string("type") == "userMessage") {
                    val text = conversationItem(item, turnId).text
                    mutableState.update {
                        it.copy(
                            threads =
                                it.threads.map { thread ->
                                    if (thread.serverId == state.value.activeServerId && thread.id == threadId &&
                                        thread.preview.isBlank()
                                    ) {
                                        thread.copy(
                                            title = thread.title.ifBlank { text.lineSequence().firstOrNull().orEmpty() },
                                            preview = text,
                                        )
                                    } else {
                                        thread
                                    }
                                },
                        )
                    }
                }
                publishItems()
            }

            "item/agentMessage/delta",
            "item/plan/delta",
            "item/reasoning/summaryTextDelta",
            "item/reasoning/textDelta",
            "item/commandExecution/outputDelta",
            "item/fileChange/outputDelta",
            "item/fileChange/patchUpdated",
            "item/mcpToolCall/progress",
            -> {
                reducer.stream(method, params)
                publishItems()
            }

            "turn/diff/updated" -> {
                reducer.put(ConversationItem("diff:$turnId", turnId, "fileChange", params.string("diff")))
                publishItems()
            }

            "error" -> {
                mutableState.update {
                    if (params["willRetry"] == JsonPrimitive(true)) {
                        it.copy(executionStatus = "retrying")
                    } else {
                        it.copy(error = params.obj("error").string("message"))
                    }
                }
            }
        }
    }

    private var publishJob: Job? = null

    private fun updateThreadSummary(
        server: String,
        method: String,
        params: JsonObject,
    ) {
        val thread = params.string("threadId")
        val current = state.value
        val selected = current.activeServerId == server && current.selectedThreadId == thread
        when (method) {
            "thread/name/updated" -> {
                val name = params.optional("threadName")
                mutableState.update { state ->
                    state.copy(
                        threads =
                            state.threads.map {
                                if (it.serverId == server &&
                                    it.id == thread
                                ) {
                                    it.copy(title = name ?: it.preview.substringBefore('\n'))
                                } else {
                                    it
                                }
                            },
                    )
                }
                saveThreads()
            }

            "thread/archived", "thread/deleted" -> {
                mutableState.update { state ->
                    state.copy(
                        threads = state.threads.filterNot { it.serverId == server && it.id == thread },
                        loadedThreadStatuses =
                            if (state.activeServerId ==
                                server
                            ) {
                                state.loadedThreadStatuses + (thread to "notLoaded")
                            } else {
                                state.loadedThreadStatuses
                            },
                    )
                }
                if (selected) clearConversation()
                store.saveDraft(server, thread, "")
                store.savePlan(server, thread, null)
                store.saveGoal(server, thread, null)
                saveThreads()
            }

            "thread/status/changed" -> {
                val status = threadStatus(params.obj("status"))
                mutableState.update { state ->
                    state.copy(
                        loadedThreadStatuses =
                            if (state.activeServerId ==
                                server
                            ) {
                                state.loadedThreadStatuses + (thread to status)
                            } else {
                                state.loadedThreadStatuses
                            },
                        threads =
                            state.threads.map {
                                if (it.serverId == server &&
                                    it.id == thread
                                ) {
                                    it.copy(status = status, updatedAt = System.currentTimeMillis() / 1000)
                                } else {
                                    it
                                }
                            },
                    )
                }
            }

            "turn/plan/updated", "item/completed" -> {
                if (method == "item/completed" && params.obj("item").string("type") != "plan") return
                val previous = if (selected) current.plan else store.plan(server, thread)
                val plan =
                    if (method == "turn/plan/updated") {
                        params.turnPlan(previous)
                    } else {
                        params.obj("item").proposedPlan(params.string("turnId"), previous) ?: return
                    }
                store.savePlan(server, thread, plan)
                if (selected) mutableState.update { it.copy(plan = plan) }
            }

            "thread/goal/updated", "thread/goal/cleared" -> {
                val goal = params["goal"] as? JsonObject
                store.saveGoal(server, thread, goal)
                if (selected) {
                    goalRead?.cancel()
                    mutableState.update { it.copy(goal = goal?.threadGoal()) }
                }
            }
        }
    }

    private fun publishItems() {
        if (publishJob?.isActive == true) return
        publishJob =
            scope.launch {
                delay(32.milliseconds)
                mutableState.update { it.copy(items = reducer.snapshot()) }
            }
    }

    private suspend fun handleRequest(
        request: RpcEvent.ServerRequest,
        client: RpcClient,
    ) {
        val supported =
            setOf(
                "item/commandExecution/requestApproval",
                "item/fileChange/requestApproval",
                "item/permissions/requestApproval",
                "item/tool/requestUserInput",
                "applyPatchApproval",
                "execCommandApproval",
            )
        if (request.method == "currentTime/read") {
            client.respond(request.id, buildJsonObject { put("currentTimeAt", System.currentTimeMillis() / 1000) })
            return
        }
        if (request.method !in supported) {
            client.respondError(request.id, -32601, "Unsupported client request: ${request.method}")
            mutableState.update { it.copy(error = message(R.string.client_unsupported_request) + request.method) }
            return
        }
        val key = request.id.toString()
        requests[key] = request
        val params = request.params
        val questions =
            params.array("questions").mapNotNull { value ->
                (value as? JsonObject)?.let {
                    InputQuestion(
                        it.string("id"),
                        it.string("header"),
                        it.string("question"),
                        it.array("options").mapNotNull { option ->
                            (option as? JsonObject)?.let { value -> InputOption(value.string("label"), value.string("description")) }
                        },
                        it["isSecret"] == JsonPrimitive(true),
                        it["isOther"] == JsonPrimitive(true),
                    )
                }
            }
        val approval =
            PendingApproval(
                key,
                params.optional("threadId") ?: params.string("conversationId"),
                request.method,
                listOfNotNull(
                    params.optional("reason"),
                    params.optional("cwd")?.let { application.getString(R.string.approval_directory, it) },
                    params.optional("grantRoot")?.let { application.getString(R.string.approval_grant_root, it) },
                    params
                        .obj("fileChanges")
                        .keys
                        .takeIf { it.isNotEmpty() }
                        ?.joinToString("\n"),
                    params.obj("networkApprovalContext").optional("host"),
                    (params["permissions"] ?: params["additionalPermissions"])?.takeUnless { it == JsonNull }?.let {
                        application.getString(R.string.approval_permissions, it.display())
                    },
                ).joinToString("\n"),
                if (questions.isEmpty()) params.toString() else "",
                questions,
                when {
                    request.method == "item/tool/requestUserInput" -> emptyList()
                    request.method == "item/permissions/requestApproval" -> listOf("accept", "decline")
                    params["availableDecisions"] is JsonArray -> params.array("availableDecisions").map { it.display() }
                    else -> listOf("accept", "acceptForSession", "decline", "cancel")
                },
                command = params["command"]?.takeUnless { it == JsonNull }?.display(),
                itemId = params.optional("itemId"),
                turnId = params.optional("turnId"),
                decisionLabels =
                    params
                        .array("availableDecisions")
                        .filterIsInstance<JsonObject>()
                        .mapNotNull { decision ->
                            val prefix = decision.obj("acceptWithExecpolicyAmendment").array("execpolicy_amendment")
                            val network = decision.obj("applyNetworkPolicyAmendment").obj("network_policy_amendment")
                            val label =
                                when {
                                    prefix.isNotEmpty() -> {
                                        application
                                            .getString(R.string.approval_allow_commands, prefix.joinToString(" ") { it.display() })
                                    }

                                    network.string("action") == "allow" -> {
                                        application.getString(R.string.approval_allow_host, network.string("host"))
                                    }

                                    network.string("action") == "deny" -> {
                                        application.getString(R.string.approval_deny_host, network.string("host"))
                                    }

                                    else -> {
                                        return@mapNotNull null
                                    }
                                }
                            decision.display() to label
                        }.toMap(),
            )
        mutableState.update { it.copy(approvals = it.approvals.filterNot { pending -> pending.id == key } + approval) }
    }

    override fun approval(
        id: String,
        decision: String,
    ) {
        if (state.value.approvals.none { it.id == id && decision in it.decisions }) return
        val request = requests[id] ?: return
        operation(independent = true) { client ->
            val result =
                if (request.method == "item/permissions/requestApproval") {
                    buildJsonObject {
                        put(
                            "permissions",
                            if (decision ==
                                "accept"
                            ) {
                                request.params.obj("permissions")
                            } else {
                                JsonObject(emptyMap())
                            },
                        )
                        put("scope", "turn")
                    }
                } else {
                    val wireDecision =
                        when (request.method) {
                            "execCommandApproval", "applyPatchApproval" -> {
                                when (decision) {
                                    "accept" -> JsonPrimitive("approved")
                                    "acceptForSession" -> JsonPrimitive("approved_for_session")
                                    "decline" -> buildJsonObject { put("denied", buildJsonObject { put("rejection", "Declined by user") }) }
                                    else -> JsonPrimitive("abort")
                                }
                            }

                            else -> {
                                request.params.array("availableDecisions").firstOrNull { it.display() == decision }
                                    ?: JsonPrimitive(decision)
                            }
                        }
                    buildJsonObject { put("decision", wireDecision) }
                }
            client.respond(request.id, result)
            requests.remove(id)
            mutableState.update { it.copy(approvals = it.approvals.filterNot { item -> item.id == id }) }
        }
    }

    override fun answer(
        id: String,
        answers: Map<String, String>,
    ) {
        val request = requests[id] ?: return
        operation(independent = true) { client ->
            client.respond(
                request.id,
                buildJsonObject {
                    put(
                        "answers",
                        buildJsonObject {
                            answers.forEach { (key, value) ->
                                put(key, buildJsonObject { put("answers", JsonArray(listOf(JsonPrimitive(value)))) })
                            }
                        },
                    )
                },
            )
            requests.remove(id)
            mutableState.update { it.copy(approvals = it.approvals.filterNot { item -> item.id == id }) }
        }
    }
}
