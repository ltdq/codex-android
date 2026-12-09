package com.cy.codex.ui.screen

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ConversationItem
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.CodexLogo
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.component.focusedImePadding
import com.cy.codex.ui.markdown.CodexMarkdown
import com.cy.codex.ui.markdown.ExportTextButton
import com.cy.codex.ui.markdown.TranscriptFormat
import com.cy.codex.ui.markdown.shouldExportText
import com.cy.codex.ui.styles.CardCornerRadius
import com.cy.codex.ui.styles.GlassCard
import com.cy.codex.ui.styles.GlassCardDefaults
import com.cy.codex.ui.styles.LocalConversationLayout
import com.cy.codex.ui.styles.NavigationOverlay
import com.cy.codex.ui.styles.NavigationPager
import com.cy.codex.ui.styles.shellSurfaceTones
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val root = state.selectedThreadId.orEmpty()
    // The pager measures in a separate composition. Its count and keys must read the same snapshot.
    val pages = rememberUpdatedState(remember(agents) { listOf(null) + agents })
    val pager = rememberPagerState { pages.value.size }
    val histories = remember(root, state.activeServerId) { mutableMapOf<String, AgentTimelineState>() }
    val modelMenu = remember(state.activeServerId, root) { ModelMenuState() }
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
    val backLabel = stringResource(if (currentAgent == null) R.string.conversation_back else R.string.agent_return_main)
    val latestLabel = stringResource(R.string.conversation_latest)
    var following by rememberSaveable(state.activeServerId, state.selectedThreadId) { mutableStateOf(true) }
    var showApprovals by rememberSaveable(state.selectedThreadId) { mutableStateOf(false) }
    val title =
        thread?.title?.ifBlank { stringResource(R.string.thread_untitled) }
            ?: stringResource(R.string.thread_new)
    val directory = thread?.cwd ?: state.cwd
    val project = state.projects.firstOrNull { it.serverId == state.activeServerId && it.cwd == directory }
    val projectName = project?.name ?: directory.trimEnd('/').substringAfterLast('/')
    val server = state.servers.firstOrNull { it.id == state.activeServerId }
    val canEdit = state.connection == ConnectionStatus.CONNECTED && !state.busy && state.selectedThreadId != null
    val lastIndex = (state.items.size - 1).coerceAtLeast(0) + if (state.hasOlder) 1 else 0
    val goToLatest = {
        following = true
        scope.launch { listState.scrollToLatest(lastIndex) }
        Unit
    }
    LaunchedEffect(listState, state.activeServerId, state.selectedThreadId, currentAgent == null) {
        if (currentAgent != null) return@LaunchedEffect
        snapshotFlow {
            Triple(listState.isScrollInProgress, listState.canScrollForward, listState.layoutInfo.totalItemsCount)
        }.collect { (scrolling, canScrollForward, count) ->
            if (scrolling || !canScrollForward) {
                following = !canScrollForward
            } else if (following && count > 0) {
                // Async Markdown layout can increase a row's height after the final token.
                listState.scrollToLatest(count - 1)
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val windowHeight = maxHeight
        val shortWindow = windowHeight < 480.dp
        val tightHeight = windowHeight < 300.dp
        ConversationFrame(
            modifier = Modifier.layerBackdrop(pageBackdrop),
            footerVisibility = { (1f - pager.currentPage - pager.currentPageOffsetFraction).coerceIn(0f, 1f) },
            header = { backdrop ->
                HeaderButton(ClientGlyph.BACK, backLabel, backdrop, modifier = Modifier.testTag("conversation-back"), onClick = ::back)
                val location = listOfNotNull(server?.name, projectName.takeIf(String::isNotBlank)).joinToString(" · ")
                PagedConversationTitle(
                    position = pager.currentPage + pager.currentPageOffsetFraction,
                    mainTitle = title,
                    mainSubtitle = location,
                    agents = agents,
                    modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
                )
            },
            menu = { dismiss ->
                AgentMenuItems(
                    items = currentHistory?.entries ?: state.items,
                    agents = agents,
                    selectedAgentId = currentAgent?.id,
                    projectName = currentAgent?.cwd?.trimEnd('/')?.substringAfterLast('/') ?: projectName,
                    branch = if (currentAgent == null) thread?.gitBranch else currentAgent.gitBranch,
                    onChooseAgent = ::chooseAgent,
                    onShowChange = { index ->
                        if (currentHistory == null) {
                            following = false
                            scope.launch { listState.scrollToItem(index + if (state.hasOlder) 1 else 0) }
                        } else {
                            scope.launch { currentHistory.listState.scrollToItem(currentHistory.entries.lastIndex - index) }
                        }
                    },
                    dismiss = dismiss,
                )
                if (currentHistory != null && state.connection == ConnectionStatus.CONNECTED) {
                    AgentMenuDivider()
                    GlassPopupItem(text = stringResource(R.string.agent_refresh), onClick = {
                        dismiss()
                        currentHistory.refresh++
                    })
                }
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
                        if (state.connection != ConnectionStatus.CONNECTED || currentHistory.error != null) {
                            Text(currentHistory.error ?: stringResource(R.string.client_disconnected), modifier = Modifier.padding(12.dp))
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
                        Button(
                            onClick = { showApprovals = true },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) {
                            Text(stringResource(R.string.approval_pending, state.approvals.size))
                        }
                    }
                    if (!shortWindow && state.approvals.isEmpty() && state.activeTurnId != null && state.plan == null &&
                        state.goal == null
                    ) {
                        Text(
                            statusLabel(state.executionStatus.ifBlank { "running" }),
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (state.connection == ConnectionStatus.DISCONNECTED && state.selectedThreadId != null && server != null) {
                        GlassCard(
                            style = GlassCardDefaults.style(backdrop),
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp),
                        ) {
                            Button(
                                onClick = { actions.connectServer(server.id) },
                                enabled = !state.busy,
                                cornerRadius = CardCornerRadius,
                                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                colors =
                                    ButtonDefaults.buttonColors(
                                        color = Color.Transparent,
                                        disabledColor = Color.Transparent,
                                        contentColor = MiuixTheme.colorScheme.onSurface,
                                    ),
                            ) {
                                Text(
                                    stringResource(R.string.home_reconnect, server.name),
                                    style = MiuixTheme.textStyles.footnote1,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy((-8).dp)) {
                        key(state.activeServerId, state.selectedThreadId) {
                            ComposerProgress(state.plan, state.goal, (windowHeight / 4).coerceAtMost(180.dp), backdrop)
                        }
                        Composer(
                            state = state,
                            actions = actions,
                            editorHeight = (windowHeight / 4).coerceIn(40.dp, 160.dp),
                            tightHeight = tightHeight,
                            backdrop = backdrop,
                            modelMenu = modelMenu,
                        )
                    }
                }
            },
            aboveFooter = { backdrop ->
                if (!following) {
                    GlassIconButton(
                        onClick = goToLatest,
                        modifier = Modifier.padding(bottom = 12.dp),
                        size = 40.dp,
                        backdrop = backdrop,
                        style = GlassDefaults.style(MiuixTheme.colorScheme.background.luminance() < 0.5f),
                    ) {
                        Icon(rememberSymbolPainter(MiuixIcons.Symbol.ArrowDown), latestLabel, Modifier.size(22.dp))
                    }
                }
            },
        ) { mainPadding, agentPadding ->
            val layout = LocalConversationLayout.current
            NavigationPager(pages, pager, pageKey = { it?.id ?: 0 }) { agent ->
                if (agent == null) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().testTag("conversation-timeline"),
                        contentPadding = mainPadding,
                        verticalArrangement =
                            if (state.items.isEmpty()) {
                                Arrangement.Center
                            } else {
                                Arrangement.spacedBy(
                                    20.dp,
                                    Alignment.Bottom,
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (state.hasOlder) {
                            item {
                                Button(onClick = actions::loadOlder, enabled = canEdit) {
                                    Text(stringResource(R.string.conversation_older))
                                }
                            }
                        }
                        if (state.items.isEmpty()) {
                            item {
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
                        }
                        items(
                            state.items,
                            key = { "${it.turnId}/${it.id}" },
                            contentType = { it.kind },
                        ) { item ->
                            Box(
                                Modifier
                                    .widthIn(max = layout.readingWidth)
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .testTag("conversation-entry/${item.id}"),
                            ) {
                                ConversationEntry(item)
                            }
                        }
                    }
                } else {
                    AgentTimeline(
                        agent,
                        histories.getOrPut(agent.id, ::AgentTimelineState),
                        state.connection,
                        actions,
                        active = pager.layoutInfo.visiblePagesInfo.any { it.key == agent.id },
                        padding = agentPadding,
                    )
                }
            }
        }
        if (currentAgent == null && state.canChooseModel()) {
            NavigationOverlay(pageBackdrop) { sceneBackdrop ->
                ModelMenuPopup(state, actions, modelMenu, sceneBackdrop)
            }
        } else {
            LaunchedEffect(modelMenu) { modelMenu.dismiss() }
        }
        ShellDialog(
            show = showApprovals && state.approvals.isNotEmpty(),
            onDismissRequest = { showApprovals = false },
            backdrop = pageBackdrop,
        ) {
            Box(Modifier.heightIn(max = (windowHeight * 0.6f).coerceAtLeast(100.dp))) {
                if (state.approvals.isNotEmpty()) ApprovalPanel(state, actions)
            }
        }
    }
}

@Composable
internal fun HeaderButton(
    glyph: ClientGlyph,
    label: String,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop,
        style = GlassDefaults.style(MiuixTheme.colorScheme.background.luminance() < 0.5f),
        size = 48.dp,
        modifier =
            modifier.semantics {
                contentDescription = label
                role = Role.Button
            },
    ) {
        ClientIcon(glyph, Modifier.size(24.dp))
    }
}

private suspend fun LazyListState.scrollToLatest(index: Int) {
    scrollToItem(index)
    val last = layoutInfo.visibleItemsInfo.lastOrNull { it.index == index } ?: return
    val overflow = last.offset + last.size + layoutInfo.afterContentPadding - layoutInfo.viewportEndOffset
    if (overflow > 0) scrollToItem(index, overflow)
}

@Composable
internal fun ConversationEntry(
    item: ConversationItem,
) {
    var details by rememberSaveable(item.id, item.turnId) { mutableStateOf(false) }
    val isUser = item.kind == "userMessage"
    val isMessage = isUser || item.kind == "agentMessage"
    val label =
        when (item.kind) {
            "reasoning" -> stringResource(R.string.conversation_reasoning)
            "commandExecution" -> stringResource(R.string.conversation_command)
            "fileChange" -> stringResource(R.string.conversation_file_change)
            "plan" -> stringResource(R.string.conversation_plan)
            "error" -> stringResource(R.string.conversation_error)
            "mcpToolCall", "dynamicToolCall" -> stringResource(R.string.conversation_tool_call)
            "collabAgentToolCall" -> stringResource(R.string.conversation_subagent)
            "webSearch" -> stringResource(R.string.conversation_search)
            "imageView" -> stringResource(R.string.conversation_image_view)
            "imageGeneration" -> stringResource(R.string.conversation_image_generation)
            else -> stringResource(R.string.conversation_activity)
        }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment =
            if (isUser) {
                Alignment.End
            } else {
                Alignment.Start
            },
    ) {
        if (isMessage) {
            Box(
                if (isUser) {
                    Modifier
                        .widthIn(max = 620.dp)
                        .clip(RoundedCornerShape(CardCornerRadius))
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                } else {
                    Modifier.fillMaxWidth()
                },
            ) { if (item.text.isNotEmpty()) CodexMarkdown(item.text) }
            if (item.text.isNotBlank()) {
                CopyMessage(
                    item.text,
                    stringResource(
                        if (isUser) R.string.conversation_user else R.string.conversation_agent,
                    ),
                )
            }
        } else {
            HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.6f))
            val expandLabel = stringResource(if (details) R.string.conversation_hide_details else R.string.conversation_details)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = expandLabel) { details = !details }
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (item.status.isNotBlank()) {
                    Text(statusLabel(item.status), style = MiuixTheme.textStyles.footnote2)
                }
                ClientIcon(ClientGlyph.DOWN, Modifier.size(18.dp).rotate(if (details) 180f else 0f))
            }
            if (!details && item.text.isNotBlank() && !item.text.startsWith("{")) {
                Text(
                    item.text
                        .take(500)
                        .lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        .orEmpty(),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (details) {
                if (item.text.isNotEmpty()) {
                    CodexMarkdown(
                        item.text,
                        format =
                            when (item.kind) {
                                "plan", "reasoning" -> TranscriptFormat.Markdown
                                "fileChange" -> TranscriptFormat.Diff
                                else -> TranscriptFormat.PlainText
                            },
                    )
                }
                if (item.details.isNotBlank() && item.details != item.text) {
                    CodexMarkdown(item.details, format = TranscriptFormat.PlainText)
                }
            }
        }
    }
}

@Composable
private fun CopyMessage(
    text: String,
    author: String,
) {
    if (shouldExportText(text)) {
        ExportTextButton(text, "message.md")
        return
    }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.conversation_copy, author)
    IconButton(
        onClick = {
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text))) }
        },
        modifier = Modifier.size(48.dp).semantics { contentDescription = label },
    ) {
        ClientIcon(
            ClientGlyph.COPY,
            Modifier.size(18.dp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun Composer(
    state: ClientState,
    actions: ClientActions,
    editorHeight: Dp,
    tightHeight: Boolean,
    backdrop: Backdrop,
    modelMenu: ModelMenuState,
) {
    val connected = state.connection == ConnectionStatus.CONNECTED
    val running = state.activeTurnId != null
    val canSend =
        connected && !state.busy && !state.requiresLogin &&
            state.selectedThreadId != null && !running && state.draft.isNotBlank()
    val draftLabel = stringResource(R.string.conversation_draft)
    val serverId = state.activeServerId
    val threadId = state.selectedThreadId
    val submit = { if (serverId != null && threadId != null) actions.sendDraft(serverId, threadId) }
    val sendControl: @Composable () -> Unit = {
        val enabled = if (running) connected else canSend
        val label = stringResource(if (running) R.string.conversation_interrupt else R.string.conversation_send)
        IconButton(
            onClick = { if (running) actions.interrupt() else submit() },
            enabled = enabled,
            backgroundColor =
                when {
                    !enabled -> MiuixTheme.colorScheme.disabledPrimaryButton
                    running -> MiuixTheme.colorScheme.error
                    else -> MiuixTheme.colorScheme.primary
                },
            modifier =
                Modifier.size(48.dp).semantics {
                    contentDescription = label
                    if (!enabled) disabled()
                },
        ) {
            ClientIcon(
                if (running) ClientGlyph.STOP else ClientGlyph.SEND,
                Modifier.size(22.dp),
                color =
                    when {
                        !enabled -> MiuixTheme.colorScheme.disabledOnPrimaryButton
                        running -> MiuixTheme.colorScheme.onError
                        else -> MiuixTheme.colorScheme.onPrimary
                    },
            )
        }
    }
    GlassCard(
        modifier = Modifier.fillMaxWidth().focusedImePadding().testTag("conversation-composer-card"),
        style = GlassCardDefaults.style(backdrop, containerColor = MiuixTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                key(serverId, threadId) {
                    // Publish each IME edit before a thread switch or hardware-key submission.
                    @Suppress("DEPRECATION")
                    GlassTextField(
                        value = state.draft,
                        onValueChange = { text ->
                            if (serverId != null && threadId != null) actions.updateDraft(serverId, threadId, text)
                        },
                        enabled = serverId != null && threadId != null,
                        modifier =
                            Modifier
                                .weight(1f)
                                .heightIn(max = editorHeight)
                                .semantics { contentDescription = draftLabel }
                                .onPreviewKeyEvent {
                                    if (it.key == Key.Enter && it.isCtrlPressed &&
                                        it.type == KeyEventType.KeyDown && canSend
                                    ) {
                                        submit()
                                        true
                                    } else {
                                        false
                                    }
                                },
                        label = stringResource(R.string.conversation_placeholder),
                        useLabelAsPlaceholder = true,
                        insideMargin = DpSize(4.dp, 8.dp),
                        textStyle = MiuixTheme.textStyles.body1,
                        colors =
                            GlassTextFieldDefaults.textFieldColors(backgroundColor = Color.Transparent, borderColor = Color.Transparent),
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        minLines = 1,
                        maxLines = 6,
                    )
                }
                if (tightHeight) {
                    if (state.models.isNotEmpty()) ModelPicker(state, modelMenu, compact = true)
                    sendControl()
                }
            }
            if (!tightHeight) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                ) {
                    ModelPicker(state, modelMenu, compact = false, modifier = Modifier.weight(1f, fill = false))
                    sendControl()
                }
            }
        }
    }
}
