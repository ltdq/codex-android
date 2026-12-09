package com.cy.codex.ui.styles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import com.cy.codex.R
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import kotlin.math.abs

private const val RAIL_HIDE_DELAY_MILLIS = 3_000L

private fun <T> NavSettleSpec.animation(): FiniteAnimationSpec<T> =
    when (this) {
        is NavSettleSpec.Tween -> tween(durationMillis, easing = easing)
        is NavSettleSpec.Spring -> spring(dampingRatio, stiffness)
    }

@Composable
internal fun <T> NavigationPage(
    target: T,
    order: (T) -> Int,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AnimatedContent(
        targetState = target,
        modifier = modifier.clipToBounds(),
        transitionSpec = {
            val forward = order(targetState) >= order(initialState)
            val sign = if (forward != rtl) 1 else -1
            val motion = NavMotion.Default.programmatic
            (
                slideInHorizontally(motion.animation()) { width -> sign * if (forward) width else width / 4 } togetherWith
                    slideOutHorizontally(motion.animation()) { width -> -sign * if (forward) width / 4 else width }
            ).apply {
                targetContentZIndex = if (forward) 1f else -1f
            }
        },
        label = "NavigationPage",
    ) { page -> Box(Modifier.fillMaxSize().background(shellSurfaceTones().background)) { content(page) } }
}

@Composable
internal fun <T> NavigationPager(
    pages: State<List<T>>,
    pager: PagerState,
    pageKey: (T) -> Any,
    content: @Composable (T) -> Unit,
) {
    val reveal = LocalRevealNavigationRail.current
    val threshold = with(LocalDensity.current) { 48.dp.toPx() }
    val boundary =
        remember(pager, reveal, threshold) {
            object : NestedScrollConnection {
                private var overdrag = 0f

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source == NestedScrollSource.UserInput && pager.settledPage == 0 && !pager.canScrollBackward && available.x > 0f) {
                        val previous = overdrag
                        overdrag += available.x
                        if (previous < threshold && overdrag >= threshold) reveal?.invoke()
                    } else {
                        overdrag = 0f
                    }
                    return Offset.Zero
                }

                override suspend fun onPostFling(
                    consumed: Velocity,
                    available: Velocity,
                ): Velocity {
                    overdrag = 0f
                    return Velocity.Zero
                }
            }
        }
    HorizontalPager(
        state = pager,
        key = { pageKey(pages.value[it]) },
        reverseLayout = LocalLayoutDirection.current == LayoutDirection.Rtl,
        userScrollEnabled = pages.value.size > 1,
        modifier = Modifier.fillMaxSize().nestedScroll(boundary),
        flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = NavMotion.Default.commit.animation()),
        overscrollEffect = null,
    ) { index ->
        content(pages.value[index])
    }
}

internal val LocalRevealNavigationRail = staticCompositionLocalOf<(() -> Unit)?> { null }

internal val LocalNavigationLogoBounds = staticCompositionLocalOf<(Rect) -> Unit> { {} }

/** Shared hover label state for rail tiles, provided by [Navigation]. */
internal val LocalNavigationHover = staticCompositionLocalOf<NavigationHoverState?> { null }

/** Records the background across the window and measures the page beside the navigation surfaces. */
@Composable
fun Navigation(
    modifier: Modifier = Modifier,
    layout: NavigationLayout = NavigationLayout(),
    windowInsets: WindowInsets = shellWindowInsets,
    blurSystemBars: Boolean = true,
    background: @Composable BoxScope.() -> Unit = {
        Box(Modifier.matchParentSize().background(shellSurfaceTones().background))
    },
    header: (@Composable BoxScope.() -> Unit)? = null,
    topItems: NavigationScope.() -> Unit = {},
    bottomItems: NavigationScope.() -> Unit = {},
    listCard: (@Composable BoxScope.() -> Unit)? = null,
    listVisible: Boolean = true,
    singlePane: Boolean = false,
    railPinned: Boolean = false,
    previewCard: (@Composable BoxScope.(key: Any, dismiss: () -> Unit) -> Unit)? = null,
    edgeToEdgeContent: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val tones = shellSurfaceTones()
    val shellBackdrop = rememberLayerBackdrop(backgroundColor = tones.background)
    var hoverCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Derived layer: the cards are recorded once and replayed over the page they float on, so the
    // hover preview and labels sample the page beneath instead of a flat sheet. Keeping the page
    // out of this recording avoids drawing it twice per frame.
    val hoverBackdrop =
        rememberLayerBackdrop(
            onDrawUnderlay = {
                hoverCoordinates?.takeIf { it.isAttached }?.let { coordinates ->
                    with(shellBackdrop) { drawBackdrop(this@rememberLayerBackdrop, coordinates) }
                }
            },
        )
    val style = GlassCardDefaults.style(backdrop = shellBackdrop)
    val hoverStyle = GlassCardDefaults.style(backdrop = hoverBackdrop)
    val hoverState = remember { NavigationHoverState() }
    val gapWidth = with(LocalDensity.current) { layout.cardSpacing.toPx() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var railGap by remember { mutableStateOf(Rect.Zero) }
    var logoBounds by remember { mutableStateOf(Rect.Zero) }
    val reportLogo = remember { { bounds: Rect -> logoBounds = bounds } }
    val docked = listVisible && !singlePane
    val previewState = rememberNavigationSecondaryMenuState(previewCard != null && !docked)
    var railVisible by remember(singlePane) { mutableStateOf(true) }
    val railHover = remember { MutableInteractionSource() }
    val railHovered by railHover.collectIsHoveredAsState()
    var railPressed by remember { mutableStateOf(false) }
    val reveal: () -> Unit = { railVisible = true }
    LaunchedEffect(singlePane, railVisible, railPinned, previewState.visible.isPresent, railHovered, railPressed) {
        if (singlePane && railVisible && !railPinned && !previewState.visible.isPresent && !railHovered && !railPressed) {
            delay(RAIL_HIDE_DELAY_MILLIS)
            railVisible = false
            hoverState.longPressed = null
        }
    }
    val latestList by rememberUpdatedState(listCard)
    val latestPreview by rememberUpdatedState(previewCard)
    val sharedList =
        remember {
            movableContentOf { previewKey: Any? ->
                Box(Modifier.fillMaxSize()) {
                    val renderPreview = latestPreview
                    if (previewKey != null && renderPreview != null) {
                        CompositionLocalProvider(LocalNavigationPreview provides previewState) {
                            key(previewKey) { renderPreview(previewKey, previewState::dismiss) }
                        }
                    } else {
                        latestList?.invoke(this)
                    }
                }
            }
        }
    val revealLabel = stringResource(R.string.nav_expand_sessions)
    val revealGesture =
        if (singlePane && !railVisible && !railPinned) {
            Modifier.revealRailOnDrag(rtl, reveal).semantics {
                customActions =
                    listOf(
                        CustomAccessibilityAction(revealLabel) {
                            reveal()
                            true
                        },
                    )
            }
        } else {
            Modifier
        }
    NavigationOverlayHost(
        modifier = modifier.fillMaxSize(),
        sceneModifier = revealGesture.navigationOutsidePress(previewState, hoverState) { logoBounds },
    ) {
        CompositionLocalProvider(
            LocalNavigationHover provides hoverState,
            LocalNavigationLogoBounds provides reportLogo,
            LocalRevealNavigationRail provides if (singlePane) reveal else null,
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val usableWidth = windowInsets.availableWidth(maxWidth)
                val edgeHeight = screenEdgeBlurHeight(maxHeight)
                val listWidth =
                    if (!singlePane) {
                        layout.listCardWidth(usableWidth)
                    } else {
                        (usableWidth - layout.cardMargin * 2 - layout.railWidth - layout.cardSpacing).coerceAtLeast(0.dp)
                    }
                val showListCard = listCard != null && listWidth > 0.dp
                // Hover previews a collapsed list; otherwise it labels the icon-only destinations.
                val previewEnabled = previewCard != null && showListCard && !docked
                val previewOwnsList = previewEnabled && previewState.visible.isPresent
                val itemLabelsEnabled = !previewEnabled
                val topGroup =
                    NavigationScope(layout, itemLabelsEnabled, previewState, previewEnabled, singlePane)
                        .apply(topItems)
                val bottomGroup =
                    NavigationScope(layout, itemLabelsEnabled, previewState, previewEnabled, singlePane)
                        .apply(bottomItems)
                val dockVisible = showListCard && docked
                val dock = remember { NavigationVisibility(dockVisible) }
                dock.targetState = dockVisible
                val expansion = dock.progress()
                val previewExpansion = previewState.visible.progress()
                val railEnd = layout.cardMargin + layout.railWidth + layout.cardSpacing
                val dockStart = railEnd + if (showListCard) listWidth + layout.cardSpacing else 0.dp
                val pageClearance = if (singlePane) 0.dp else dockStart + layout.cardMargin
                val startPadding =
                    when {
                        singlePane -> 0.dp
                        showListCard -> lerp(pageClearance / 2, dockStart, expansion)
                        else -> dockStart
                    }
                Box(Modifier.fillMaxSize().layerBackdrop(shellBackdrop)) {
                    background()
                    val direction = LocalLayoutDirection.current
                    val safe = windowInsets.asPaddingValues()
                    val conversationLayout =
                        ConversationLayout(
                            start = safe.calculateStartPadding(direction) + if (singlePane) 0.dp else lerp(railEnd, dockStart, expansion),
                            end = safe.calculateEndPadding(direction) + if (singlePane) 0.dp else layout.cardMargin,
                            readingWidth = (usableWidth - pageClearance).coerceIn(0.dp, 800.dp),
                            bottomMargin = layout.cardMargin,
                        )
                    val pageModifier =
                        if (edgeToEdgeContent) {
                            Modifier
                        } else {
                            Modifier
                                .windowInsetsPadding(windowInsets.only(WindowInsetsSides.Horizontal))
                                .offset(x = startPadding)
                                .padding(end = pageClearance)
                        }
                    CompositionLocalProvider(LocalConversationLayout provides conversationLayout) {
                        Box(Modifier.fillMaxSize().then(pageModifier), content = content)
                    }
                }
                // The cards float above the page and stay inside the safe area. Their derived
                // hover layer replays the page recorded above.
                Box(
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { hoverCoordinates = it }
                        .layerBackdrop(hoverBackdrop),
                ) {
                    if (blurSystemBars) ScreenEdgeBlur(shellBackdrop, height = edgeHeight)
                    AnimatedVisibility(
                        visible = !singlePane || railVisible || railPinned,
                        enter = slideInHorizontally { if (rtl) it else -it },
                        exit = slideOutHorizontally { if (rtl) it else -it },
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxHeight()
                                    .windowInsetsPadding(windowInsets)
                                    .padding(layout.cardMargin),
                        ) {
                            Box(
                                Modifier
                                    .zIndex(1f)
                                    .hoverable(railHover, enabled = singlePane)
                                    .pointerInput(singlePane) {
                                        if (singlePane) {
                                            awaitEachGesture {
                                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                                railPressed = true
                                                try {
                                                    do {
                                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    } while (event.changes.any { it.pressed })
                                                } finally {
                                                    railPressed = false
                                                }
                                            }
                                        }
                                    }.onGloballyPositioned {
                                        val rail = it.boundsInWindow()
                                        val left = if (rtl) rail.left - gapWidth else rail.right
                                        railGap = Rect(left, rail.top, left + gapWidth, rail.bottom)
                                    },
                            ) {
                                NavigationRailCard(layout, style, header, topGroup, bottomGroup)
                            }
                            if (showListCard && (docked || expansion > 0f)) {
                                Spacer(Modifier.width(layout.cardSpacing))
                                AnchoredNavigationSurface(
                                    source = railGap.anchorBeside(logoBounds),
                                    progress = expansion,
                                    style = style,
                                    cornerRadius = layout.menuCornerRadius,
                                    modifier = Modifier.width(listWidth).fillMaxHeight(),
                                    surfaceModifier = Modifier.testTag("navigation_docked_surface"),
                                ) {
                                    Box(
                                        Modifier.fillMaxSize().then(if (docked) Modifier else Modifier.clearAndSetSemantics {}),
                                    ) {
                                        NavigationListLayer(live = !previewOwnsList) { sharedList(null) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (showListCard) {
                    NavigationSecondaryMenuOverlay(
                        state = previewState,
                        railGap = railGap,
                        layout = layout,
                        style = hoverStyle,
                        panelWidth = listWidth,
                        progress = previewExpansion,
                        windowInsets = windowInsets,
                        interactive = previewEnabled,
                        menuContent = {
                            NavigationListLayer(live = previewOwnsList) { sharedList(previewState.anchor?.key) }
                        },
                    )
                }
            }
        }
        if (singlePane && !railVisible && !railPinned) {
            // Android limits back-gesture exclusions to 200 dp per edge.
            Spacer(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(24.dp)
                    .height(200.dp)
                    .systemGestureExclusion(),
            )
        }
        // Rendered last so the pill floats above every card, outside the rail's bounds.
        NavigationHoverLabels(state = hoverState, railGap = railGap, backdrop = hoverBackdrop)
    }
}

private fun Modifier.revealRailOnDrag(
    rtl: Boolean,
    reveal: () -> Unit,
): Modifier =
    pointerInput(rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
            do {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed || !change.pressed) break
                val drag = change.position - down.position
                if (abs(drag.y) > viewConfiguration.touchSlop && abs(drag.y) >= abs(drag.x)) break
                val towardsPage = if (rtl) -drag.x else drag.x
                if (towardsPage > viewConfiguration.touchSlop * 2) {
                    reveal()
                    change.consume()
                    break
                }
            } while (true)
        }
    }

/** The outgoing surface replays its last frame while the live list moves to the incoming surface. */
@Composable
private fun NavigationListLayer(
    live: Boolean,
    content: @Composable () -> Unit,
) {
    val layer = rememberGraphicsLayer()
    Box(
        Modifier.fillMaxSize().drawWithContent {
            if (live) layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
        },
    ) {
        if (live) content()
    }
}

/**
 * Each group scrolls independently; a nonempty top group limits the bottom group to half the
 * height.
 */
@Composable
private fun NavigationRailCard(
    layout: NavigationLayout,
    style: GlassCardStyle,
    header: (@Composable BoxScope.() -> Unit)?,
    topGroup: NavigationScope,
    bottomGroup: NavigationScope,
) {
    GlassCard(
        style = style,
        modifier = Modifier.width(layout.railWidth).fillMaxHeight().testTag("navigation_rail_surface"),
        cornerRadius = layout.cardCornerRadius,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .selectableGroup()
                    .padding(layout.railPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (header != null) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(layout.headerHeight)
                            .ignoreLongPress(),
                    contentAlignment = Alignment.Center,
                    content = header,
                )
                Spacer(Modifier.height(layout.headerSpacing))
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val bottomMaxHeight = if (topGroup.hasEntries) maxHeight / 2 else maxHeight
                Column(Modifier.fillMaxSize()) {
                    if (topGroup.hasEntries) {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(layout.itemSpacing),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            topGroup.populate(this)
                        }
                    } else if (bottomGroup.hasEntries) {
                        Spacer(Modifier.weight(1f))
                    }
                    if (bottomGroup.hasEntries) {
                        if (topGroup.hasEntries) Spacer(Modifier.height(layout.itemSpacing))
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = bottomMaxHeight),
                            reverseLayout = true,
                            verticalArrangement = Arrangement.spacedBy(layout.itemSpacing),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            bottomGroup.populate(this)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Rebuild scopes each composition because their closures capture current navigation state.
 * Stable item keys preserve remembered visual state when destinations move.
 */
class NavigationScope internal constructor(
    private val layout: NavigationLayout,
    private val itemLabelsEnabled: Boolean,
    private val previewState: NavigationSecondaryMenuState,
    private val previewEnabled: Boolean,
    private val singlePane: Boolean,
) {
    private val entries = mutableListOf<LazyListScope.() -> Unit>()
    internal val hasEntries: Boolean get() = entries.isNotEmpty()

    internal fun populate(list: LazyListScope) {
        entries.forEach { entry -> list.entry() }
    }

    fun item(
        key: Any,
        selected: Boolean,
        onClick: () -> Unit,
        contentDescription: String,
        modifier: Modifier = Modifier,
        enabled: Boolean = true,
        label: String = contentDescription,
        onLongClick: (() -> Unit)? = null,
        onLongClickLabel: String? = null,
        interactionSource: MutableInteractionSource? = null,
        selectedContent: (@Composable () -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        entries += {
            item(key = key, contentType = "navigationItem") {
                val showLabel =
                    itemLabelsEnabled ||
                        (singlePane && previewState.visible.targetState && !previewState.openedByHover && previewState.anchor?.key == key)
                // Both gesture wrappers must share the tile's touch bounds.
                NavigationSecondaryMenuOptionTrigger(
                    state = previewState,
                    itemKey = key,
                    enabled = previewEnabled && enabled,
                    onActivate = onClick,
                    toggleOnTap = singlePane,
                ) { activate ->
                    NavigationItemHoverLabel(
                        text = label,
                        enabled = showLabel && enabled,
                    ) { showName ->
                        NavigationItem(
                            selected = if (singlePane && previewState.visible.targetState) previewState.anchor?.key == key else selected,
                            onClick = activate,
                            contentDescription = contentDescription,
                            modifier = if (previewEnabled && !showLabel && onLongClick == null) modifier.ignoreLongPress() else modifier,
                            enabled = enabled,
                            layout = layout,
                            onLongClick =
                                if (showLabel) {
                                    {
                                        onLongClick?.invoke()
                                        showName()
                                    }
                                } else {
                                    onLongClick
                                },
                            onLongClickLabel =
                                onLongClickLabel ?: if (showLabel) stringResource(R.string.nav_show_name) else null,
                            interactionSource = interactionSource,
                            selectedContent = selectedContent,
                            content = content,
                        )
                    }
                }
            }
        }
    }
}
