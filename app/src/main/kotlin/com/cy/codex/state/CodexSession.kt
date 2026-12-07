package com.cy.codex.state

import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.SessionService
import com.cy.codex.protocol.ConversationReducer
import com.cy.codex.protocol.RpcClient
import com.cy.codex.protocol.RpcEvent
import com.cy.codex.protocol.array
import com.cy.codex.protocol.conversationItem
import com.cy.codex.protocol.display
import com.cy.codex.protocol.obj
import com.cy.codex.protocol.optional
import com.cy.codex.protocol.string
import com.cy.codex.protocol.threadStatus
import com.cy.codex.protocol.threadSummary
import com.cy.codex.remote.HostKeyRequired
import com.cy.codex.remote.SshCredentials
import com.cy.codex.remote.SshProfile
import com.cy.codex.remote.SshTransport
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
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

class CodexSession(
    private val application: CodexApplication,
) : ClientActions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = ConnectionStore(application)
    private val vault = application.sshAccountVault
    private val mutableState = MutableStateFlow(store.initialState())
    val state = mutableState.asStateFlow()
    private var rpc: RpcClient? = null
    private var connectionJob: Job? = null
    private val operationScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))
    private var reconnectJob: Job? = null
    private var identity: SshIdentity? = null
    private var generation = 0
    private var retryCount = 0
    private var cursor: String? = null
    private var historyCursor: String? = null
    private val reducer = ConversationReducer()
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
                    servers = state.servers.map {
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
        val hosts = withContext(Dispatchers.IO) {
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
        val account = if (supplied) {
            require(name.isNotBlank() && profile.isValid) { message(R.string.client_invalid_profile) }
            newAccount(accountLabel ?: name, profile.username, SshCredentials(password, privateKey, passphrase))
        } else {
            val saved = state.value.sshAccounts.firstOrNull { it.id == (accountId ?: previous?.accountId) }
                ?: error(message(R.string.client_credentials_required))
            val identity = unlock(saved)
            identity.credentials.privateKey?.fill(0)
            require(name.isNotBlank() && profile.copy(username = identity.username).isValid) { message(R.string.client_invalid_profile) }
            saved
        }
        val server = RemoteServer(
            id ?: UUID.randomUUID().toString(),
            name.trim(),
            profile.copy(username = "", fingerprint = ""),
            account.id,
        )
        val endpointChanged = previous != null && (previous.profile.copy(username = "", fingerprint = "") != server.profile ||
            previous.accountId != account.id)
        if (state.value.activeServerId == server.id && endpointChanged) {
            disconnect()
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
        if (state.value.activeServerId == id) {
            disconnect()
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
        store.removeDrafts(id)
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
        if (state.value.busy) return
        if (state.value.activeServerId == server.id && state.value.connection == ConnectionStatus.CONNECTED) {
            if (state.value.selectedProjectId != project?.id) clearConversation()
            mutableState.update { it.copy(selectedProjectId = project?.id, cwd = project?.cwd.orEmpty()) }
            store.saveCatalog(state.value)
            operation { runProjectAction(it, action) }
            return
        }
        disconnect()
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
                selectedProjectId = project?.id,
                profile = server.profile,
                cwd = project?.cwd.orEmpty(),
            )
        }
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

    private fun clearConversation() {
        publishJob?.cancel()
        reducer.clear()
        closedTurns.clear()
        historyCursor = null
        hydratingThread = null
        deferredNotifications.clear()
        mutableState.update {
            it.copy(
                selectedThreadId = null,
                items = emptyList(),
                activeTurnId = null,
                executionStatus = "",
                hasOlder = false,
                draft = "",
                selectedModel = null,
                selectedEffort = null,
            )
        }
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
                val existing = state.value.servers.firstOrNull { candidate ->
                    if (!candidate.profile.host.equals(profile.host, ignoreCase = true) || candidate.profile.port != profile.port) {
                        return@firstOrNull false
                    }
                    val account = state.value.sshAccounts.first { it.id == candidate.accountId }
                    val username = account.legacyUsername ?: unlock(account).let { login ->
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

    private fun openConnection() {
        val epoch = ++generation
        connectionJob =
            scope.launch {
                mutableState.update {
                    it
                        .copy(
                            connection = ConnectionStatus.CONNECTING,
                            loadedThreadStatuses = emptyMap(),
                            busy = true,
                            hostChallenge = null,
                            loginChallenge = null,
                            approvals = emptyList(),
                        )
                }
                requests.clear()
                try {
                    if (retryCount == 0) {
                        SessionService.start(application)
                        application.localNetworkPermission.beforeFirstConnection()
                    }
                    val serverId = requireNotNull(state.value.activeServerId)
                    val server = state.value.servers.first { it.id == serverId }
                    val login = identity ?: unlock(state.value.sshAccounts.first { it.id == server.accountId }).also { identity = it }
                    val fingerprint = withContext(Dispatchers.IO) { store.knownHost(server.profile) }
                    val profile = server.profile.copy(username = login.username, fingerprint = fingerprint)
                    val connection = SshTransport.connect(profile, login.credentials)
                    if (generation != epoch) {
                        connection.close()
                        return@launch
                    }
                    val client = RpcClient(connection, scope)
                    rpc = client
                    scope.launch {
                        try {
                            client.events.collect { event -> if (generation == epoch) processEvent(event, client) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            if (generation == epoch) {
                                client.close()
                                processEvent(RpcEvent.Disconnected(error), client)
                            }
                        }
                    }
                    val initialized =
                        client.request(
                            "initialize",
                            buildJsonObject {
                                put(
                                    "clientInfo",
                                    buildJsonObject {
                                        put("name", "codex_android")
                                        put("title", "Codex Android")
                                        put("version", "1.0")
                                    },
                                )
                                put("capabilities", buildJsonObject { put("experimentalApi", true) })
                            },
                        ) as JsonObject
                    client.notify("initialized")
                    mutableState.update {
                        it.copy(connection = ConnectionStatus.CONNECTED, serverVersion = initialized.string("userAgent"), error = null)
                    }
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
                                hostChallenge = HostChallenge(challenge.host, challenge.fingerprint, challenge.changed, challenge.previousFingerprint),
                            )
                        }
                    }
                } catch (error: Exception) {
                    if (generation == epoch) {
                        pendingAction = null
                        generation++
                        rpc?.close()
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
                                    error = error.message ?: error.javaClass.simpleName,
                                )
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

    private suspend fun loadModels(client: RpcClient) {
        val modelList = mutableListOf<ModelOption>()
        var modelCursor: String? = null
        do {
            val models =
                client
                    .request(
                        "model/list",
                        buildJsonObject {
                            put("limit", 100)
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
        mutableState.update { it.copy(models = modelList) }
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
        connectionJob = scope.launch {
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

    override fun disconnect() {
        pendingAction = null
        generation++
        connectionJob?.cancel()
        reconnectJob?.cancel()
        operationScope.coroutineContext.cancelChildren()
        rpc?.close()
        rpc = null
        requests.clear()
        identity?.credentials?.privateKey?.fill(0)
        identity = null
        mutableState.update {
            it.copy(
                connection = ConnectionStatus.DISCONNECTED,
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
        if (retryCount >= 5 || state.value.activeServerId == null) return ConnectionStatus.DISCONNECTED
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
        block: suspend (RpcClient) -> Unit,
    ) {
        val client = rpc ?: return
        if ((!independent && state.value.busy) || state.value.connection != ConnectionStatus.CONNECTED) return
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
        val response =
            client.request(
                "thread/list",
                buildJsonObject {
                    put("limit", 50)
                    put("sortKey", "updated_at")
                    put("modelProviders", JsonArray(emptyList()))
                    if (append) cursor?.let { put("cursor", it) }
                },
            ) as JsonObject
        cursor = response.optional("nextCursor")
        val values = response.array("data").mapNotNull { (it as? JsonObject)?.let(::scopedSummary) }
        val serverId = state.value.activeServerId
        val loaded = values.filter { it.status.isNotBlank() && it.status != "notLoaded" }.associate { it.id to it.status }
        mutableState.update {
            it.copy(
                loadedThreadStatuses = loaded + it.loadedThreadStatuses,
                threads =
                    (
                        (
                            if (append) {
                                it.threads
                            } else {
                                it.threads.filterNot { thread -> thread.serverId == serverId && thread.parentThreadId == null }
                            }
                        ) + values
                    ).distinctBy { thread -> thread.serverId to thread.id },
                hasMore = cursor != null,
            )
        }
        saveThreads()
    }

    private fun scopedSummary(thread: JsonObject): ThreadSummary =
        threadSummary(thread).let {
            it.copy(
                serverId = requireNotNull(state.value.activeServerId),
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

    private fun loadThreadStatuses() = operation(independent = true) { client ->
        var cursor: String? = null
        do {
            val page = client.request(
                "thread/loaded/list",
                buildJsonObject {
                    put("limit", 100)
                    cursor?.let { put("cursor", it) }
                },
            ) as JsonObject
            for (ids in page.array("data").map { it.display() }.chunked(8)) {
                val statuses = coroutineScope {
                    ids.map { id ->
                        async {
                            try {
                                val response = client.request("thread/read", buildJsonObject { put("threadId", id) }) as JsonObject
                                id to threadStatus(response.obj("thread").obj("status"))
                            } catch (_: IOException) {
                                // A loaded ephemeral thread can disappear before its metadata is read.
                                null
                            }
                        }
                    }.awaitAll().filterNotNull().toMap()
                }
                if (rpc !== client) return@operation
                // Status notifications received during these reads are newer than the snapshot.
                mutableState.update { it.copy(loadedThreadStatuses = statuses + it.loadedThreadStatuses) }
            }
            cursor = page.optional("nextCursor")
        } while (cursor != null)
    }

    private fun refreshAgentThreads(rootId: String) = operation(independent = true) { client ->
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
            found += page.array("data").filterIsInstance<JsonObject>().map(::scopedSummary).filter { it.parentThreadId != null }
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
            publishJob?.cancel()
            reducer.clear()
            closedTurns.clear()
            historyCursor = null
            mutableState.update {
                it.copy(
                    selectedThreadId = id,
                    items = emptyList(),
                    activeTurnId = null,
                    executionStatus = "",
                    hasOlder = false,
                    draft = store.draft(it.activeServerId, id),
                    selectedModel = null,
                    selectedEffort = null,
                )
            }
            val thread = response.obj("thread")
            mutableState.update {
                it
                    .copy(
                        selectedModel = response.optional("model"),
                        selectedEffort = response.optional("reasoningEffort"),
                        threads = (listOf(scopedSummary(thread)) + it.threads).distinctBy { thread -> thread.serverId to thread.id },
                    )
            }
            saveThreads()
            selectThreadProject(scopedSummary(thread))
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
            refreshAgentThreads(id)
        } finally {
            if (epoch == generation) {
                hydratingThread = null
                val queued = deferredNotifications.toList()
                deferredNotifications.clear()
                queued.forEach { [method, params] -> notification(method, params) }
            }
        }
    }

    private suspend fun loadHistory(
        client: RpcClient,
        id: String,
        older: Boolean,
    ) {
        val response = readTurnsPage(client, id, historyCursor.takeIf { older })
        if (state.value.selectedThreadId == id) applyHistory(response)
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

    private fun applyHistory(response: JsonObject) {
        historyCursor = response.optional("nextCursor")
        val turns = response.array("data").filterIsInstance<JsonObject>().reversed()
        reducer.hydrate(historyItems(turns), turns.filter { it.string("status") != "inProgress" }.map { it.string("id") }.toSet())
        val running = turns.lastOrNull { it.string("status") == "inProgress" && it.string("id") !in closedTurns }
        mutableState.update {
            it.copy(
                items = reducer.snapshot(),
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
        val id = state.value.selectedThreadId ?: return
        val title = name.trim().takeIf { it.isNotEmpty() } ?: return
        operation { client ->
            client.request(
                "thread/name/set",
                buildJsonObject {
                    put("threadId", id)
                    put("name", title)
                },
            )
            notification(
                "thread/name/updated",
                buildJsonObject {
                    put("threadId", id)
                    put("threadName", title)
                },
            )
        }
    }

    override fun archiveThread() {
        val id = state.value.selectedThreadId ?: return
        operation { client ->
            client.request("thread/archive", buildJsonObject { put("threadId", id) })
            notification("thread/archived", buildJsonObject { put("threadId", id) })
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
        publishJob?.cancel()
        reducer.clear()
        closedTurns.clear()
        historyCursor = null
        mutableState.update {
            it.copy(
                selectedThreadId = thread.string("id"),
                items = emptyList(),
                activeTurnId = null,
                executionStatus = "",
                hasOlder = false,
                draft = "",
                selectedModel = response.optional("model"),
                selectedEffort = response.optional("reasoningEffort"),
                threads = (listOf(scopedSummary(thread)) + it.threads).distinctBy { thread -> thread.serverId to thread.id },
            )
        }
        saveThreads()
        selectThreadProject(scopedSummary(thread))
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
        if (text.isBlank() || state.value.activeTurnId != null) return
        val id = state.value.selectedThreadId ?: return
        operation { client ->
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
                                        put("text", text)
                                        put("text_elements", JsonArray(emptyList()))
                                    },
                                ),
                            ),
                        )
                        state.value.selectedModel?.let { put("model", it) }
                        state.value.selectedEffort?.let { put("effort", it) }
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
                            error = event.cause.message ?: message(R.string.client_disconnected),
                        )
                }
            }

            is RpcEvent.ServerRequest -> {
                handleRequest(event, client)
            }

            is RpcEvent.Notification -> {
                if (event.method == "account/login/completed" || event.method == "account/updated") {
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
        if (method == "thread/closed") {
            mutableState.update { it.copy(loadedThreadStatuses = it.loadedThreadStatuses + (threadId to "notLoaded")) }
            return
        }
        if (method == "thread/name/updated") {
            mutableState.update {
                it.copy(
                    threads =
                        it.threads.map { thread ->
                            if (thread.serverId == state.value.activeServerId &&
                                thread.id == threadId
                            ) {
                                thread.copy(title = params.string("threadName"))
                            } else {
                                thread
                            }
                        },
                )
            }
            saveThreads()
            return
        }
        if (method == "thread/archived" || method == "thread/deleted") {
            mutableState.update {
                it.copy(
                    threads = it.threads.filterNot { thread -> thread.serverId == state.value.activeServerId && thread.id == threadId },
                    loadedThreadStatuses = it.loadedThreadStatuses + (threadId to "notLoaded"),
                )
            }
            if (state.value.selectedThreadId == threadId) clearConversation()
            state.value.activeServerId?.let { store.saveDraft(it, threadId, "") }
            saveThreads()
            return
        }
        if (method == "thread/status/changed") {
            val status = threadStatus(params.obj("status"))
            mutableState.update {
                it
                    .copy(
                        loadedThreadStatuses = it.loadedThreadStatuses + (threadId to status),
                        threads =
                            it.threads.map { thread ->
                                if (thread.serverId == state.value.activeServerId &&
                                    thread.id == threadId
                                ) {
                                    thread.copy(status = status, updatedAt = System.currentTimeMillis() / 1000)
                                } else {
                                    thread
                                }
                            },
                    )
            }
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
                    if (agent == null) state else state.copy(
                        threads = state.threads.map { if (it == agent) it.copy(updatedAt = System.currentTimeMillis() / 1000) else it },
                    )
                }
            }
            return
        }
        val turnId = params.string("turnId")
        when (method) {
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
                if (method == "item/completed" && item.string("type") == "collabAgentToolCall") refreshAgentThreads(threadId)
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
            -> {
                val kind =
                    when {
                        method.contains("commandExecution") -> "commandExecution"
                        method.contains("fileChange") -> "fileChange"
                        method.contains("reasoning") -> "reasoning"
                        method.contains("plan") -> "plan"
                        else -> "agentMessage"
                    }
                reducer.delta(turnId, params.string("itemId"), kind, params.string("delta"), method.contains("outputDelta"))
                publishItems()
            }

            "turn/diff/updated" -> {
                reducer.put(ConversationItem("diff:$turnId", turnId, "fileChange", params.string("diff")))
                publishItems()
            }

            "turn/plan/updated" -> {
                val plan =
                    params.array("plan").joinToString("\n") { value ->
                        val row = value as? JsonObject
                        "- ${row?.string("status")}: ${row?.string("step")}"
                    }
                reducer.put(ConversationItem("plan:$turnId", turnId, "plan", params.string("explanation") + "\n" + plan))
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
