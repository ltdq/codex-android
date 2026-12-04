package com.cy.codex.ui.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.cy.codex.R
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

internal val LocalNavigationLogoBounds = staticCompositionLocalOf<(Rect) -> Unit> { {} }

/** Shared hover label state for rail tiles, provided by [Navigation]. */
internal val LocalNavigationHover = staticCompositionLocalOf<NavigationHoverState?> { null }

/**
 * Start clearance a full-window page keeps free for the floating rail and list cards.
 * The page still draws its background edge to edge; only its content moves clear of the cards.
 */
val LocalNavigationContentStart = staticCompositionLocalOf { 0.dp }

/**
 * Floating navigation shell: the page fills the window edge to edge as the background, and the
 * rail and list cards float over it inside the safe area.
 *
 * The page records the shared [LayerBackdrop]; the cards and hover surfaces sample it. When
 * [pageVisible] is false the shell paints the background itself, so the cards still have a
 * backdrop to sample on compact windows.
 */
@Composable
fun Navigation(
    modifier: Modifier = Modifier,
    layout: NavigationLayout = NavigationLayout(),
    windowInsets: WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
    background: @Composable BoxScope.() -> Unit = {
        Box(Modifier.matchParentSize().background(shellSurfaceTones().background))
    },
    header: (@Composable BoxScope.() -> Unit)? = null,
    topItems: NavigationScope.() -> Unit = {},
    bottomItems: NavigationScope.() -> Unit = {},
    listCard: (@Composable BoxScope.() -> Unit)? = null,
    listVisible: Boolean = true,
    pageVisible: Boolean = true,
    previewCard: (@Composable BoxScope.(key: Any, dismiss: () -> Unit) -> Unit)? = null,
    content: @Composable BoxScope.(LayerBackdrop) -> Unit = {},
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
    val previewState = rememberNavigationSecondaryMenuState(listCard != null && !listVisible)
    val latestList by rememberUpdatedState(listCard)
    val latestPreview by rememberUpdatedState(previewCard)
    val sharedList =
        remember {
            movableContentOf { previewKey: Any? ->
                Box(Modifier.fillMaxSize()) {
                    val renderPreview = latestPreview
                    if (previewKey != null && renderPreview != null) {
                        key(previewKey) { renderPreview(previewKey, previewState::dismiss) }
                    } else {
                        latestList?.invoke(this)
                    }
                }
            }
        }
    Box(modifier = modifier.fillMaxSize().navigationOutsidePress(previewState, hoverState)) {
        CompositionLocalProvider(LocalNavigationHover provides hoverState, LocalNavigationLogoBounds provides reportLogo) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val listWidth =
                    if (pageVisible) {
                        layout.listCardWidth(maxWidth)
                    } else {
                        (maxWidth - layout.cardMargin * 2 - layout.railWidth - layout.cardSpacing).coerceAtLeast(0.dp)
                    }
                val showListCard = listCard != null && listWidth > 0.dp
                // Hover previews a collapsed list; otherwise it labels the icon-only destinations.
                val previewEnabled = showListCard && !listVisible
                val previewOwnsList = previewEnabled && previewState.visible.isPresent
                val itemLabelsEnabled = listVisible || !showListCard
                val topGroup =
                    NavigationScope(layout, itemLabelsEnabled, previewState, previewEnabled)
                        .apply(topItems)
                val bottomGroup =
                    NavigationScope(layout, itemLabelsEnabled, previewState, previewEnabled)
                        .apply(bottomItems)
                val dockVisible = showListCard && listVisible
                val dock = remember { NavigationVisibility(dockVisible) }
                dock.targetState = dockVisible
                val expansion = dock.progress()
                val animatedListExtent = (listWidth + layout.cardSpacing) * expansion
                // Page content clears the floating cards; the page background stays full-window.
                // The clearance excludes the window's own start inset, which page chrome applies.
                val contentStart =
                    if (pageVisible) {
                        layout.cardMargin + layout.railWidth + layout.cardSpacing + animatedListExtent
                    } else {
                        0.dp
                    }
                CompositionLocalProvider(
                    LocalNavigationContentStart provides contentStart,
                ) {
                    if (pageVisible) {
                        content(shellBackdrop)
                    } else {
                        // The cards cover the window; keep an opaque recording for their glass.
                        Box(
                            Modifier.fillMaxSize().layerBackdrop(shellBackdrop),
                            content = background,
                        )
                    }
                    // The cards float above the page and stay inside the safe area. Their derived
                    // hover layer replays the page recorded above.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { hoverCoordinates = it }
                            .layerBackdrop(hoverBackdrop),
                    ) {
                        Row(
                            modifier =
                                Modifier
                                    .fillMaxHeight()
                                    .windowInsetsPadding(windowInsets)
                                    .padding(layout.cardMargin),
                        ) {
                            Box(
                                Modifier.zIndex(1f).onGloballyPositioned {
                                    val rail = it.boundsInWindow()
                                    val left = if (rtl) rail.left - gapWidth else rail.right
                                    railGap = Rect(left, rail.top, left + gapWidth, rail.bottom)
                                },
                            ) {
                                NavigationRailCard(layout, style, header, topGroup, bottomGroup)
                            }
                            if (showListCard && (listVisible || expansion > 0f)) {
                                Spacer(Modifier.width(layout.cardSpacing))
                                AnchoredNavigationSurface(
                                    source = railGap.anchorBeside(logoBounds),
                                    progress = expansion,
                                    style = style,
                                    cornerRadius = layout.cardCornerRadius,
                                    modifier = Modifier.width(listWidth).fillMaxHeight(),
                                    surfaceModifier = Modifier.testTag("navigation_docked_surface"),
                                ) {
                                    Box(
                                        Modifier.fillMaxSize().then(if (listVisible) Modifier else Modifier.clearAndSetSemantics {}),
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
                        windowInsets = windowInsets,
                        interactive = previewEnabled,
                        menuContent = {
                            NavigationListLayer(live = previewOwnsList) { sharedList(previewState.anchor?.key) }
                        },
                    )
                }
            }
        }
        // Rendered last so the pill floats above every card, outside the rail's bounds.
        NavigationHoverLabels(state = hoverState, railGap = railGap, backdrop = hoverBackdrop)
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
        modifier = Modifier.width(layout.railWidth).fillMaxHeight(),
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
                // The header toggles the docked list only on tap; it never previews the menu.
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
                // Both gesture wrappers must share the tile's touch bounds.
                NavigationSecondaryMenuOptionTrigger(
                    state = previewState,
                    itemKey = key,
                    enabled = previewEnabled && enabled,
                    onActivate = onClick,
                ) { activate ->
                    NavigationItemHoverLabel(
                        text = label,
                        enabled = itemLabelsEnabled && enabled,
                    ) { showName ->
                        NavigationItem(
                            selected = selected,
                            onClick = activate,
                            contentDescription = contentDescription,
                            modifier = if (previewEnabled && onLongClick == null) modifier.ignoreLongPress() else modifier,
                            enabled = enabled,
                            layout = layout,
                            onLongClick =
                                if (itemLabelsEnabled) {
                                    {
                                        onLongClick?.invoke()
                                        showName()
                                    }
                                } else {
                                    onLongClick
                                },
                            onLongClickLabel =
                                onLongClickLabel ?: if (itemLabelsEnabled) stringResource(R.string.nav_show_name) else null,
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
