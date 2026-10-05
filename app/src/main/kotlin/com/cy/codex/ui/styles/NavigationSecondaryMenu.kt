package com.cy.codex.ui.styles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TooltipState
import top.yukonga.miuix.kmp.basic.rememberTooltipState
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** Lets the cursor cross the gap between the rail and preview before dismissal. */
private const val HOVER_EXIT_DELAY_MILLIS = 240L

/** Hover-label transition: quick fade with a slight pop, matched on exit. */
private const val HOVER_LABEL_MILLIS = 120

/**
 * Persistent tooltip state coordinates triggers and overlay; rendering in the workspace keeps
 * the preview aligned with the docked list under the same insets.
 */
@Stable
internal class NavigationSecondaryMenuState(
    val tooltipState: TooltipState,
    internal val railHoverSource: MutableInteractionSource,
    internal val menuHoverSource: MutableInteractionSource,
) {
    fun dismiss() = tooltipState.dismiss()
}

/**
 * Touch previews require explicit dismissal; mouse previews close after leaving both hover regions.
 */
@Composable
internal fun rememberNavigationSecondaryMenuState(previewEnabled: Boolean): NavigationSecondaryMenuState {
    val tooltipState = rememberTooltipState(isPersistent = true)
    val railHoverSource = remember { MutableInteractionSource() }
    val menuHoverSource = remember { MutableInteractionSource() }
    val state =
        remember(tooltipState, railHoverSource, menuHoverSource) {
            NavigationSecondaryMenuState(tooltipState, railHoverSource, menuHoverSource)
        }

    val railHovered by railHoverSource.collectIsHoveredAsState()
    val menuHovered by menuHoverSource.collectIsHoveredAsState()
    val previewVisible = tooltipState.isVisible

    var openedByHover by remember { mutableStateOf(false) }
    LaunchedEffect(previewVisible, railHovered) {
        // Arm only for a visible hover preview, so later touch previews do not inherit dismissal.
        if (previewVisible && railHovered) openedByHover = true
    }
    LaunchedEffect(previewVisible) {
        if (!previewVisible) openedByHover = false
    }
    LaunchedEffect(previewVisible, railHovered, menuHovered, openedByHover) {
        if (!previewVisible || !openedByHover || railHovered || menuHovered) return@LaunchedEffect
        delay(HOVER_EXIT_DELAY_MILLIS)
        tooltipState.dismiss()
    }

    LaunchedEffect(previewEnabled) {
        if (!previewEnabled) tooltipState.dismiss()
    }

    BackHandler(enabled = previewVisible) { tooltipState.dismiss() }
    return state
}

/** Keeps an open preview alive while hovering the rail; only destinations may open it. */
@Composable
internal fun NavigationSecondaryMenuCardHoverTracker(
    state: NavigationSecondaryMenuState,
    content: @Composable () -> Unit,
) {
    Box(Modifier.hoverable(state.railHoverSource)) { content() }
}

/** Uses tooltip gestures without a popup so the preview shares the workspace inset policy. */
@Composable
internal fun NavigationSecondaryMenuOptionTrigger(
    state: NavigationSecondaryMenuState,
    enabled: Boolean,
    onActivate: () -> Unit,
    content: @Composable () -> Unit,
) {
    val tooltipState = state.tooltipState
    val scope = rememberCoroutineScope()
    val longClickLabel = stringResource(R.string.nav_show_secondary_menu)
    val triggerModifier =
        Modifier
            .pointerInput(tooltipState, enabled) {
                if (!enabled) return@pointerInput
                coroutineScope {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            if (event.changes[0].type == PointerType.Mouse &&
                                event.type == PointerEventType.Enter &&
                                !tooltipState.isVisible
                            ) {
                                this@coroutineScope.launch { tooltipState.show(MutatePriority.UserInput) }
                            }
                        }
                    }
                }
            }.pointerInput(tooltipState, enabled) {
                if (!enabled) return@pointerInput
                coroutineScope {
                    awaitEachGesture {
                        val pass = PointerEventPass.Initial
                        val inputType = awaitFirstDown(pass = pass).type
                        if (inputType == PointerType.Touch || inputType == PointerType.Stylus) {
                            try {
                                withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                    waitForUpOrCancellation(pass = pass)
                                }
                            } catch (_: PointerEventTimeoutCancellationException) {
                                // Consume the release so long press does not also activate the tile.
                                this@coroutineScope.launch { tooltipState.show(MutatePriority.UserInput) }
                                val changes = awaitPointerEvent(pass = pass).changes
                                for (i in changes.indices) {
                                    changes[i].consume()
                                }
                            }
                        }
                    }
                }
            }.pointerInput(tooltipState) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press && tooltipState.isVisible) {
                            // Dismiss before the overlay can treat this as an outside tap.
                            tooltipState.dismiss()
                        }
                    }
                }
            }.then(
                if (enabled) {
                    Modifier.semantics(mergeDescendants = true) {
                        onClick {
                            tooltipState.dismiss()
                            onActivate()
                            true
                        }
                        onLongClick(label = longClickLabel) {
                            scope.launch { tooltipState.show() }
                            true
                        }
                    }
                } else {
                    Modifier
                },
            )
    Box(triggerModifier) { content() }
}

/** Consume the long-press release so the header does not toggle the docked list. */
internal fun Modifier.ignoreLongPress(): Modifier =
    pointerInput(Unit) {
        coroutineScope {
            awaitEachGesture {
                val pass = PointerEventPass.Initial
                val inputType = awaitFirstDown(pass = pass).type
                if (inputType == PointerType.Touch || inputType == PointerType.Stylus) {
                    try {
                        withTimeout(viewConfiguration.longPressTimeoutMillis) {
                            waitForUpOrCancellation(pass = pass)
                        }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        val changes = awaitPointerEvent(pass = pass).changes
                        for (i in changes.indices) {
                            changes[i].consume()
                        }
                    }
                }
            }
        }
    }

/**
 * The preview occupies the docked list slot inside the workspace.
 * Page taps dismiss and are consumed; destination taps dismiss and still activate the destination.
 */
@Composable
internal fun NavigationSecondaryMenuOverlay(
    state: NavigationSecondaryMenuState,
    layout: NavigationLayout,
    style: GlassCardStyle,
    panelWidth: Dp,
    windowInsets: WindowInsets,
    menuContent: @Composable BoxScope.() -> Unit,
) {
    val tooltipState = state.tooltipState
    Box(Modifier.fillMaxSize()) {
        if (tooltipState.isVisible) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = layout.railWidth + layout.cardSpacing + panelWidth)
                    .pointerInput(state) { detectTapGestures { state.dismiss() } },
            )
        }
        AnimatedVisibility(
            visibleState = tooltipState.transition,
            enter =
                fadeIn(tween(HOVER_LABEL_MILLIS)) +
                    scaleIn(
                        animationSpec = tween(HOVER_LABEL_MILLIS),
                        initialScale = 0.96f,
                    ),
            exit =
                fadeOut(tween(HOVER_LABEL_MILLIS)) +
                    scaleOut(
                        animationSpec = tween(HOVER_LABEL_MILLIS),
                        targetScale = 0.96f,
                    ),
            modifier =
                Modifier
                    .windowInsetsPadding(
                        windowInsets.only(
                            WindowInsetsSides.Start + WindowInsetsSides.Vertical,
                        ),
                    ).padding(layout.cardMargin)
                    .offset(x = layout.railWidth + layout.cardSpacing)
                    .width(panelWidth)
                    .fillMaxHeight(),
        ) {
            GlassCard(
                style = style,
                modifier = Modifier.fillMaxSize().hoverable(state.menuHoverSource),
                cornerRadius = layout.cardCornerRadius,
            ) {
                Box(Modifier.fillMaxSize(), content = menuContent)
            }
        }
    }
}

/** Hover gap between the tile edge and the label pill. */
private val HoverLabelSpacing = 8.dp

/** The shell's own hover label: a small glass pill beside the rail item. */
@Composable
internal fun GlassHoverLabel(
    text: String,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
) {
    GlassCard(
        style =
            GlassCardDefaults.style(
                backdrop = backdrop,
                containerColor = MiuixTheme.colorScheme.surfaceContainerHigh,
            ),
        modifier = modifier,
        cornerRadius = 14.dp,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceContainer,
            maxLines = 1,
        )
    }
}

/** One hovered label per shell; keyed by the tile's content description. */
@Stable
internal class NavigationHoverState {
    internal val hoveredKey = mutableStateOf<String?>(null)
    internal val anchorBounds = mutableStateOf(Rect.Zero)

    internal fun enter(
        key: String,
        bounds: Rect,
    ) {
        hoveredKey.value = key
        anchorBounds.value = bounds
    }

    internal fun move(
        key: String,
        bounds: Rect,
    ) {
        if (hoveredKey.value == key) anchorBounds.value = bounds
    }

    internal fun exit(key: String) {
        if (hoveredKey.value == key) hoveredKey.value = null
    }
}

/**
 * Wraps a rail tile and reports hover with window bounds; the pill itself renders in
 * [NavigationHoverLabels] at the shell root so it escapes the rail's clip and z order.
 */
@Composable
internal fun NavigationItemHoverLabel(
    text: String,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val hoverState = LocalNavigationHover.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier
            .onGloballyPositioned {
                bounds = it.boundsInWindow()
                hoverState?.move(text, bounds)
            }.hoverable(source),
    ) {
        content()
    }
    LaunchedEffect(enabled, hovered, text) {
        if (hoverState == null) return@LaunchedEffect
        if (enabled && hovered) hoverState.enter(text, bounds) else hoverState.exit(text)
    }
    DisposableEffect(text) {
        onDispose { hoverState?.exit(text) }
    }
}

/**
 * Renders the hovered rail label above every card. The host Box tracks its own window origin
 * so the tile's window bounds map into local placement coordinates.
 */
@Composable
internal fun NavigationHoverLabels(
    state: NavigationHoverState,
    backdrop: Backdrop?,
) {
    val density = LocalDensity.current
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { hostOrigin = it.positionInWindow() },
    ) {
        val text = state.hoveredKey.value ?: return@Box
        val bounds = state.anchorBounds.value
        if (bounds.isEmpty) return@Box
        Box(
            Modifier
                .offset {
                    IntOffset(
                        x =
                            (bounds.right - hostOrigin.x).roundToInt() +
                                HoverLabelSpacing.roundToPx(),
                        y = (bounds.top - hostOrigin.y).roundToInt(),
                    )
                }.height(with(density) { bounds.height.toDp() }),
            contentAlignment = Alignment.Center,
        ) {
            GlassHoverLabel(text = text, backdrop = backdrop)
        }
    }
}
