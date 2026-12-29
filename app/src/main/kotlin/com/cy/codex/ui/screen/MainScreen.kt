package com.cy.codex.ui.screen

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.PendingApproval
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.CodexLogo
import com.cy.codex.ui.component.DialogTarget
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.styles.LocalWorkspaceViewport
import com.cy.codex.ui.styles.Navigation
import com.cy.codex.ui.styles.PanelShadow
import com.cy.codex.ui.styles.availableWidth
import com.cy.codex.ui.styles.glassStyle
import com.cy.codex.ui.styles.screenEdgeBlurHeight
import com.cy.codex.ui.styles.shellSurfaceTones
import com.cy.codex.ui.styles.shellWindowInsets
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassPopupSizing
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Rename
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class Destination { Chats, Settings }

@Composable
fun MainScreen(
    state: ClientState,
    actions: ClientActions,
    modifier: Modifier = Modifier,
    notificationRequest: PendingApproval? = null,
    onCloseNotification: () -> Unit = {},
) {
    var destination by rememberSaveable { mutableStateOf(Destination.Chats) }
    var dockedMenu by rememberSaveable { mutableStateOf(true) }
    var showOverview by rememberSaveable { mutableStateOf(false) }
    var pickerSession by rememberSaveable { mutableIntStateOf(0) }
    var sessionDialog by rememberSaveable { mutableStateOf(false) }
    var createProjectOnly by rememberSaveable { mutableStateOf(false) }
    var addingServerForSession by rememberSaveable { mutableStateOf(false) }
    var showRequests by rememberSaveable { mutableStateOf(false) }
    var threadMenuOpen by remember { mutableStateOf(false) }
    var threadMenuAnchor by remember { mutableStateOf(Rect.Zero) }
    var actionServer by rememberSaveable { mutableStateOf<String?>(null) }
    var actionThread by rememberSaveable { mutableStateOf<String?>(null) }
    var threadAction by rememberSaveable { mutableStateOf<ThreadAction?>(null) }
    val actionTarget = actionThread?.let { id -> state.threads.firstOrNull { it.serverId == actionServer && it.id == id } }
    val query = rememberTextFieldState()
    val listState = rememberLazyListState()
    val pageState = rememberSaveableStateHolder()
    val dialogBackdrop = rememberLayerBackdrop(backgroundColor = shellSurfaceTones().background)
    val notify = rememberErrorToast()
    LaunchedEffect(state.error) {
        state.error?.let {
            notify(it)
            actions.dismissError()
        }
    }
    val visibleThreadId = if (destination == Destination.Chats && !addingServerForSession && !showOverview) state.selectedThreadId else null

    fun addServerForProject() {
        sessionDialog = false
        addingServerForSession = true
        destination = Destination.Chats
    }

    fun openProjectPicker(projectOnly: Boolean) {
        pickerSession++
        createProjectOnly = projectOnly
        if (state.servers.isEmpty()) addServerForProject() else sessionDialog = true
    }

    fun returnToPicker() {
        addingServerForSession = false
        sessionDialog = state.servers.isNotEmpty()
    }

    fun openChat() {
        addingServerForSession = false
        destination = Destination.Chats
        showOverview = false
    }

    val notices: @Composable () -> Unit = {
        ClientNotices(state, actions)
        if (state.approvals.isNotEmpty()) {
            Button(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), onClick = { showRequests = true }) {
                Text(stringResource(R.string.approval_pending, state.approvals.size))
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val compact = shellWindowInsets.availableWidth(maxWidth) < 720.dp
        var compactMenu by remember(compact) { mutableStateOf(false) }
        val dismissMenu = { compactMenu = false }
        val edgeHeight = screenEdgeBlurHeight(maxHeight)
        val safeInsets = shellWindowInsets.only(WindowInsetsSides.Vertical)
        val homeInsets = safeInsets.union(WindowInsets(top = edgeHeight, bottom = edgeHeight))

        fun backToChats() {
            showOverview = true
            destination = Destination.Chats
        }

        val settings = destination == Destination.Settings
        BackHandler(settings || visibleThreadId != null) {
            if (settings) destination = Destination.Chats else backToChats()
        }
        Navigation(
            scene = dialogBackdrop,
            compact = compact,
            expanded = if (compact) compactMenu else dockedMenu,
            onExpandedChange = { if (compact) compactMenu = it else dockedMenu = it },
            blurSystemBars = visibleThreadId == null && !settings && !addingServerForSession,
            showToggle = !addingServerForSession,
            sidebar = {
                pageState.SaveableStateProvider("workspace-menu") {
                    ProjectThreadList(
                        state = state,
                        actions = actions,
                        query = query,
                        listState = listState,
                        onContextMenu = { thread, bounds ->
                            actionServer = thread.serverId
                            actionThread = thread.id
                            threadMenuAnchor = bounds
                            threadMenuOpen = true
                        },
                        compact = compact,
                        visibleThreadId = visibleThreadId,
                        settingsSelected = settings,
                        onSettings = {
                            dismissMenu()
                            addingServerForSession = false
                            destination = if (settings) Destination.Chats else Destination.Settings
                        },
                        onNewThread = {
                            dismissMenu()
                            openProjectPicker(false)
                        },
                        onNewProject = {
                            dismissMenu()
                            openProjectPicker(true)
                        },
                        onNewProjectThread = { project ->
                            dismissMenu()
                            openChat()
                            actions.createProject(project.serverId, project.name, project.cwd, startThread = true)
                        },
                        onSelect = { projectId, threadId ->
                            dismissMenu()
                            openChat()
                            actions.selectProjectThread(projectId, threadId)
                        },
                    )
                }
            },
        ) {
            if (visibleThreadId != null) {
                Box(Modifier.fillMaxSize().testTag("shell-body")) {
                    pageState.SaveableStateProvider("conversation/${state.activeServerId}/$visibleThreadId") {
                        AgentConversations(state, actions, onBack = ::backToChats)
                    }
                }
            } else {
                val viewport = LocalWorkspaceViewport.current
                Box(
                    Modifier.fillMaxSize().padding(start = viewport.start, end = viewport.end),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(Modifier.widthIn(max = viewport.columnWidth).fillMaxSize().testTag("shell-body")) {
                        val pageInsets = if (settings || addingServerForSession) safeInsets else homeInsets
                        val hasNotices =
                            state.busy || state.connection == ConnectionStatus.CONNECTING ||
                                (state.requiresLogin && state.connection == ConnectionStatus.CONNECTED) || state.approvals.isNotEmpty()
                        if (hasNotices) {
                            Column(Modifier.windowInsetsPadding(pageInsets.only(WindowInsetsSides.Top))) { notices() }
                        }
                        val bodyInsets = if (hasNotices) pageInsets.only(WindowInsetsSides.Bottom) else pageInsets
                        if (addingServerForSession) {
                            ServerEditor(
                                state = state,
                                actions = actions,
                                server = null,
                                accountOnly = false,
                                pageInsets = bodyInsets,
                                modifier = Modifier.weight(1f),
                                backdrop = dialogBackdrop,
                                onCancel = ::returnToPicker,
                                onSaved = ::returnToPicker,
                                onRemove = {},
                            )
                        } else if (settings) {
                            pageState.SaveableStateProvider("settings") {
                                ConnectionScreen(
                                    state = state,
                                    actions = actions,
                                    pageInsets = bodyInsets,
                                    modifier = Modifier.weight(1f),
                                    backdrop = dialogBackdrop,
                                    onBack = { destination = Destination.Chats },
                                )
                            }
                        } else {
                            WorkspaceHome(
                                state,
                                Modifier.weight(1f).windowInsetsPadding(bodyInsets),
                            ) {
                                openProjectPicker(projectOnly = state.projects.isEmpty() && state.servers.isNotEmpty())
                            }
                        }
                    }
                }
            }
        }
        val canRename = actionTarget != null && !state.busy && state.connectionFor(actionTarget.serverId) == ConnectionStatus.CONNECTED
        val canArchive = actionTarget != null && state.canArchiveThread(actionTarget)
        val density = LocalDensity.current
        val gap = with(density) { 8.dp.toPx() }
        // GlassPopup expands down from top or up from bottom. Keep either origin outside the row.
        val edges = threadMenuAnchor.copy(top = threadMenuAnchor.bottom + gap, bottom = threadMenuAnchor.top - gap)
        val above = edges.bottom - shellWindowInsets.getTop(density)
        val below = with(density) { maxHeight.toPx() } - shellWindowInsets.getBottom(density) - edges.top
        val available = with(density) { maxOf(above, below).toDp() } - GlassPopupDefaults.SafeMargin
        GlassPopup(
            show = threadMenuOpen && actionTarget != null,
            onDismissRequest = { threadMenuOpen = false },
            anchorBounds = edges,
            backdrop = dialogBackdrop,
            horizontalAlignment = if (LocalLayoutDirection.current == LayoutDirection.Ltr) Alignment.Start else Alignment.End,
            visuals = GlassPopupDefaults.visuals(style = glassStyle, shadow = PanelShadow),
            sizing = GlassPopupSizing(maxHeight = available.coerceIn(0.dp, GlassPopupDefaults.MaxHeight)),
        ) {
            GlassPopupItem(
                text = stringResource(R.string.conversation_rename),
                icon = remember { MiuixIcons.Symbol.Rename.toImageVector() },
                enabled = canRename,
                onClick = {
                    threadMenuOpen = false
                    threadAction = ThreadAction.Rename
                },
            )
            GlassPopupItem(
                text = stringResource(R.string.conversation_archive),
                icon = remember { MiuixIcons.Symbol.Folder.toImageVector() },
                enabled = canArchive,
                onClick = {
                    threadMenuOpen = false
                    threadAction = ThreadAction.Archive
                },
            )
        }
        val target = actionTarget?.let { thread -> threadAction?.let { it to thread } }
        DialogTarget(target) { (action, thread), show, finished ->
            ThreadActionDialog(
                show = show,
                operation = action,
                thread = thread,
                enabled = if (action == ThreadAction.Rename) canRename else canArchive,
                actions = actions,
                backdrop = dialogBackdrop,
                onDismiss = { threadAction = null },
                onDismissFinished = finished,
            )
        }
        if (actionTarget == null && (threadMenuOpen || threadAction != null)) {
            LaunchedEffect(Unit) {
                threadMenuOpen = false
                threadAction = null
            }
        }
    }
    // Starting a fresh picker clears its draft. Visiting the server editor keeps the current one.
    key(pickerSession) {
        ProjectSessionDialog(
            state = state,
            actions = actions,
            visible = sessionDialog,
            createProjectOnly = createProjectOnly,
            onDismiss = { sessionDialog = false },
            onCreated = {
                sessionDialog = false
                if (createProjectOnly) {
                    destination = Destination.Chats
                } else {
                    openChat()
                }
            },
            onAddServer = ::addServerForProject,
            backdrop = dialogBackdrop,
        )
    }
    val request = notificationRequest ?: state.approvals.firstOrNull()?.takeIf { showRequests }
    LaunchedEffect(notificationRequest, state.approvals.isEmpty()) {
        if (notificationRequest != null || state.approvals.isEmpty()) showRequests = false
    }
    DialogTarget(request) { approval, show, finished ->
        ShellDialog(
            show = show,
            onDismissRequest = { if (notificationRequest != null) onCloseNotification() else showRequests = false },
            onDismissFinished = finished,
            backdrop = dialogBackdrop,
        ) {
            key(approval.id) { ApprovalPanel(state, actions, approval) }
        }
    }
    DialogTarget(state.hostChallenge) { challenge, show, finished ->
        HostKeyDialog(challenge, actions, dialogBackdrop, show = show, onDismissFinished = finished)
    }
}

@Composable
private fun WorkspaceHome(
    state: ClientState,
    modifier: Modifier,
    onStart: () -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CodexLogo(Modifier.size(48.dp))
            val needsServer = state.servers.isEmpty()
            val needsProject = state.projects.isEmpty()
            Text(
                stringResource(if (needsProject) R.string.home_first_project else R.string.home_new_chat),
                style = MiuixTheme.textStyles.title2,
                textAlign = TextAlign.Center,
            )
            if (needsProject) {
                Text(
                    stringResource(if (needsServer) R.string.home_first_connection else R.string.home_project_directory),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
            Button(onClick = onStart, enabled = !state.busy, colors = ButtonDefaults.buttonColorsPrimary()) {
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

@Composable
internal fun ClientNotices(
    state: ClientState,
    actions: ClientActions,
) {
    if (state.busy || state.connection == ConnectionStatus.CONNECTING) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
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
        ClientIcon(glyph, Modifier.size(22.dp))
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
