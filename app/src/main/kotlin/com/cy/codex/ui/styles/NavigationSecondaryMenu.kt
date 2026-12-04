package com.cy.codex.ui.styles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateOffset
import androidx.compose.animation.core.animateSize
import androidx.compose.animation.core.rememberTransition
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** Lets the cursor cross the gap between the rail and preview before dismissal. */
private const val HOVER_EXIT_DELAY_MILLIS = 240L

@Stable
internal class NavigationIconAnchor {
    var tile by mutableStateOf(Rect.Zero)
    var icon by mutableStateOf(Rect.Zero)
    val bounds: Rect get() = if (icon.isEmpty) tile else icon
}

internal val LocalNavigationIconAnchor = staticCompositionLocalOf<NavigationIconAnchor?> { null }

@Stable
internal class NavigationSecondaryMenuState {
    val visible = MutableTransitionState(false)
    var anchor by mutableStateOf<NavigationIconAnchor?>(null)
        private set
    var openedByHover by mutableStateOf(false)
        private set
    val railHoverSource = MutableInteractionSource()
    val menuHoverSource = MutableInteractionSource()

    fun show(
        trigger: NavigationIconAnchor,
        hover: Boolean,
    ) {
        anchor = trigger
        openedByHover = hover
        visible.targetState = true
    }

    fun dismiss() {
        visible.targetState = false
    }
}

@Composable
internal fun rememberNavigationSecondaryMenuState(previewEnabled: Boolean): NavigationSecondaryMenuState {
    val state = remember { NavigationSecondaryMenuState() }
    val railHovered by state.railHoverSource.collectIsHoveredAsState()
    val menuHovered by state.menuHoverSource.collectIsHoveredAsState()
    LaunchedEffect(state.visible.targetState, state.openedByHover, railHovered, menuHovered) {
        if (state.visible.targetState && state.openedByHover && !railHovered && !menuHovered) {
            delay(HOVER_EXIT_DELAY_MILLIS)
            state.dismiss()
        }
    }
    LaunchedEffect(previewEnabled) {
        if (!previewEnabled) state.dismiss()
    }
    BackHandler(enabled = state.visible.targetState) { state.dismiss() }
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
    val anchor = remember { NavigationIconAnchor() }
    val longClickLabel = stringResource(R.string.nav_show_secondary_menu)
    val triggerModifier =
        Modifier
            .onGloballyPositioned { anchor.tile = it.boundsInWindow() }
            .pointerInput(state, enabled) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.changes.first().type == PointerType.Mouse && event.type == PointerEventType.Enter) {
                            state.show(anchor, hover = true)
                        }
                    }
                }
            }.pointerInput(state, enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val pass = PointerEventPass.Initial
                    val inputType = awaitFirstDown(pass = pass).type
                    if (inputType == PointerType.Touch || inputType == PointerType.Stylus) {
                        try {
                            withTimeout(viewConfiguration.longPressTimeoutMillis) {
                                waitForUpOrCancellation(pass = pass)
                            }
                        } catch (_: PointerEventTimeoutCancellationException) {
                            state.show(anchor, hover = false)
                            val changes = awaitPointerEvent(pass = pass).changes
                            changes.forEach { it.consume() }
                        }
                    }
                }
            }.pointerInput(state) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) state.dismiss()
                    }
                }
            }.then(
                if (enabled) {
                    Modifier.semantics(mergeDescendants = true) {
                        onClick {
                            state.dismiss()
                            onActivate()
                            true
                        }
                        onLongClick(label = longClickLabel) {
                            state.show(anchor, hover = false)
                            true
                        }
                    }
                } else {
                    Modifier
                },
            )
    CompositionLocalProvider(LocalNavigationIconAnchor provides anchor) { Box(triggerModifier) { content() } }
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
    interactive: Boolean = true,
    menuContent: @Composable BoxScope.() -> Unit,
) {
    val anchor = state.anchor ?: return
    Box(Modifier.fillMaxSize()) {
        if (interactive && state.visible.targetState) {
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = layout.railWidth + layout.cardSpacing + panelWidth)
                    .pointerInput(state) { detectTapGestures { state.dismiss() } },
            )
        }
        AnchoredNavigationPopup(
            visible = state.visible,
            anchor = anchor,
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
                modifier =
                    Modifier
                        .fillMaxSize()
                        .testTag("navigation_preview_surface")
                        .hoverable(state.menuHoverSource, enabled = interactive),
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

@Stable
internal class NavigationHoverLabel(
    val text: String,
    val anchor: NavigationIconAnchor,
) {
    val visible = MutableTransitionState(false)
}

@Stable
internal class NavigationHoverState {
    val labels = mutableStateListOf<NavigationHoverLabel>()
}

@Composable
internal fun NavigationItemHoverLabel(
    text: String,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    val hoverState = LocalNavigationHover.current
    val anchor = LocalNavigationIconAnchor.current
    if (hoverState == null || anchor == null) {
        content()
        return
    }
    val label = remember(text, anchor) { NavigationHoverLabel(text, anchor) }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    DisposableEffect(hoverState, label) {
        hoverState.labels.add(label)
        onDispose { hoverState.labels.remove(label) }
    }
    LaunchedEffect(label, enabled, hovered) { label.visible.targetState = enabled && hovered }
    Box(Modifier.hoverable(source, enabled = enabled)) { content() }
}

@Composable
internal fun NavigationHoverLabels(
    state: NavigationHoverState,
    backdrop: Backdrop?,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var host by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { host = it.boundsInWindow() }) {
        state.labels.forEach { label ->
            key(label) {
                val bounds = label.anchor.tile
                if (!bounds.isEmpty && (label.visible.targetState || !label.visible.isIdle)) {
                    Box(
                        Modifier
                            .offset {
                                val start = if (rtl) host.right - bounds.left else bounds.right - host.left
                                IntOffset(
                                    x = start.roundToInt() + HoverLabelSpacing.roundToPx(),
                                    y = (bounds.top - host.top).roundToInt(),
                                )
                            }.height(with(density) { bounds.height.toDp() }),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnchoredNavigationPopup(label.visible, label.anchor) {
                            GlassHoverLabel(text = label.text, backdrop = backdrop)
                        }
                    }
                }
            }
        }
    }
}

/** Track the destination on an untransformed parent so it stays fixed while the child travels. */
@Composable
private fun AnchoredNavigationPopup(
    visible: MutableTransitionState<Boolean>,
    anchor: NavigationIconAnchor,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (!visible.targetState && visible.isIdle) return
    var destination by remember { mutableStateOf(Rect.Zero) }
    val transition = rememberTransition(visible, label = "navigationPopup")
    val source = anchor.bounds
    val center =
        transition.animateOffset(
            transitionSpec = { folmeSpring(damping = 0.8f, response = if (targetState) 0.25f else 0.4f) },
            label = "center",
        ) { shown -> if (shown && !destination.isEmpty) destination.center else source.center }
    val dimensions =
        transition.animateSize(
            transitionSpec = { folmeSpring(damping = 0.8f, response = if (targetState) 0.4f else 0.28f) },
            label = "size",
        ) { shown -> if (shown && !destination.isEmpty) destination.size else source.size }
    val opacity =
        transition.animateFloat(
            transitionSpec = { folmeSpring(damping = 1f, response = 0.18f) },
            label = "opacity",
        ) { shown -> if (shown) 1f else 0f }
    Box(modifier, propagateMinConstraints = true) {
        Box(
            Modifier.onGloballyPositioned {
                destination = Rect(it.positionInWindow(), Size(it.size.width.toFloat(), it.size.height.toFloat()))
            },
            propagateMinConstraints = true,
        ) {
            Box(
                Modifier.graphicsLayer {
                    val end = destination
                    if (end.isEmpty) {
                        alpha = 0f
                    } else {
                        val size = dimensions.value
                        translationX = center.value.x - end.center.x
                        translationY = center.value.y - end.center.y
                        scaleX = (size.width / end.width).coerceAtLeast(0.01f)
                        scaleY = (size.height / end.height).coerceAtLeast(0.01f)
                        alpha = opacity.value.coerceIn(0f, 1f)
                    }
                },
                propagateMinConstraints = true,
            ) { content() }
        }
    }
}
