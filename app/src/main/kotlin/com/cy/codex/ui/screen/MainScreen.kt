package com.cy.codex.ui.screen

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.NavigationLogo
import com.cy.codex.ui.styles.LocalNavigationContentStart
import com.cy.codex.ui.styles.Navigation
import com.cy.codex.ui.styles.shellSurfaceTones
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MainScreen(
    state: ClientState,
    actions: ClientActions,
    modifier: Modifier = Modifier,
) {
    var connectionDetail by rememberSaveable { mutableStateOf(false) }
    var connectionPage by rememberSaveable { mutableStateOf(false) }
    var sessionDialog by rememberSaveable { mutableStateOf(false) }
    var createProjectOnly by rememberSaveable { mutableStateOf(false) }
    var addingServerForSession by rememberSaveable { mutableStateOf(false) }
    var showRequests by rememberSaveable { mutableStateOf(false) }
    var addServerRequested by rememberSaveable { mutableStateOf(false) }
    var listVisible by rememberSaveable { mutableStateOf(true) }
    var detailPage by rememberSaveable { mutableStateOf(state.selectedThreadId != null) }
    val query = rememberTextFieldState()
    val listState = rememberLazyListState()
    var observedThreadId by rememberSaveable { mutableStateOf(state.selectedThreadId) }
    var observedServerId by rememberSaveable { mutableStateOf(state.activeServerId) }
    LaunchedEffect(state.activeServerId, state.selectedThreadId) {
        if (state.selectedThreadId != observedThreadId || state.activeServerId != observedServerId) {
            detailPage = state.selectedThreadId != null
            if (detailPage) {
                connectionPage = false
                connectionDetail = false
            }
            observedThreadId = state.selectedThreadId
            observedServerId = state.activeServerId
        }
    }
    val threadLabel = stringResource(R.string.nav_threads)
    val connectionLabel = stringResource(R.string.nav_connection)
    val returnToBrowser = {
        if (addingServerForSession) {
            addingServerForSession = false
            sessionDialog = state.servers.isNotEmpty()
        }
        addServerRequested = false
        detailPage = false
        connectionPage = false
        connectionDetail = false
    }

    fun openConnectionSettings(addServer: Boolean) {
        connectionDetail = !listVisible
        connectionPage = true
        addServerRequested = addServer
    }

    val addServerForProject = {
        sessionDialog = false
        addingServerForSession = true
        openConnectionSettings(addServer = true)
    }

    fun openProjectPicker(projectOnly: Boolean) {
        createProjectOnly = projectOnly
        if (state.servers.isEmpty()) addServerForProject() else sessionDialog = true
    }
    val startSession = { openProjectPicker(projectOnly = false) }
    val conversationActions =
        object : ClientActions by actions {
            override fun newThread() = startSession()
        }
    // Dialogs sample the whole shell; the recording layer sits below every overlay host.
    val dialogBackdrop = rememberLayerBackdrop()
    val connectionScreen: @Composable (Modifier) -> Unit = { screenModifier ->
        ConnectionScreen(
            state = state,
            actions = actions,
            modifier = screenModifier,
            addServerRequested = addServerRequested,
            onAddServerHandled = { addServerRequested = false },
            onAddServerCancelled = { if (addingServerForSession) returnToBrowser() },
            onServerSaved = {
                if (addingServerForSession) returnToBrowser()
            },
            backdrop = dialogBackdrop,
        )
    }
    val notices: @Composable () -> Unit = {
        ClientNotices(state, actions, showReconnect = false)
        if (state.approvals.isNotEmpty()) {
            Button(onClick = { showRequests = true }) {
                Text(stringResource(R.string.approval_pending, state.approvals.size))
            }
        }
    }
    val listStateHolder = rememberSaveableStateHolder()
    val threadList: @Composable (onNavigate: () -> Unit) -> Unit = { onNavigate ->
        listStateHolder.SaveableStateProvider("thread-list") {
            ProjectThreadList(
                state = state,
                actions = actions,
                query = query,
                listState = listState,
                onNewThread = {
                    onNavigate()
                    startSession()
                },
                onNewProject = {
                    onNavigate()
                    openProjectPicker(projectOnly = true)
                },
                onNewProjectThread = { project ->
                    onNavigate()
                    actions.createProject(project.serverId, project.name, project.cwd, startThread = true)
                },
                onSelect = { projectId, threadId ->
                    onNavigate()
                    actions.selectProjectThread(projectId, threadId)
                    connectionPage = false
                    connectionDetail = false
                    detailPage = state.selectedProjectId == projectId && state.selectedThreadId == threadId
                },
            )
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().imePadding()) {
        val compact = maxWidth < 760.dp
        BackHandler((compact && detailPage) || connectionPage) {
            returnToBrowser()
        }
        Box(Modifier.fillMaxSize().layerBackdrop(dialogBackdrop)) {
            if (compact && connectionPage && connectionDetail) {
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    IconAction(ClientGlyph.BACK, stringResource(R.string.conversation_back), onClick = returnToBrowser)
                    notices()
                    connectionScreen(Modifier.weight(1f))
                }
            } else if (compact && detailPage && !connectionPage) {
                Conversation(
                    state = state,
                    actions = conversationActions,
                    onBack = returnToBrowser,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // The page fills the window as the background; the rail and list float over it.
                Navigation(
                    listVisible = listVisible,
                    pageVisible = !compact,
                    header = {
                        NavigationLogo(
                            expanded = listVisible,
                            onClick = { listVisible = !listVisible },
                        )
                    },
                    topItems = {
                        item(
                            "threads",
                            selected = !connectionPage,
                            onClick = returnToBrowser,
                            contentDescription = threadLabel,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Messages),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    },
                    bottomItems = {
                        item(
                            "connection",
                            selected = connectionPage,
                            onClick = { openConnectionSettings(addServer = false) },
                            contentDescription = connectionLabel,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    },
                    previewCard = { destination, dismiss ->
                        if (destination == "connection") {
                            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                                ArrowPreference(
                                    title = stringResource(R.string.nav_connection),
                                    onClick = {
                                        dismiss()
                                        openConnectionSettings(addServer = false)
                                    },
                                )
                                ArrowPreference(
                                    title = stringResource(R.string.server_add),
                                    onClick = {
                                        dismiss()
                                        openConnectionSettings(addServer = true)
                                    },
                                )
                            }
                        } else {
                            threadList(dismiss)
                        }
                    },
                    listCard = {
                        if (compact) {
                            Column(Modifier.fillMaxSize()) {
                                notices()
                                Box(Modifier.weight(1f)) {
                                    if (connectionPage) {
                                        connectionScreen(Modifier)
                                    } else {
                                        threadList {}
                                    }
                                }
                            }
                        } else {
                            threadList {}
                        }
                    },
                ) { shellBackdrop ->
                    when {
                        connectionPage -> {
                            ShellPage(shellBackdrop) {
                                Column(Modifier.fillMaxSize()) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .windowInsetsPadding(
                                                WindowInsets.safeDrawing.only(
                                                    WindowInsetsSides.Top +
                                                        WindowInsetsSides.Horizontal,
                                                ),
                                            ).padding(start = LocalNavigationContentStart.current),
                                    ) { notices() }
                                    connectionScreen(
                                        Modifier
                                            .weight(1f)
                                            .windowInsetsPadding(
                                                WindowInsets.safeDrawing.only(
                                                    WindowInsetsSides.Bottom +
                                                        WindowInsetsSides.Horizontal,
                                                ),
                                            ).padding(start = LocalNavigationContentStart.current),
                                    )
                                }
                            }
                        }

                        detailPage -> {
                            Conversation(
                                state = state,
                                actions = conversationActions,
                                onBack = returnToBrowser,
                                modifier = Modifier.fillMaxSize(),
                                backdrop = shellBackdrop,
                            )
                        }

                        else -> {
                            ShellPage(shellBackdrop) {
                                Column(Modifier.fillMaxSize()) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .windowInsetsPadding(
                                                WindowInsets.safeDrawing.only(
                                                    WindowInsetsSides.Top +
                                                        WindowInsetsSides.Horizontal,
                                                ),
                                            ).padding(start = LocalNavigationContentStart.current),
                                    ) { notices() }
                                    Column(
                                        modifier =
                                            Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .windowInsetsPadding(
                                                    WindowInsets.safeDrawing.only(
                                                        WindowInsetsSides.Bottom +
                                                            WindowInsetsSides.Horizontal,
                                                    ),
                                                ).padding(start = LocalNavigationContentStart.current)
                                                .padding(24.dp),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        val needsServer = state.servers.isEmpty()
                                        val needsProject = state.projects.isEmpty()
                                        Text(
                                            stringResource(if (needsProject) R.string.home_first_project else R.string.home_new_chat),
                                            style = MiuixTheme.textStyles.title2,
                                        )
                                        if (needsProject) {
                                            Spacer(Modifier.height(8.dp))
                                            Text(
                                                stringResource(
                                                    if (needsServer) R.string.home_first_connection else R.string.home_project_directory,
                                                ),
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            )
                                        }
                                        Spacer(Modifier.height(16.dp))
                                        Button(
                                            onClick = { openProjectPicker(projectOnly = needsProject && !needsServer) },
                                            enabled = !state.busy,
                                            colors = ButtonDefaults.buttonColorsPrimary(),
                                        ) {
                                            Text(
                                                stringResource(
                                                    when {
                                                        needsServer -> R.string.server_add
                                                        needsProject -> R.string.workspace_add
                                                        else -> R.string.thread_new
                                                    },
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (sessionDialog || addingServerForSession) {
        ProjectSessionDialog(
            state = state,
            actions = actions,
            visible = sessionDialog,
            createProjectOnly = createProjectOnly,
            onDismiss = { sessionDialog = false },
            onCreated = {
                sessionDialog = false
                connectionPage = false
                connectionDetail = false
            },
            onAddServer = addServerForProject,
            backdrop = dialogBackdrop,
        )
    }
    if (showRequests) {
        val request = state.approvals.firstOrNull()
        if (request == null) {
            LaunchedEffect(Unit) { showRequests = false }
        } else {
            GlassDialog(show = true, onDismissRequest = { showRequests = false }, backdrop = dialogBackdrop) {
                ApprovalPanel(state, actions, request)
            }
        }
    }
    state.hostChallenge?.let { HostKeyDialog(it, actions, dialogBackdrop) }
}

/**
 * Full-window page background. Pages that own a recorded layer (the conversation) record it
 * themselves; plain pages record here so the floating cards still sample real content.
 */
@Composable
private fun ShellPage(
    backdrop: LayerBackdrop,
    content: @Composable BoxScope.() -> Unit,
) {
    val background = shellSurfaceTones().background
    Box(
        modifier = Modifier.fillMaxSize().layerBackdrop(backdrop).background(background),
        content = content,
    )
}

@Composable
internal fun ClientNotices(
    state: ClientState,
    actions: ClientActions,
    showReconnect: Boolean = true,
) {
    if (state.busy || state.connection == ConnectionStatus.CONNECTING) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    state.error?.let { message -> ErrorBanner(message, actions::dismissError) }
    if (state.requiresLogin && state.connection == ConnectionStatus.CONNECTED) {
        val uriHandler = LocalUriHandler.current
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            val login = state.loginChallenge
            if (login == null) {
                Text(stringResource(R.string.connection_login_required))
                Button(onClick = actions::startLogin, enabled = !state.busy) { Text(stringResource(R.string.login_start)) }
            } else {
                val clipboard = LocalClipboard.current
                val scope = rememberCoroutineScope()
                val codeLabel = stringResource(R.string.login_copy_code)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectionContainer(Modifier.weight(1f)) { Text(stringResource(R.string.login_code, login.code)) }
                    IconAction(ClientGlyph.COPY, codeLabel) {
                        scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(codeLabel, login.code))) }
                    }
                }
                Button(onClick = { uriHandler.openUri(login.url) }) { Text(stringResource(R.string.login_open)) }
                Button(onClick = actions::cancelLogin, enabled = !state.busy) { Text(stringResource(R.string.login_cancel)) }
            }
        }
    } else if (showReconnect && state.connection == ConnectionStatus.DISCONNECTED && state.selectedThreadId != null) {
        state.activeServerId?.let { id ->
            val server = state.servers.find { it.id == id } ?: return@let
            Button(onClick = { actions.connectServer(id) }, enabled = !state.busy) {
                Text(stringResource(R.string.home_reconnect, server.name))
            }
        }
    }
}

@Composable
internal fun IconAction(
    glyph: ClientGlyph,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier =
            Modifier.size(48.dp).semantics {
                contentDescription = label
                if (!enabled) disabled()
            },
    ) {
        ClientIcon(glyph, Modifier.size(24.dp))
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Card(
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(8.dp),
    ) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer(Modifier.weight(1f)) {
                Text(message, style = MiuixTheme.textStyles.body2, modifier = Modifier.padding(vertical = 10.dp))
            }
            IconAction(ClientGlyph.CLOSE, stringResource(R.string.dismiss), onClick = onDismiss)
        }
    }
}

@Composable
internal fun statusLabel(status: String): String =
    when (status) {
        "inProgress", "running", "active" -> stringResource(R.string.status_running)
        "completed" -> stringResource(R.string.status_completed)
        "waitingOnApproval" -> stringResource(R.string.status_approval)
        "waitingOnUserInput" -> stringResource(R.string.status_question)
        "systemError", "failed", "error" -> stringResource(R.string.status_failed)
        "interrupted" -> stringResource(R.string.status_interrupted)
        "retrying" -> stringResource(R.string.status_retrying)
        "idle", "notLoaded" -> stringResource(R.string.status_idle)
        else -> status
    }
