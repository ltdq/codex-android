package com.cy.codex.ui.styles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.cy.codex.R
import com.cy.codex.ui.component.NavigationLogo
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import kotlin.math.abs

private fun <T> NavSettleSpec.animation(): FiniteAnimationSpec<T> =
    when (this) {
        is NavSettleSpec.Tween -> tween(durationMillis, easing = easing)
        is NavSettleSpec.Spring -> spring(dampingRatio, stiffness)
    }

@Composable
internal fun <T> NavigationPager(
    pages: State<List<T>>,
    pager: PagerState,
    pageKey: (T) -> Any,
    content: @Composable (index: Int, page: T) -> Unit,
) {
    val reveal = LocalOpenSidebar.current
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
        content(index, pages.value[index])
    }
}

internal val LocalOpenSidebar = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
internal fun Navigation(
    scene: LayerBackdrop,
    compact: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    sidebar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    blurSystemBars: Boolean = true,
    showToggle: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = shellSurfaceTones()
    val page = rememberLayerBackdrop(backgroundColor = colors.background)
    val progress = animateFloatAsState(if (expanded) 1f else 0f, GlassMotion.springOf(1f, .285f), label = "sidebar")
    val showSidebarButton = compact || !expanded
    val open = remember(onExpandedChange) { { onExpandedChange(true) } }
    val revealGesture =
        if (showToggle && !expanded) {
            val label = stringResource(R.string.nav_expand_sessions)
            Modifier.revealSidebarOnDrag(LocalLayoutDirection.current == LayoutDirection.Rtl, open).semantics {
                customActions =
                    listOf(
                        CustomAccessibilityAction(label) {
                            open()
                            true
                        },
                    )
            }
        } else {
            Modifier
        }
    NavigationOverlayHost(
        modifier = modifier.fillMaxSize(),
        scene = scene,
        compact = compact,
        menuVisible = expanded && compact,
        sceneModifier = revealGesture,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val insets = shellWindowInsets
            val safe = insets.asPaddingValues()
            val direction = LocalLayoutDirection.current
            val width = insets.availableWidth(maxWidth)
            val margin = DefaultCardMargin
            val panel = (width - margin * 2).coerceIn(0.dp, if (compact) 360.dp else 312.dp)
            val clearance = if (compact) 0.dp else margin + panel + margin
            val viewport =
                WorkspaceViewport(
                    compact = compact,
                    sidebarButton = showSidebarButton && showToggle,
                    start = safe.calculateStartPadding(direction) + if (compact) 0.dp else clearance * progress.value,
                    end = safe.calculateEndPadding(direction) + if (compact) 0.dp else margin,
                    columnWidth = (width - clearance - if (compact) 0.dp else margin).coerceAtLeast(0.dp),
                )
            // Only the resting content is inset. Pager distances and the sampled page stay window-wide.
            Box(Modifier.fillMaxSize().background(colors.background).layerBackdrop(page)) {
                CompositionLocalProvider(
                    LocalWorkspaceViewport provides viewport,
                    LocalOpenSidebar provides if (!expanded && showToggle) open else null,
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .then(if (compact && expanded) Modifier.clearAndSetSemantics {} else Modifier)
                            .then(
                                if (compact) {
                                    Modifier.graphicsLayer {
                                        val radius = 6.dp.toPx() * progress.value
                                        renderEffect = if (radius > .5f) BlurEffect(radius, radius, TileMode.Clamp) else null
                                        alpha = 1f - .48f * progress.value
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                        content = content,
                    )
                }
            }
            if (blurSystemBars) ScreenEdgeBlur(page, height = screenEdgeBlurHeight(maxHeight))
            if (compact && expanded) {
                BackHandler { onExpandedChange(false) }
                Spacer(
                    Modifier.matchParentSize().clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = stringResource(R.string.nav_collapse_sessions),
                        onClick = { onExpandedChange(false) },
                    ),
                )
            }
            if (expanded || showToggle) {
                SidebarPanel(
                    width = panel,
                    backdrop = page,
                    expanded = expanded,
                    progress = progress,
                    compact = compact,
                    toggle = { onExpandedChange(!expanded) },
                    content = sidebar,
                )
            }
        }
    }
}

@Composable
private fun SidebarPanel(
    width: Dp,
    backdrop: Backdrop,
    expanded: Boolean,
    progress: State<Float>,
    compact: Boolean,
    toggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val diameter = GlassNavigationRailDefaults.CollapsedHeight
    val present by remember(progress) { derivedStateOf { progress.value > 0f } }
    BoxWithConstraints(
        Modifier
            .windowInsetsPadding(shellWindowInsets)
            .then(if (compact && expanded) Modifier.imePadding() else Modifier)
            .padding(start = DefaultCardMargin, bottom = DefaultCardMargin),
    ) {
        val fullHeight = (maxHeight - DefaultCardMargin).coerceAtLeast(diameter)
        val radius = lerp(diameter / 2, CardCornerRadius, progress.value)
        WorkspaceCard(
            backdrop = backdrop,
            cornerRadius = radius,
            modifier =
                Modifier
                    .offset { IntOffset(0, lerp(8.dp, DefaultCardMargin, progress.value).roundToPx()) }
                    .layout { measurable, _ ->
                        val fraction = progress.value
                        val panel =
                            measurable.measure(
                                Constraints.fixed(
                                    lerp(diameter, width, fraction).roundToPx(),
                                    lerp(diameter, fullHeight, fraction).roundToPx(),
                                ),
                            )
                        layout(panel.width, panel.height) { panel.placeRelative(0, 0) }
                    }.testTag(if (compact) "navigation_compact_surface" else "navigation_docked_surface"),
        ) {
            Box(Modifier.fillMaxSize()) {
                if (present || expanded) {
                    // Keep rows at their final width so labels never reflow as the panel contracts.
                    Box(
                        Modifier
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .size(width, fullHeight)
                            .graphicsLayer { alpha = ((progress.value - .33f) / .67f).coerceIn(0f, 1f) }
                            .then(if (!expanded) Modifier.clearAndSetSemantics {} else Modifier),
                    ) {
                        content()
                    }
                }
                NavigationLogo(
                    expanded,
                    toggle,
                    modifier =
                        Modifier
                            .offset {
                                IntOffset((MenuInset * progress.value).roundToPx(), (8.dp * progress.value).roundToPx())
                            }.size(diameter),
                )
            }
        }
    }
}

private fun Modifier.revealSidebarOnDrag(
    rtl: Boolean,
    reveal: () -> Unit,
): Modifier =
    pointerInput(rtl, reveal) {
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
