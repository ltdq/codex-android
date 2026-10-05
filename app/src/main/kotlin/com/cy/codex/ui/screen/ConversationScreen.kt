package com.cy.codex.ui.screen

import android.content.ClipData
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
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
import com.cy.codex.ui.component.rememberBoundTextFieldState
import com.cy.codex.ui.markdown.CodexMarkdown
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
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.material.GlassShape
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
    var following by remember(state.selectedThreadId) { mutableStateOf(true) }
    var showApprovals by rememberSaveable { mutableStateOf(false) }
    var showInfoMenu by rememberSaveable { mutableStateOf(false) }
    var modelMenu by rememberSaveable { mutableStateOf(false) }
    var effortMenu by rememberSaveable { mutableStateOf(false) }
    var addMenu by rememberSaveable { mutableStateOf(false) }
    val modelAnchor = rememberGlassPopupAnchor()
    val effortAnchor = rememberGlassPopupAnchor()
    val addAnchor = rememberGlassPopupAnchor()
    val actionsAnchor = rememberGlassPopupAnchor()
    LaunchedEffect(state.approvals.firstOrNull()?.id) {
        showApprovals = state.approvals.isNotEmpty()
    }
    val title =
        thread?.title?.ifBlank { stringResource(R.string.thread_untitled) }
            ?: stringResource(R.string.thread_select)
    val directory = thread?.cwd ?: state.cwd
    val lastIndex = state.items.size + if (state.hasOlder) 1 else 0
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { [scrolling, canScrollForward] ->
                if (scrolling) following = !canScrollForward
            }
    }
    LaunchedEffect(state.selectedThreadId) {
        following = true
        if (state.items.isNotEmpty()) listState.scrollToItem(lastIndex)
    }
    LaunchedEffect(state.items, bottomHeight) {
        if (following && state.items.isNotEmpty()) listState.scrollToItem(lastIndex)
    }
    BoxWithConstraints(modifier.fillMaxSize().background(background)) {
        val shortWindow = maxHeight < 480.dp
        val editorHeight =
            ((maxHeight - with(density) { topHeight.toDp() } - 140.dp) / 2)
                .coerceIn(48.dp, 180.dp)
        // Capture the opaque page with the timeline: progressive blur normalizes sample alpha,
        // so transparent gaps around text would otherwise become opaque halos. The page fills the
        // window, so the shell's cards and edge bands sample this recorded layer.
        Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop).background(background)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        start = safeStart + contentStart,
                        end = safeEnd,
                        top = with(density) { topHeight.toDp() } + 12.dp,
                        bottom = with(density) { bottomHeight.toDp() } + 12.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state.hasOlder) {
                    item {
                        Button(onClick = actions::loadOlder, enabled = !state.busy) {
                            Text(stringResource(R.string.conversation_older))
                        }
                    }
                }
                if (state.items.isEmpty()) {
                    item {
                        Column(
                            Modifier.widthIn(max = 800.dp).fillMaxWidth().padding(28.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                stringResource(R.string.thread_empty_conversation),
                                style = MiuixTheme.textStyles.title2,
                            )
                            Text(
                                stringResource(R.string.thread_empty_description),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            if (state.selectedThreadId == null) {
                                Button(
                                    onClick = actions::newThread,
                                    enabled = !state.busy,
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
                    Box(Modifier.widthIn(max = 800.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                        ConversationEntry(item)
                    }
                }
                item { Spacer(Modifier.height(4.dp)) }
            }
        }
        // The top band covers the status bar and the floating header only; a short overhang keeps
        // its lower edge soft without veiling the timeline below the header.
        val safeTop = with(density) { WindowInsets.safeDrawing.getTop(density).toDp() }
        val topBandHeight = safeTop + 84.dp
        val bottomBandHeight = 140.dp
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
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                ).padding(start = contentStart + 12.dp, end = 12.dp, top = 8.dp)
                .onSizeChanged { topHeight = it.height },
        ) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().height(64.dp)) {
                    GlassIconButton(
                        onClick = onBack,
                        backdrop = headerBackdrop,
                        modifier =
                            Modifier
                                .align(Alignment.CenterStart)
                                .semantics { contentDescription = backLabel },
                    ) { ClientIcon(ClientGlyph.BACK, Modifier.size(24.dp)) }
                    Text(
                        text = title,
                        modifier =
                            Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 56.dp),
                        style = MiuixTheme.textStyles.title3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (shortWindow && listState.canScrollForward) {
                            GlassIconButton(
                                onClick = {
                                    following = true
                                    scope.launch { listState.animateScrollToItem(lastIndex) }
                                },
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
                .height(bottomBandHeight),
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
                .onSizeChanged { bottomHeight = it.height }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(start = contentStart, top = 28.dp, bottom = 8.dp)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!shortWindow && listState.canScrollForward) {
                Button(onClick = {
                    following = true
                    scope.launch { listState.animateScrollToItem(lastIndex) }
                }) {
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
                if (!shortWindow &&
                    (state.activeTurnId != null || state.executionStatus.isNotBlank())
                ) {
                    Text(
                        if (state.approvals.isNotEmpty()) {
                            stringResource(R.string.approval_pending, state.approvals.size)
                        } else {
                            statusLabel(state.executionStatus.ifBlank { "running" })
                        },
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
                    modelAnchor = modelAnchor,
                    effortAnchor = effortAnchor,
                    addAnchor = addAnchor,
                    onOpenModelMenu = { modelMenu = true },
                    onOpenEffortMenu = { effortMenu = true },
                    onOpenAddMenu = { addMenu = true },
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
        ComposerMenus(
            state = state,
            actions = actions,
            backdrop = pageBackdrop,
            modelAnchor = modelAnchor,
            effortAnchor = effortAnchor,
            addAnchor = addAnchor,
            modelMenu = modelMenu,
            effortMenu = effortMenu,
            addMenu = addMenu,
            onModelDismiss = { modelMenu = false },
            onEffortDismiss = { effortMenu = false },
            onAddDismiss = { addMenu = false },
        )
    }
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
    val directory =
        (
            state.threads
                .firstOrNull {
                    it.id == state.selectedThreadId && it.serverId == state.activeServerId
                }?.cwd ?: state.cwd
        ).ifBlank { stringResource(R.string.conversation_remote_workspace) }
    val connectedLabel =
        stringResource(
            if (state.connection == ConnectionStatus.CONNECTED) {
                R.string.connection_connected
            } else {
                R.string.connection_disconnected
            },
        )
    val newThreadLabel = stringResource(R.string.thread_new)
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
                            DropdownItem(text = directory, enabled = false),
                        ),
                ),
                DropdownEntry(
                    items =
                        listOf(
                            DropdownItem(text = connectedLabel, enabled = false),
                            DropdownItem(text = statusLabel(state.executionStatus), enabled = false),
                        ),
                ),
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
                        ),
                ),
            ),
        backdrop = backdrop,
    )
}

@Composable
private fun ConversationEntry(item: ConversationItem) {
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
            else -> item.kind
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
            if (!details && item.text.isNotBlank()) {
                Text(
                    item.text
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
                if (item.kind == "plan") {
                    CodexMarkdown(item.text)
                } else {
                    SelectionContainer {
                        Text(
                            item.text,
                            style = MiuixTheme.textStyles.body2,
                            fontFamily =
                                if (item.kind in setOf("commandExecution", "fileChange")) {
                                    FontFamily.Monospace
                                } else {
                                    FontFamily.Default
                                },
                        )
                    }
                }
                if (item.details.isNotBlank() && item.details != item.text) {
                    SelectionContainer {
                        Text(
                            item.details,
                            fontFamily = FontFamily.Monospace,
                            style = MiuixTheme.textStyles.body2,
                        )
                    }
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
    modelAnchor: GlassPopupAnchor,
    effortAnchor: GlassPopupAnchor,
    addAnchor: GlassPopupAnchor,
    onOpenModelMenu: () -> Unit,
    onOpenEffortMenu: () -> Unit,
    onOpenAddMenu: () -> Unit,
) {
    val connected = state.connection == ConnectionStatus.CONNECTED
    val running = state.activeTurnId != null
    val canConfigure = connected && !running && !state.busy
    val canSend =
        connected && !state.busy && !state.requiresLogin &&
            state.selectedThreadId != null && !running && state.draft.isNotBlank()
    val draftLabel = stringResource(R.string.conversation_draft)
    val addLabel = stringResource(R.string.conversation_add)
    // Read the draft from the field itself on send: the hoisted state updates one frame later.
    val draftState = rememberBoundTextFieldState(state.draft, actions::updateDraft)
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
            TextField(
                state = draftState,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .semantics { contentDescription = draftLabel }
                        .onPreviewKeyEvent {
                            if (it.key == Key.Enter && it.isCtrlPressed &&
                                it.type == KeyEventType.KeyDown && canSend
                            ) {
                                actions.send(draftState.text.toString())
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
                lineLimits =
                    TextFieldLineLimits.MultiLine(
                        minHeightInLines = if (editorHeight < 80.dp) 1 else 2,
                        maxHeightInLines = 6,
                    ),
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlassIconButton(
                    onClick = onOpenAddMenu,
                    modifier =
                        Modifier.glassPopupAnchor(addAnchor, cornerRadius = 22.dp).semantics {
                            contentDescription = addLabel
                        },
                ) {
                    ClientIcon(
                        ClientGlyph.PLUS,
                        Modifier.size(24.dp).glassPopupAnchorContent(addAnchor),
                    )
                }
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                ) {
                    val model = state.models.firstOrNull { it.id == state.selectedModel }
                    val modelName =
                        model?.label ?: state.selectedModel
                            ?: stringResource(R.string.conversation_default_model)
                    val modelLabel = stringResource(R.string.conversation_model, modelName)
                    // Unavailable choices fade their glass pill instead of a flat disabled tone.
                    val choiceAlpha = if (canConfigure) 1f else 0.5f
                    GlassIconButton(
                        onClick = { if (canConfigure && state.models.isNotEmpty()) onOpenModelMenu() },
                        modifier =
                            Modifier
                                .weight(1f, fill = false)
                                .widthIn(max = 220.dp)
                                .height(48.dp)
                                .glassPopupAnchor(modelAnchor, cornerRadius = 16.dp)
                                .semantics {
                                    contentDescription = modelLabel
                                    if (!canConfigure || state.models.isEmpty()) disabled()
                                },
                        backdrop = backdrop,
                        surfaceAlpha = choiceAlpha,
                        shape = GlassShape(16.dp, 0f),
                        inheritTopBarMaterial = false,
                        fill = Color.Transparent,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                modelName,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                    val efforts = model?.efforts.orEmpty()
                    if (efforts.isNotEmpty()) {
                        val effortName =
                            state.selectedEffort
                                ?: stringResource(R.string.conversation_default_model)
                        val effortLabel = stringResource(R.string.conversation_effort, effortName)
                        GlassIconButton(
                            onClick = { if (canConfigure) onOpenEffortMenu() },
                            modifier =
                                Modifier
                                    .widthIn(min = 48.dp, max = 104.dp)
                                    .height(48.dp)
                                    .glassPopupAnchor(effortAnchor, cornerRadius = 16.dp)
                                    .semantics {
                                        contentDescription = effortLabel
                                        if (!canConfigure) disabled()
                                    },
                            backdrop = backdrop,
                            surfaceAlpha = choiceAlpha,
                            shape = GlassShape(16.dp, 0f),
                            inheritTopBarMaterial = false,
                            fill = Color.Transparent,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    effortName,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                ClientIcon(
                                    ClientGlyph.DOWN,
                                    Modifier.size(14.dp),
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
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
                            actions.send(state.draft)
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

/**
 * The composer's glass menus, hosted at the page root with the anchors: each menu's dismiss
 * layer must cover the whole window, not only the composer's column.
 */
@Composable
private fun BoxScope.ComposerMenus(
    state: ClientState,
    actions: ClientActions,
    backdrop: Backdrop,
    modelAnchor: GlassPopupAnchor,
    effortAnchor: GlassPopupAnchor,
    addAnchor: GlassPopupAnchor,
    modelMenu: Boolean,
    effortMenu: Boolean,
    addMenu: Boolean,
    onModelDismiss: () -> Unit,
    onEffortDismiss: () -> Unit,
    onAddDismiss: () -> Unit,
) {
    val connected = state.connection == ConnectionStatus.CONNECTED
    val running = state.activeTurnId != null
    val canConfigure = connected && !running && !state.busy
    val defaultModelLabel = stringResource(R.string.conversation_default_model)
    val newThreadLabel = stringResource(R.string.thread_new)
    GlassIconDropdownMenu(
        show = addMenu,
        onDismissRequest = onAddDismiss,
        anchor = addAnchor,
        anchorContent = { ClientIcon(ClientGlyph.PLUS, Modifier.size(24.dp)) },
        entries =
            listOf(
                DropdownEntry(
                    items =
                        listOf(
                            DropdownItem(
                                text = newThreadLabel,
                                enabled = !state.busy,
                                onClick = {
                                    onAddDismiss()
                                    actions.newThread()
                                },
                            ),
                        ),
                ),
            ),
        backdrop = backdrop,
    )
    val modelEntries =
        state.models.map { model ->
            DropdownEntry(
                items =
                    listOf(
                        DropdownItem(
                            text = model.label,
                            selected = model.id == state.selectedModel,
                            enabled = canConfigure,
                            onClick = {
                                actions.selectModel(model.id)
                                onModelDismiss()
                            },
                        ),
                    ),
            )
        }
    GlassIconDropdownMenu(
        show = modelMenu,
        onDismissRequest = onModelDismiss,
        anchor = modelAnchor,
        anchorContent = {
            Text(
                state.models.firstOrNull { it.id == state.selectedModel }?.label
                    ?: state.selectedModel ?: defaultModelLabel,
                style = MiuixTheme.textStyles.footnote1,
            )
        },
        entries = modelEntries,
        backdrop = backdrop,
    )
    GlassIconDropdownMenu(
        show = effortMenu,
        onDismissRequest = onEffortDismiss,
        anchor = effortAnchor,
        anchorContent = {
            Text(
                state.selectedEffort ?: defaultModelLabel,
                style = MiuixTheme.textStyles.footnote1,
            )
        },
        entries =
            listOf(
                DropdownEntry(
                    items =
                        state.models
                            .firstOrNull { it.id == state.selectedModel }
                            ?.efforts
                            .orEmpty()
                            .map { effort ->
                                DropdownItem(
                                    text = effort,
                                    selected = effort == state.selectedEffort,
                                    enabled = canConfigure,
                                    onClick = {
                                        actions.selectEffort(effort)
                                        onEffortDismiss()
                                    },
                                )
                            },
                ),
            ),
        backdrop = backdrop,
    )
}