package com.cy.codex.ui.screen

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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MainScreen(
    state: ClientState,
    actions: ClientActions,
    modifier: Modifier = Modifier,
) {
    var connectionPage by rememberSaveable { mutableStateOf(false) }
    var sessionDialog by rememberSaveable { mutableStateOf(false) }
    var createProjectOnly by rememberSaveable { mutableStateOf(false) }
    var addingServerForSession by rememberSaveable { mutableStateOf(false) }
    var addServerRequested by rememberSaveable { mutableStateOf(false) }
    var listVisible by rememberSaveable { mutableStateOf(true) }
    var detailPage by rememberSaveable { mutableStateOf(state.selectedThreadId != null) }
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    var observedThreadId by rememberSaveable { mutableStateOf(state.selectedThreadId) }
    var observedServerId by rememberSaveable { mutableStateOf(state.activeServerId) }
    LaunchedEffect(state.activeServerId, state.selectedThreadId) {
        if (state.selectedThreadId != observedThreadId || state.activeServerId != observedServerId) {
            detailPage = state.selectedThreadId != null
            if (detailPage) connectionPage = false
            observedThreadId = state.selectedThreadId
            observedServerId = state.activeServerId
        }
    }
    val threadLabel = stringResource(R.string.nav_threads)
    val connectionLabel = stringResource(R.string.nav_connection)
    val returnToBrowser = {
        if (addingServerForSession) {
            addingServerForSession = false
            sessionDialog = true
        }
        addServerRequested = false
        detailPage = false
        connectionPage = false
        listVisible = true
    }
    val startSession = {
        createProjectOnly = false
        sessionDialog = true
    }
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
            onServerSaved = {
                if (addingServerForSession) returnToBrowser()
            },
            backdrop = dialogBackdrop,
        )
    }
    val threadList: @Composable () -> Unit = {
        ProjectThreadList(
            state = state,
            actions = actions,
            query = query,
            onQueryChange = { query = it },
            listState = listState,
            onNewThread = startSession,
            onNewProject = {
                createProjectOnly = true
                sessionDialog = true
            },
            onSelect = { projectId, threadId ->
                actions.selectProjectThread(projectId, threadId)
                connectionPage = false
                detailPage = true
            },
        )
    }
    BoxWithConstraints(modifier.fillMaxSize().imePadding()) {
        val compact = maxWidth < 760.dp
        BackHandler((compact && detailPage) || connectionPage) {
            returnToBrowser()
        }
        Box(Modifier.fillMaxSize().layerBackdrop(dialogBackdrop)) {
            if (compact && detailPage && !connectionPage) {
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
                            onClick = {
                                connectionPage = true
                                listVisible = true
                            },
                            contentDescription = connectionLabel,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    },
                    listCard = {
                        if (compact) {
                            Column(Modifier.fillMaxSize()) {
                                ClientNotices(state, actions)
                                Box(Modifier.weight(1f)) {
                                    if (connectionPage) {
                                        connectionScreen(Modifier)
                                    } else {
                                        threadList()
                                    }
                                }
                            }
                        } else {
                            threadList()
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
                                    ) { ClientNotices(state, actions) }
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
                                    ) { ClientNotices(state, actions) }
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
                                        Text(
                                            stringResource(R.string.thread_select),
                                            style = MiuixTheme.textStyles.title3,
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Text(
                                            stringResource(R.string.thread_empty_description),
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
    ProjectSessionDialog(
        state = state,
        actions = actions,
        visible = sessionDialog,
        createProjectOnly = createProjectOnly,
        onDismiss = { sessionDialog = false },
        onCreated = {
            sessionDialog = false
            connectionPage = false
            listVisible = true
        },
        onAddServer = {
            sessionDialog = false
            addingServerForSession = true
            addServerRequested = true
            connectionPage = true
            listVisible = true
        },
        backdrop = dialogBackdrop,
    )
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
) {
    if (state.busy || state.connection == ConnectionStatus.CONNECTING) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    state.error?.let { message -> ErrorBanner(message, actions::dismissError) }
    if (state.requiresLogin && state.connection == ConnectionStatus.CONNECTED) {
        Text(
            stringResource(R.string.connection_login_required),
            Modifier.padding(16.dp),
            color = MiuixTheme.colorScheme.primary,
        )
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
        "failed", "error" -> stringResource(R.string.status_failed)
        "interrupted" -> stringResource(R.string.status_interrupted)
        "retrying" -> stringResource(R.string.status_retrying)
        "idle", "notLoaded" -> stringResource(R.string.status_idle)
        else -> status
    }
