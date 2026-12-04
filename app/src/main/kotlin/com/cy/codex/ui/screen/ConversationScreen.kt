package com.cy.codex.ui.screen

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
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
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.CodexLogo
import com.cy.codex.ui.markdown.CodexMarkdown
import com.cy.codex.ui.markdown.ExportTextButton
import com.cy.codex.ui.markdown.TranscriptFormat
import com.cy.codex.ui.markdown.shouldExportText
import com.cy.codex.ui.styles.GlassCard
import com.cy.codex.ui.styles.GlassCardDefaults
import com.cy.codex.ui.styles.LocalNavigationContentStart
import com.cy.codex.ui.styles.shellSurfaceTones
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun Conversation(
    state: ClientState,
    actions: ClientActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop? = null,
) {
    val thread =
        state.threads.firstOrNull {
            it.id == state.selectedThreadId && it.serverId == state.activeServerId
        }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val background = shellSurfaceTones().background
    val fallbackBackdrop = rememberLayerBackdrop(backgroundColor = background)
    val pageBackdrop = backdrop ?: fallbackBackdrop
    // The header buttons sample the band's rendered scene: the recorded page underlay plus the
    // progressive blur band. Sampling the raw page would put sharp content behind them.
    var bandCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val headerBackdrop =
        rememberLayerBackdrop(
            onDrawUnderlay = {
                bandCoordinates?.takeIf { it.isAttached }?.let { coordinates ->
                    with(pageBackdrop) { drawBackdrop(this@rememberLayerBackdrop, coordinates) }
                }
            },
        )
    val contentStart = LocalNavigationContentStart.current
    val horizontalInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
    val safeStart = with(density) { horizontalInsets.getLeft(density, layoutDirection).toDp() }
    val safeEnd = with(density) { horizontalInsets.getRight(density, layoutDirection).toDp() }
    val actionsLabel = stringResource(R.string.conversation_actions)
    val backLabel = stringResource(R.string.conversation_back)
    val latestLabel = stringResource(R.string.conversation_latest)
    // Matches GlassTopAppBar's band: surface tone over the blur, mirrored at the bottom edge.
    val blurColors =
        BlurDefaults.blurColors(
            blendColors = listOf(BlendColorEntry(background.copy(alpha = 0.3f))),
        )
    var topHeight by remember { mutableIntStateOf(0) }
    var bottomHeight by remember { mutableIntStateOf(0) }
    var following by rememberSaveable(state.activeServerId, state.selectedThreadId) { mutableStateOf(true) }
    var browsingPage by rememberSaveable(state.activeServerId, state.selectedThreadId) { mutableStateOf(false) }
    var showApprovals by rememberSaveable(state.selectedThreadId) { mutableStateOf(false) }
    var showInfoMenu by rememberSaveable { mutableStateOf(false) }
    var modelMenu by rememberSaveable { mutableStateOf(false) }
    val actionsAnchor = rememberGlassPopupAnchor()
    val title =
        thread?.title?.ifBlank { stringResource(R.string.thread_untitled) }
            ?: stringResource(R.string.thread_new)
    val directory = thread?.cwd ?: state.cwd
    val project = state.projects.firstOrNull { it.serverId == state.activeServerId && it.cwd == directory }
    val projectName = project?.name ?: directory.trimEnd('/').substringAfterLast('/')
    val serverName = state.servers.firstOrNull { it.id == state.activeServerId }?.name
    val canStartThread = state.connection == ConnectionStatus.CONNECTED && !state.busy
    val lastIndex = (state.items.size - 1).coerceAtLeast(0) + if (state.hasOlder) 1 else 0
    val goToLatest = {
        browsingPage = false
        following = true
        scope.launch { listState.scrollToLatest(lastIndex) }
        Unit
    }
    LaunchedEffect(listState, state.activeServerId, state.selectedThreadId) {
        snapshotFlow {
            Triple(listState.isScrollInProgress, listState.canScrollForward, listState.layoutInfo.totalItemsCount)
        }.collect { (scrolling, canScrollForward, count) ->
            if (browsingPage) return@collect
            if (scrolling || !canScrollForward) {
                following = !canScrollForward
            } else if (following && count > 0) {
                // Async Markdown layout can increase a row's height after the final token.
                listState.scrollToLatest(count - 1)
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(background)) {
        val shortWindow = maxHeight < 480.dp
        val safeTop = with(density) { WindowInsets.safeDrawing.getTop(density).toDp() }
        val topBandHeight = safeTop + 84.dp
        val bottomBandHeight = 140.dp
        val readingTop = maxOf(topBandHeight, with(density) { topHeight.toDp() }) + 12.dp
        val readingBottom = maxOf(bottomBandHeight, with(density) { bottomHeight.toDp() }) + 12.dp
        val editorHeight =
            ((maxHeight - with(density) { topHeight.toDp() } - 140.dp) / 2)
                .coerceIn(48.dp, 180.dp)
        // Capture the opaque page with the timeline: progressive blur normalizes sample alpha,
        // so transparent gaps around text would otherwise become opaque halos. The page fills the
        // window, so the shell's cards and edge bands sample this recorded layer.
        Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop).background(background)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(top = readingTop, bottom = readingBottom).testTag("conversation-timeline"),
                contentPadding =
                    PaddingValues(
                        start = safeStart + contentStart,
                        end = safeEnd,
                    ),
                verticalArrangement = if (state.items.isEmpty()) Arrangement.Center else Arrangement.spacedBy(20.dp, Alignment.Bottom),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.hasOlder) {
                    item {
                        Button(onClick = actions::loadOlder, enabled = canStartThread) {
                            Text(stringResource(R.string.conversation_older))
                        }
                    }
                }
                if (state.items.isEmpty()) {
                    item {
                        Column(
                            Modifier.widthIn(max = 800.dp).fillMaxWidth().padding(28.dp),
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
                            if (state.selectedThreadId == null) {
                                Button(
                                    onClick = actions::newThread,
                                    enabled = canStartThread,
                                ) { Text(stringResource(R.string.thread_new)) }
                            }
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
                            .widthIn(max = 800.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .testTag("conversation-entry/${item.id}"),
                    ) {
                        ConversationEntry(
                            item,
                            followTail = item === state.items.lastOrNull() && following,
                            onBrowsePage = {
                                browsingPage = true
                                following = false
                            },
                        )
                    }
                }
            }
        }
        // The top band covers the status bar and the floating header only; a short overhang keeps
        // its lower edge soft without veiling the timeline below the header.
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(topBandHeight)
                .onGloballyPositioned { bandCoordinates = it }
                .layerBackdrop(headerBackdrop),
        ) {
            Box(
                Modifier.matchParentSize().progressiveTextureBlur(
                    backdrop = pageBackdrop,
                    shape = RectangleShape,
                    blurRadius = 80f,
                    gradient = ProgressiveBlur.Top.copy(curve = 0.5f),
                    colors = blurColors,
                ),
            )
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { topHeight = it.height }
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                ).padding(start = contentStart + 12.dp, end = 12.dp, top = 8.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GlassIconButton(
                        onClick = onBack,
                        backdrop = headerBackdrop,
                        modifier = Modifier.semantics { contentDescription = backLabel },
                    ) { ClientIcon(ClientGlyph.BACK, Modifier.size(24.dp)) }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MiuixTheme.textStyles.title4,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val location = listOfNotNull(serverName, projectName.takeIf(String::isNotBlank)).joinToString(" · ")
                        if (location.isNotEmpty()) {
                            Text(
                                location,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (shortWindow && !following) {
                            GlassIconButton(
                                onClick = goToLatest,
                                backdrop = headerBackdrop,
                                modifier =
                                    Modifier.semantics {
                                        contentDescription = latestLabel
                                    },
                            ) { ClientIcon(ClientGlyph.DOWN, Modifier.size(24.dp)) }
                            Spacer(Modifier.width(8.dp))
                        }
                        Box(
                            modifier =
                                Modifier
                                    .size(44.dp)
                                    .glassPopupAnchor(actionsAnchor, cornerRadius = 22.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassIconButton(
                                onClick = { showInfoMenu = true },
                                backdrop = headerBackdrop,
                                modifier =
                                    Modifier.fillMaxSize().semantics {
                                        contentDescription = actionsLabel
                                    },
                            ) {
                                ClientIcon(
                                    ClientGlyph.MORE,
                                    Modifier.size(24.dp).glassPopupAnchorContent(actionsAnchor),
                                )
                            }
                        }
                    }
                }
                ClientNotices(state, actions)
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomBandHeight)
                .testTag("conversation-bottom-blur"),
        ) {
            Box(
                Modifier.matchParentSize().progressiveTextureBlur(
                    backdrop = pageBackdrop,
                    shape = RectangleShape,
                    blurRadius = 80f,
                    gradient = ProgressiveBlur.Bottom.copy(curve = 0.5f),
                    colors = blurColors,
                ),
            )
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .testTag("conversation-composer-area")
                .onSizeChanged { bottomHeight = it.height }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = contentStart, top = 6.dp, bottom = 8.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!shortWindow && !following) {
                Button(onClick = goToLatest) {
                    ClientIcon(ClientGlyph.DOWN, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.conversation_latest))
                }
                Spacer(Modifier.height(8.dp))
            }
            Column(Modifier.widthIn(max = 800.dp).fillMaxWidth()) {
                if (state.approvals.isNotEmpty()) {
                    Button(
                        onClick = { showApprovals = true },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Text(stringResource(R.string.approval_pending, state.approvals.size))
                    }
                }
                if (!shortWindow && state.approvals.isEmpty() && state.activeTurnId != null) {
                    Text(
                        statusLabel(state.executionStatus.ifBlank { "running" }),
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Composer(
                    state = state,
                    actions = actions,
                    editorHeight = editorHeight,
                    backdrop = pageBackdrop,
                    onOpenModelMenu = { modelMenu = true },
                )
            }
        }
        GlassDialog(
            show = showApprovals && state.approvals.isNotEmpty(),
            onDismissRequest = { showApprovals = false },
            backdrop = pageBackdrop,
        ) {
            Box(Modifier.heightIn(max = (maxHeight * 0.6f).coerceAtLeast(100.dp))) {
                if (state.approvals.isNotEmpty()) ApprovalPanel(state, actions)
            }
        }
        // Hosted at the page root so its dismiss layer covers the whole window, not only the bar.
        ConversationActionsMenu(
            state = state,
            actions = actions,
            anchor = actionsAnchor,
            show = showInfoMenu,
            onDismiss = { showInfoMenu = false },
            backdrop = pageBackdrop,
        )
        if (modelMenu) {
            ModelPicker(state, actions, pageBackdrop, onDismiss = { modelMenu = false })
        }
    }
}

private suspend fun LazyListState.scrollToLatest(index: Int) {
    scrollToItem(index)
    val last = layoutInfo.visibleItemsInfo.lastOrNull { it.index == index } ?: return
    val overflow = last.offset + last.size - layoutInfo.viewportEndOffset
    if (overflow > 0) scrollToItem(index, overflow)
}

/** Glass dropdown anchored to the top bar action; it expands in place on click. */
@Composable
private fun BoxScope.ConversationActionsMenu(
    state: ClientState,
    actions: ClientActions,
    anchor: GlassPopupAnchor,
    show: Boolean,
    onDismiss: () -> Unit,
    backdrop: Backdrop,
) {
    val thread = state.threads.firstOrNull { it.id == state.selectedThreadId && it.serverId == state.activeServerId }
    var action by rememberSaveable(state.activeServerId, state.selectedThreadId) { mutableStateOf<ThreadAction?>(null) }
    val canEdit = state.connection == ConnectionStatus.CONNECTED && !state.busy && state.selectedThreadId != null
    val canArchive = canEdit && state.activeTurnId == null && state.approvals.none { it.threadId == state.selectedThreadId }
    val newThreadLabel = stringResource(R.string.thread_new)
    val renameLabel = stringResource(R.string.conversation_rename)
    val archiveLabel = stringResource(R.string.conversation_archive)
    GlassIconDropdownMenu(
        show = show,
        onDismissRequest = onDismiss,
        anchor = anchor,
        anchorContent = { ClientIcon(ClientGlyph.MORE, Modifier.size(24.dp)) },
        entries =
            listOf(
                DropdownEntry(
                    items =
                        listOf(
                            DropdownItem(
                                text = newThreadLabel,
                                enabled = !state.busy,
                                onClick = {
                                    onDismiss()
                                    actions.newThread()
                                },
                            ),
                            DropdownItem(
                                text = renameLabel,
                                enabled = canEdit,
                                onClick = {
                                    onDismiss()
                                    action = ThreadAction.Rename
                                },
                            ),
                            DropdownItem(
                                text = archiveLabel,
                                enabled = canArchive,
                                onClick = {
                                    onDismiss()
                                    action = ThreadAction.Archive
                                },
                            ),
                        ),
                ),
            ),
        backdrop = backdrop,
    )
    action?.let { operation ->
        val rename = operation == ThreadAction.Rename
        val name = rememberTextFieldState(thread?.title.orEmpty())
        GlassDialog(
            show = true,
            backdrop = backdrop,
            onDismissRequest = { action = null },
            title = if (rename) renameLabel else archiveLabel,
            summary =
                if (rename) {
                    null
                } else {
                    stringResource(
                        R.string.conversation_archive_prompt,
                        thread?.title?.ifBlank { null } ?: stringResource(R.string.thread_untitled),
                    )
                },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (rename) {
                    TextField(
                        state = name,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.conversation_name),
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(onClick = { action = null }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.cancel), style = MiuixTheme.textStyles.button)
                    }
                    GlassDialogButton(
                        onClick = {
                            action = null
                            if (rename) actions.renameThread(name.text.toString()) else actions.archiveThread()
                        },
                        enabled = if (rename) canEdit && name.text.isNotBlank() else canArchive,
                        modifier = Modifier.weight(1f),
                        role = if (rename) GlassDialogButtonRole.Primary else GlassDialogButtonRole.Destructive,
                    ) {
                        Text(
                            if (rename) stringResource(R.string.conversation_save_name) else archiveLabel,
                            style = MiuixTheme.textStyles.button,
                        )
                    }
                }
            }
        }
    }
}

private enum class ThreadAction { Rename, Archive }

@Composable
private fun ConversationEntry(
    item: ConversationItem,
    followTail: Boolean,
    onBrowsePage: () -> Unit,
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
                        .clip(RoundedCornerShape(22.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                } else {
                    Modifier.fillMaxWidth()
                },
            ) { if (item.text.isNotEmpty()) CodexMarkdown(item.text, followTail = followTail, onBrowsePage = onBrowsePage) }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (item.status.isNotBlank()) {
                    Text(
                        statusLabel(item.status),
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                val expandLabel =
                    stringResource(
                        if (details) {
                            R.string.conversation_hide_details
                        } else {
                            R.string.conversation_details
                        },
                    )
                IconButton(
                    onClick = { details = !details },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = expandLabel },
                ) { ClientIcon(ClientGlyph.DOWN, Modifier.size(18.dp)) }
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
                        followTail = followTail,
                        onBrowsePage = onBrowsePage,
                        format =
                            when (item.kind) {
                                "plan", "reasoning" -> TranscriptFormat.Markdown
                                "fileChange" -> TranscriptFormat.Diff
                                else -> TranscriptFormat.PlainText
                            },
                    )
                }
                if (item.details.isNotBlank() && item.details != item.text) {
                    CodexMarkdown(item.details, followTail = followTail, onBrowsePage = onBrowsePage, format = TranscriptFormat.PlainText)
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
    backdrop: Backdrop,
    onOpenModelMenu: () -> Unit,
) {
    val connected = state.connection == ConnectionStatus.CONNECTED
    val running = state.activeTurnId != null
    val canConfigure = connected && !running && !state.busy
    val canSend =
        connected && !state.busy && !state.requiresLogin &&
            state.selectedThreadId != null && !running && state.draft.isNotBlank()
    val draftLabel = stringResource(R.string.conversation_draft)
    val serverId = state.activeServerId
    val threadId = state.selectedThreadId
    val submit = { if (serverId != null && threadId != null) actions.sendDraft(serverId, threadId) }
    // The composer is the same floating card as the navigation surfaces, so its material,
    // rim and elevation cannot drift from theirs.
    GlassCard(
        style =
            GlassCardDefaults.style(
                backdrop = backdrop,
                containerColor = MiuixTheme.colorScheme.surfaceContainerHigh,
            ),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = editorHeight + 64.dp)
                .padding(horizontal = 12.dp),
        cornerRadius = 28.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            key(serverId, threadId) {
                // Publish each IME edit before a thread switch or hardware-key submission.
                @Suppress("DEPRECATION")
                TextField(
                    value = state.draft,
                    onValueChange = { text ->
                        if (serverId != null && threadId != null) actions.updateDraft(serverId, threadId, text)
                    },
                    enabled = serverId != null && threadId != null,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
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
                        TextFieldDefaults.textFieldColors(
                            backgroundColor = Color.Transparent,
                            borderColor = Color.Transparent,
                        ),
                    minLines = 1,
                    maxLines = 6,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val model = state.currentModel()
                val modelName = model?.label ?: state.selectedModel ?: stringResource(R.string.conversation_default_model)
                val effort = state.selectedEffort ?: model?.defaultEffort
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Row(
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(
                                    enabled = canConfigure && state.models.isNotEmpty(),
                                    role = Role.Button,
                                    onClickLabel = stringResource(R.string.conversation_model_settings),
                                    onClick = onOpenModelMenu,
                                ).heightIn(min = 48.dp)
                                .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            modelName,
                            modifier = Modifier.weight(1f, fill = false),
                            style = MiuixTheme.textStyles.footnote1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (effort != null) Text(effortLabel(effort), style = MiuixTheme.textStyles.footnote1)
                        if (canConfigure && state.models.isNotEmpty()) ClientIcon(ClientGlyph.DOWN, Modifier.size(16.dp))
                    }
                }
                val label =
                    stringResource(
                        if (running) {
                            R.string.conversation_interrupt
                        } else {
                            R.string.conversation_send
                        },
                    )
                val enabled = if (running) connected else canSend
                // miuix CTA convention: primary blue sends, error red interrupts, flat disabled tone.
                val sendFill =
                    if (running) {
                        if (connected) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.disabledPrimary
                    } else {
                        if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.disabledPrimaryButton
                    }
                GlassIconButton(
                    onClick = {
                        // Mirror the former disabled state: the action is a no-op when unusable.
                        if (running) {
                            if (connected) actions.interrupt()
                        } else if (enabled) {
                            submit()
                        }
                    },
                    modifier =
                        Modifier.size(48.dp).semantics {
                            contentDescription = label
                            if (!enabled) disabled()
                        },
                    inheritTopBarMaterial = false,
                    fill = sendFill,
                    stroke = null,
                    shadow = null,
                ) {
                    ClientIcon(
                        if (running) ClientGlyph.STOP else ClientGlyph.SEND,
                        Modifier.size(22.dp),
                        color =
                            if (running && connected) {
                                MiuixTheme.colorScheme.onError
                            } else if (enabled) {
                                MiuixTheme.colorScheme.onPrimary
                            } else {
                                MiuixTheme.colorScheme.disabledOnPrimaryButton
                            },
                    )
                }
            }
        }
    }
}

private fun ClientState.currentModel() =
    if (selectedModel == null) models.firstOrNull { it.isDefault } else models.firstOrNull { it.id == selectedModel }

@Composable
private fun effortLabel(effort: String): String =
    when (effort) {
        "none" -> stringResource(R.string.effort_none)
        "minimal" -> stringResource(R.string.effort_minimal)
        "low" -> stringResource(R.string.effort_low)
        "medium" -> stringResource(R.string.effort_medium)
        "high" -> stringResource(R.string.effort_high)
        "xhigh" -> stringResource(R.string.effort_xhigh)
        "max" -> stringResource(R.string.effort_max)
        "ultra" -> stringResource(R.string.effort_ultra)
        "persistent" -> stringResource(R.string.effort_persistent)
        else -> effort
    }

@Composable
private fun ModelPicker(
    state: ClientState,
    actions: ClientActions,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
) {
    val model = state.currentModel()
    var choosingModel by rememberSaveable { mutableStateOf(model?.efforts.isNullOrEmpty()) }
    val enabled = state.connection == ConnectionStatus.CONNECTED && state.activeTurnId == null && !state.busy
    GlassDialog(
        show = true,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(if (choosingModel) R.string.conversation_pick_model else R.string.conversation_pick_effort),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            key(choosingModel) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (choosingModel) {
                        state.models.forEach { option ->
                            RadioButtonPreference(
                                title = option.label,
                                summary = if (option.isDefault) stringResource(R.string.conversation_default_model) else null,
                                selected = model?.id == option.id,
                                enabled = enabled,
                                onClick = {
                                    if (model?.id != option.id) actions.selectModel(option.id)
                                    if (option.efforts.isEmpty()) onDismiss() else choosingModel = false
                                },
                            )
                        }
                    } else {
                        Button(
                            onClick = { choosingModel = true },
                            enabled = enabled,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.conversation_model, model?.label.orEmpty()))
                            ClientIcon(ClientGlyph.DOWN, Modifier.size(16.dp))
                        }
                        model?.efforts?.forEach { effort ->
                            RadioButtonPreference(
                                title = effortLabel(effort),
                                summary = if (effort == model.defaultEffort) stringResource(R.string.effort_default) else null,
                                selected = effort == (state.selectedEffort ?: model.defaultEffort),
                                enabled = enabled,
                                onClick = {
                                    actions.selectEffort(effort)
                                    onDismiss()
                                },
                            )
                        }
                    }
                }
            }
            GlassDialogButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.dismiss))
            }
        }
    }
}
