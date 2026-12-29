package com.cy.codex.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.CodexLogo
import com.cy.codex.ui.component.DialogTarget
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.styles.LocalWorkspaceMotion
import com.cy.codex.ui.styles.LocalWorkspaceViewport
import com.cy.codex.ui.styles.NavigationOverlay
import com.cy.codex.ui.styles.NavigationPager
import com.cy.codex.ui.styles.glassStyle
import com.cy.codex.ui.styles.shellSurfaceTones
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ThreadSummary.conversationTitle() = title.ifBlank { preview.ifBlank { stringResource(R.string.thread_untitled) } }

@Composable
internal fun Conversation(
    state: ClientState,
    actions: ClientActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    agents: List<ThreadSummary> = emptyList(),
    pageBackdrop: LayerBackdrop = rememberLayerBackdrop(backgroundColor = shellSurfaceTones().background),
) {
    val thread =
        state.threads.firstOrNull {
            it.id == state.selectedThreadId && it.serverId == state.activeServerId
        }
    val position = rememberSaveable(state.activeServerId, state.selectedThreadId, saver = TimelinePosition.Saver) { TimelinePosition() }
    val scope = rememberCoroutineScope()
    val root = state.selectedThreadId.orEmpty()
    // The pager measures in a separate composition. Its count and keys must read the same snapshot.
    val pages = rememberUpdatedState(remember(agents) { listOf(null) + agents })
    val pager = rememberPagerState { pages.value.size }
    val histories = remember(root, state.activeServerId) { mutableMapOf<String, AgentTimelineState>() }
    val modelMenu = remember(state.activeServerId, root) { ModelMenuState() }
    val editor = remember(state.activeServerId, root) { TextFieldState(state.draft) }
    val notify = rememberErrorToast()
    val currentAgent = agents.getOrNull(pager.settledPage - 1)
    val currentHistory = currentAgent?.let { histories.getOrPut(it.id, ::AgentTimelineState) }

    fun chooseAgent(id: String?) {
        val target = pages.value.indexOfFirst { it?.id == id }
        if (target >= 0) scope.launch { pager.animateScrollToPage(target) }
    }

    fun back() {
        if (currentAgent == null) onBack() else chooseAgent(null)
    }
    BackHandler(currentAgent != null) { back() }
    val sidebarButton = LocalWorkspaceViewport.current.sidebarButton
    val backLabel = stringResource(if (currentAgent != null) R.string.agent_return_main else R.string.conversation_back)
    val latestLabel = stringResource(R.string.conversation_latest)
    var showApprovals by rememberSaveable(state.activeServerId, root, state.approvals.isNotEmpty()) { mutableStateOf(false) }
    val title = thread?.conversationTitle() ?: stringResource(R.string.thread_new)
    val directory = thread?.cwd ?: state.cwd
    val project = state.projects.firstOrNull { it.serverId == state.activeServerId && it.cwd == directory }
    val projectName = project?.name ?: directory.trimEnd('/').substringAfterLast('/')
    val server = state.servers.firstOrNull { it.id == state.activeServerId }
    val canEdit = state.connection == ConnectionStatus.CONNECTED && !state.busy && state.selectedThreadId != null
    BoxWithConstraints(modifier.fillMaxSize()) {
        val windowHeight = maxHeight
        val shortWindow = windowHeight < 480.dp
        val tightHeight = windowHeight < 300.dp
        ConversationFrame(
            modifier = Modifier.layerBackdrop(pageBackdrop),
            footerVisibility = { (1f - pager.currentPage - pager.currentPageOffsetFraction).coerceIn(0f, 1f) },
            header = { backdrop ->
                if (sidebarButton) Spacer(Modifier.size(GlassTopAppBarDefaults.ButtonSize))
                if (!sidebarButton || currentAgent != null) {
                    ConversationButton(
                        ClientGlyph.BACK,
                        backLabel,
                        backdrop,
                        modifier = Modifier.testTag("conversation-back"),
                        onClick = ::back,
                    )
                }
                val location = listOfNotNull(server?.name, projectName.takeIf(String::isNotBlank)).joinToString(" · ")
                PagedConversationTitle(
                    pager = pager,
                    mainTitle = title,
                    titleKey = thread?.let { LocalWorkspaceMotion.current?.titleFor(it.serverId, it.id) },
                    mainSubtitle = location,
                    agents = agents,
                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                )
            },
            menu = {
                val items = currentHistory?.entries ?: state.items
                val change = items.indexOfLast { it.kind == "fileChange" }
                agentMenuEntries(
                    agents = agents,
                    selectedAgentId = currentAgent?.id,
                    projectName = currentAgent?.cwd?.trimEnd('/')?.substringAfterLast('/') ?: projectName,
                    branch = if (currentAgent == null) thread?.gitBranch else currentAgent.gitBranch,
                    onChooseAgent = ::chooseAgent,
                    onShowChange =
                        change.takeIf { it >= 0 }?.let { index ->
                            {
                                val hasOlder = if (currentHistory == null) state.hasOlder else currentHistory.olderCursor != null
                                val target = currentHistory?.position ?: position
                                scope.launch { target.showChange(index + if (hasOlder) 1 else 0) }
                            }
                        },
                    onRefresh =
                        currentHistory?.takeIf { state.connection == ConnectionStatus.CONNECTED }?.let { history ->
                            { history.refresh++ }
                        },
                )
            },
            notices = {
                Column(
                    Modifier
                        .widthIn(max = 800.dp)
                        .fillMaxWidth()
                        .heightIn(max = windowHeight / 3)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (currentHistory == null) {
                        ClientNotices(state, actions)
                    } else {
                        if (currentHistory.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                        LaunchedEffect(currentHistory, currentHistory.error) {
                            currentHistory.error?.let(notify)
                        }
                    }
                }
            },
            footer = { backdrop ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .testTag("conversation-composer-area")
                        .padding(start = 8.dp, top = 4.dp, end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (state.approvals.isNotEmpty()) {
                        ComposerAction(
                            text = stringResource(R.string.approval_pending, state.approvals.size),
                            backdrop = backdrop,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            onClick = { showApprovals = true },
                        )
                    } else if (!shortWindow && state.activeTurnId != null && state.plan == null && state.goal == null) {
                        Text(
                            statusLabel(state.executionStatus.ifBlank { "running" }),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (state.resumeFailed && state.connection == ConnectionStatus.CONNECTED && state.selectedThreadId != null) {
                        ComposerAction(
                            text = stringResource(R.string.thread_resume_retry),
                            backdrop = backdrop,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            enabled = !state.busy,
                            onClick = { actions.selectThread(state.selectedThreadId) },
                        )
                    } else if (state.connection == ConnectionStatus.DISCONNECTED && state.selectedThreadId != null && server != null) {
                        ComposerAction(
                            text = stringResource(R.string.home_reconnect, server.name),
                            backdrop = backdrop,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            enabled = !state.busy,
                            onClick = { actions.connectServer(server.id) },
                        )
                    }
                    Composer(
                        state = state,
                        editor = editor,
                        actions = actions,
                        windowHeight = windowHeight,
                        tightHeight = tightHeight,
                        backdrop = backdrop,
                        modelMenu = modelMenu,
                    )
                }
            },
            aboveFooter = { backdrop ->
                if (!position.following) {
                    ConversationButton(
                        ClientGlyph.EXPAND,
                        latestLabel,
                        backdrop,
                        modifier = Modifier.padding(bottom = 12.dp),
                        iconSize = 22.dp,
                        onClick = { scope.launch { position.latest() } },
                    )
                }
            },
        ) { mainPadding, agentPadding ->
            val layout = LocalWorkspaceViewport.current
            NavigationPager(pages, pager, pageKey = { it?.id ?: 0 }) { index, agent ->
                if (agent == null) {
                    ConversationTimeline(
                        position = position,
                        entries = state.items,
                        padding = mainPadding,
                        hasOlder = state.hasOlder,
                        canLoad = canEdit,
                        loadOlder = actions::loadOlder,
                        streaming = state.activeTurnId != null && state.items.lastOrNull()?.turnId == state.activeTurnId,
                        modifier = Modifier.testTag("conversation-timeline"),
                    ) {
                        if (state.busy || state.resumeFailed || state.connection == ConnectionStatus.CONNECTING) return@ConversationTimeline
                        Column(
                            Modifier.widthIn(max = layout.readingWidth).fillMaxWidth().padding(28.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (!shortWindow) CodexLogo(Modifier.size(44.dp))
                            Text(
                                if (projectName.isEmpty()) {
                                    stringResource(R.string.thread_empty_conversation)
                                } else {
                                    stringResource(R.string.conversation_project_prompt, projectName)
                                },
                                style = MiuixTheme.textStyles.title2,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    AgentTimeline(
                        agent,
                        histories.getOrPut(agent.id, ::AgentTimelineState),
                        state.connection,
                        actions,
                        active = pager.currentPage == index || pager.targetPage == index,
                        padding = agentPadding,
                    )
                }
            }
        }
        NavigationOverlay(pageBackdrop) { sceneBackdrop ->
            ModelMenuPopup(state, actions, modelMenu, sceneBackdrop)
        }
        val modelAvailable = currentAgent == null && state.canChooseModel()
        LaunchedEffect(modelMenu, modelAvailable) {
            if (!modelAvailable) modelMenu.dismiss()
        }
        DialogTarget(state.approvals.firstOrNull()?.takeIf { showApprovals }) { request, show, finished ->
            ShellDialog(
                show = show,
                onDismissRequest = { showApprovals = false },
                onDismissFinished = finished,
                backdrop = pageBackdrop,
            ) {
                Box(Modifier.heightIn(max = (windowHeight * 0.6f).coerceAtLeast(100.dp))) {
                    key(request.id) { ApprovalPanel(state, actions, request) }
                }
            }
        }
    }
}

@Composable
private fun ConversationButton(
    glyph: ClientGlyph,
    label: String,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
    onClick: () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop,
        style = glassStyle,
        size = GlassTopAppBarDefaults.ButtonSize,
        shadow = null,
        modifier =
            modifier.semantics {
                contentDescription = label
                role = Role.Button
            },
    ) {
        ClientIcon(glyph, Modifier.size(iconSize), color = MiuixTheme.colorScheme.onSurface)
    }
}
