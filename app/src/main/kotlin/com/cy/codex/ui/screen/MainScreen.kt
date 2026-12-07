package com.cy.codex.ui.screen

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.CodexLogo
import com.cy.codex.ui.component.NavigationLogo
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.styles.Navigation
import com.cy.codex.ui.styles.NavigationMenuItem
import com.cy.codex.ui.styles.NavigationPage
import com.cy.codex.ui.styles.availableWidth
import com.cy.codex.ui.styles.shellSurfaceTones
import com.cy.codex.ui.styles.shellWindowInsets
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Computer
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private enum class Destination { Chats, Settings }

private sealed interface BodyPage {
    data object Home : BodyPage

    data class Chat(
        val server: String?,
        val thread: String,
    ) : BodyPage

    data class Settings(
        val section: SettingsSection,
    ) : BodyPage
}

private fun BodyPage.order() =
    when (this) {
        BodyPage.Home -> 0
        is BodyPage.Chat -> 1
        is BodyPage.Settings -> 2 + section.ordinal
    }

@Composable
fun MainScreen(
    state: ClientState,
    actions: ClientActions,
    modifier: Modifier = Modifier,
) {
    var destination by rememberSaveable { mutableStateOf(Destination.Chats) }
    var section by rememberSaveable { mutableStateOf(SettingsSection.Connections) }
    var railPinned by rememberSaveable { mutableStateOf(false) }
    var dockedMenu by rememberSaveable { mutableStateOf(true) }
    var showOverview by rememberSaveable { mutableStateOf(false) }
    var sessionDialog by rememberSaveable { mutableStateOf(false) }
    var createProjectOnly by rememberSaveable { mutableStateOf(false) }
    var addingServerForSession by rememberSaveable { mutableStateOf(false) }
    var addServerRequested by rememberSaveable { mutableStateOf(false) }
    var showRequests by rememberSaveable { mutableStateOf(false) }
    val query = rememberTextFieldState()
    val listState = rememberLazyListState()
    val pageState = rememberSaveableStateHolder()
    val dialogBackdrop = rememberLayerBackdrop()
    val threadLabel = stringResource(R.string.nav_threads)
    val settingsLabel = stringResource(R.string.nav_settings)
    val visibleThreadId = if (destination == Destination.Chats && !showOverview) state.selectedThreadId else null

    fun addServerForProject() {
        sessionDialog = false
        addingServerForSession = true
        destination = Destination.Settings
        section = SettingsSection.Connections
        addServerRequested = true
    }

    fun openProjectPicker(projectOnly: Boolean) {
        createProjectOnly = projectOnly
        if (state.servers.isEmpty()) addServerForProject() else sessionDialog = true
    }

    fun returnToPicker() {
        if (addingServerForSession) {
            addingServerForSession = false
            destination = Destination.Chats
            sessionDialog = state.servers.isNotEmpty()
        }
    }

    fun openChat() {
        destination = Destination.Chats
        showOverview = false
    }

    val conversationActions =
        object : ClientActions by actions {
            override fun newThread() = openProjectPicker(false)
        }
    val notices: @Composable () -> Unit = {
        ClientNotices(state, actions, showReconnect = false)
        if (state.approvals.isNotEmpty()) {
            Button(onClick = { showRequests = true }) {
                Text(stringResource(R.string.approval_pending, state.approvals.size))
            }
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .layerBackdrop(dialogBackdrop)
            .background(shellSurfaceTones().background),
    ) {
        val compact = shellWindowInsets.availableWidth(maxWidth) < 720.dp

        fun showMenu(target: Destination) {
            if (destination != target) {
                addingServerForSession = false
                addServerRequested = false
            }
            destination = target
        }

        fun backToChats() {
            showOverview = true
            showMenu(Destination.Chats)
        }

        BackHandler(destination == Destination.Settings || visibleThreadId != null) {
            if (destination == Destination.Settings) showMenu(Destination.Chats) else backToChats()
        }

        val menu: @Composable (Destination, () -> Unit) -> Unit = { target, dismiss ->
            when (target) {
                Destination.Chats -> {
                    pageState.SaveableStateProvider("workspace-menu") {
                        Column(Modifier.fillMaxSize().testTag("workspace-menu")) {
                            ProjectThreadList(
                                state = state,
                                actions = actions,
                                query = query,
                                listState = listState,
                                showSetupAction = compact,
                                visibleThreadId = visibleThreadId,
                                onNewThread = {
                                    dismiss()
                                    openProjectPicker(false)
                                },
                                onNewProject = {
                                    dismiss()
                                    openProjectPicker(true)
                                },
                                onNewProjectThread = { project ->
                                    dismiss()
                                    openChat()
                                    actions.createProject(project.serverId, project.name, project.cwd, startThread = true)
                                },
                                onSelect = { projectId, threadId ->
                                    dismiss()
                                    openChat()
                                    actions.selectProjectThread(projectId, threadId)
                                },
                            )
                        }
                    }
                }

                Destination.Settings -> {
                    SettingsMenu(section) { selected ->
                        dismiss()
                        destination = Destination.Settings
                        section = selected
                        if (selected != SettingsSection.Connections) addingServerForSession = false
                    }
                }
            }
        }
        Navigation(
            singlePane = compact,
            listVisible = dockedMenu,
            railPinned = railPinned,
            blurSystemBars = visibleThreadId == null,
            header = {
                NavigationLogo(expanded = if (compact) railPinned else dockedMenu, pin = compact) {
                    if (compact) railPinned = !railPinned else dockedMenu = !dockedMenu
                }
            },
            topItems = {
                item(Destination.Chats, destination == Destination.Chats, { showMenu(Destination.Chats) }, threadLabel) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.Messages), contentDescription = null, modifier = Modifier.fillMaxSize())
                }
            },
            bottomItems = {
                item(Destination.Settings, destination == Destination.Settings, { showMenu(Destination.Settings) }, settingsLabel) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.Settings), contentDescription = null, modifier = Modifier.fillMaxSize())
                }
            },
            listCard = { menu(destination) {} },
            previewCard = { target, dismiss -> menu(target as Destination, dismiss) },
        ) {
            val body =
                when {
                    visibleThreadId != null -> BodyPage.Chat(state.activeServerId, visibleThreadId)
                    destination == Destination.Settings -> BodyPage.Settings(section)
                    else -> BodyPage.Home
                }
            NavigationPage(body, BodyPage::order, Modifier.fillMaxSize().testTag("shell-body")) { page ->
                if (page is BodyPage.Chat) {
                    // The outgoing chat keeps its last timeline until its exit transition finishes.
                    var shown by remember { mutableStateOf(state) }
                    if (state.selectedThreadId == page.thread && state.activeServerId == page.server) shown = state
                    pageState.SaveableStateProvider("conversation/${page.server}/${page.thread}") {
                        AgentConversations(shown, conversationActions, onBack = ::backToChats)
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        if (state.busy || state.connection == ConnectionStatus.CONNECTING || state.error != null ||
                            (state.requiresLogin && state.connection == ConnectionStatus.CONNECTED) || state.approvals.isNotEmpty()
                        ) {
                            Column(Modifier.windowInsetsPadding(shellWindowInsets.only(WindowInsetsSides.Top))) { notices() }
                        }
                        if (page is BodyPage.Settings) {
                            pageState.SaveableStateProvider(page.section) {
                                ConnectionScreen(
                                    state = state,
                                    actions = actions,
                                    modifier = Modifier.weight(1f),
                                    section = page.section,
                                    addServerRequested = page == body && addServerRequested,
                                    onAddServerHandled = { addServerRequested = false },
                                    onAddServerCancelled = ::returnToPicker,
                                    onServerSaved = ::returnToPicker,
                                    backdrop = dialogBackdrop,
                                )
                            }
                        } else {
                            WorkspaceHome(
                                state,
                                Modifier.weight(1f).windowInsetsPadding(shellWindowInsets.only(WindowInsetsSides.Vertical)),
                            ) {
                                openProjectPicker(projectOnly = state.projects.isEmpty() && state.servers.isNotEmpty())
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
    if (showRequests) {
        val request = state.approvals.firstOrNull()
        if (request == null) {
            LaunchedEffect(Unit) { showRequests = false }
        } else {
            ShellDialog(show = true, onDismissRequest = { showRequests = false }, backdrop = dialogBackdrop) {
                ApprovalPanel(state, actions, request)
            }
        }
    }
    state.hostChallenge?.let { HostKeyDialog(it, actions, dialogBackdrop) }
}

@Composable
private fun SettingsMenu(
    section: SettingsSection,
    onSelect: (SettingsSection) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .testTag("settings-menu")
            .verticalScroll(rememberScrollState())
            .selectableGroup()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.nav_settings),
            modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 12.dp).semantics { heading() },
            style = MiuixTheme.textStyles.title3,
        )
        SettingsSection.entries.forEach { entry ->
            val symbol = if (entry == SettingsSection.Connections) MiuixIcons.Symbol.Computer else MiuixIcons.Symbol.Settings
            NavigationMenuItem(
                title = stringResource(entry.title),
                selected = entry == section,
                onClick = { onSelect(entry) },
                modifier = Modifier.testTag("settings-${entry.name}"),
                icon = {
                    Icon(rememberSymbolPainter(symbol), contentDescription = null, modifier = Modifier.size(20.dp))
                },
            )
        }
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
            Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(24.dp),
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
