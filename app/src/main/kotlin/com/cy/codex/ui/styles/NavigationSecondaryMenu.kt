package com.cy.codex.ui.styles

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** Lets the cursor cross the gap between the rail and preview before dismissal. */
private const val HOVER_EXIT_DELAY_MILLIS = 240L

@Stable
internal class NavigationIconAnchor(
    val key: Any,
    val hovered: State<Boolean>,
) {
    var tile by mutableStateOf(Rect.Zero)
    var icon by mutableStateOf(Rect.Zero)
    val bounds: Rect get() = if (icon.isEmpty) tile else icon
}

internal val LocalNavigationIconAnchor = staticCompositionLocalOf<NavigationIconAnchor?> { null }

@Stable
internal class NavigationSecondaryMenuState {
    val visible = NavigationVisibility()
    var anchor by mutableStateOf<NavigationIconAnchor?>(null)
        private set
    var openedByHover by mutableStateOf(false)
        private set
    var menuBounds by mutableStateOf(Rect.Zero)
    var childMenuOpen by mutableStateOf(false)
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

internal val LocalNavigationPreview = staticCompositionLocalOf<NavigationSecondaryMenuState?> { null }

@Composable
internal fun HoldNavigationPreview(active: Boolean) {
    val preview = LocalNavigationPreview.current ?: return
    if (active) {
        DisposableEffect(preview) {
            preview.childMenuOpen = true
            onDispose { preview.childMenuOpen = false }
        }
    }
}

@Composable
internal fun rememberNavigationSecondaryMenuState(previewEnabled: Boolean): NavigationSecondaryMenuState {
    val state = remember { NavigationSecondaryMenuState() }
    val triggerHovered = state.anchor?.hovered?.value == true
    val menuHovered by state.menuHoverSource.collectIsHoveredAsState()
    val pointerLeft = state.visible.targetState && state.openedByHover && !triggerHovered && !menuHovered && !state.childMenuOpen
    LaunchedEffect(pointerLeft) {
        if (pointerLeft) {
            delay(HOVER_EXIT_DELAY_MILLIS)
            state.dismiss()
        }
    }
    LaunchedEffect(previewEnabled) {
        if (!previewEnabled) state.dismiss()
    }
    BackHandler(enabled = state.visible.targetState && !state.childMenuOpen) { state.dismiss() }
    return state
}

/** Outside presses dismiss overlays without taking the press away from another rail destination. */
@Composable
internal fun Modifier.navigationOutsidePress(
    preview: NavigationSecondaryMenuState,
    labels: NavigationHoverState,
    headerBounds: () -> Rect,
): Modifier {
    var origin by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { origin = it.positionInWindow() }.pointerInput(preview, labels) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val point = origin + event.changes.first().position
                labels.longPressed?.let { if (!it.tile.contains(point)) labels.longPressed = null }
                if (event.type == PointerEventType.Press) {
                    if (preview.visible.targetState && !preview.childMenuOpen && !preview.menuBounds.contains(point) &&
                        !headerBounds().contains(point) &&
                        preview.anchor?.tile?.contains(point) != true
                    ) {
                        preview.dismiss()
                    }
                }
            }
        }
    }
}

@Composable
internal fun NavigationSecondaryMenuOptionTrigger(
    state: NavigationSecondaryMenuState,
    itemKey: Any,
    enabled: Boolean,
    onActivate: () -> Unit,
    toggleOnTap: Boolean,
    content: @Composable (onClick: () -> Unit) -> Unit,
) {
    val hoverSource = remember { MutableInteractionSource() }
    val hovered = hoverSource.collectIsHoveredAsState()
    val anchor = remember(itemKey) { NavigationIconAnchor(itemKey, hovered) }
    val showOnHover = enabled && hovered.value && !state.childMenuOpen
    LaunchedEffect(showOnHover) {
        if (showOnHover) state.show(anchor, hover = true)
    }
    val triggerModifier =
        Modifier
            .onGloballyPositioned { anchor.tile = it.boundsInWindow() }
            .hoverable(hoverSource)
    val showPreview = {
        if (toggleOnTap && !hovered.value && state.visible.targetState && state.anchor === anchor) {
            state.dismiss()
        } else {
            state.show(anchor, hover = hovered.value)
        }
    }
    CompositionLocalProvider(LocalNavigationIconAnchor provides anchor) {
        Box(triggerModifier) {
            content(if (enabled) showPreview else onActivate)
        }
    }
}

/** A held touch must not activate the control when released. */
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
                        waitForUpOrCancellation(pass)?.consume()
                    }
                }
            }
        }
    }

/** The preview occupies the docked list slot inside the workspace. */
@Composable
internal fun NavigationSecondaryMenuOverlay(
    state: NavigationSecondaryMenuState,
    railGap: Rect,
    layout: NavigationLayout,
    style: GlassCardStyle,
    panelWidth: Dp,
    progress: Float,
    windowInsets: WindowInsets,
    interactive: Boolean = true,
    menuContent: @Composable BoxScope.() -> Unit,
) {
    val anchor = state.anchor ?: return
    if (!state.visible.isPresent) return
    Box(Modifier.fillMaxSize()) {
        AnchoredNavigationSurface(
            source = railGap.anchorBeside(anchor.bounds),
            progress = progress,
            style = style,
            cornerRadius = layout.menuCornerRadius,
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
            surfaceModifier =
                Modifier
                    .onGloballyPositioned { state.menuBounds = it.boundsInWindow() }
                    .testTag("navigation_preview_surface")
                    .hoverable(state.menuHoverSource, enabled = interactive),
            content = menuContent,
        )
    }
}

@Stable
internal class NavigationHoverLabel(
    val text: String,
    val anchor: NavigationIconAnchor,
) {
    val visible = NavigationVisibility()
}

@Stable
internal class NavigationHoverState {
    val labels = mutableStateListOf<NavigationHoverLabel>()
    var longPressed by mutableStateOf<NavigationIconAnchor?>(null)
}

@Composable
internal fun NavigationItemHoverLabel(
    text: String,
    enabled: Boolean,
    content: @Composable (showName: () -> Unit) -> Unit,
) {
    val hoverState = LocalNavigationHover.current
    val anchor = LocalNavigationIconAnchor.current
    if (hoverState == null || anchor == null) {
        content {}
        return
    }
    val label = remember(text, anchor) { NavigationHoverLabel(text, anchor) }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    DisposableEffect(hoverState, label) {
        hoverState.labels.add(label)
        onDispose {
            hoverState.labels.remove(label)
            if (hoverState.longPressed === anchor) hoverState.longPressed = null
        }
    }
    val held = hoverState.longPressed === anchor
    LaunchedEffect(label, enabled, hovered, held) {
        label.visible.targetState = enabled && (hovered || held)
        if (!enabled && held) hoverState.longPressed = null
    }
    Box(Modifier.hoverable(source, enabled = enabled)) { content { hoverState.longPressed = anchor } }
}

@Composable
internal fun NavigationHoverLabels(
    state: NavigationHoverState,
    railGap: Rect,
    backdrop: Backdrop?,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var host by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { host = it.boundsInWindow() }) {
        state.labels.forEach { label ->
            key(label) {
                val bounds = label.anchor.tile
                if (!bounds.isEmpty && label.visible.isPresent) {
                    Box(
                        Modifier
                            .offset {
                                val start = if (rtl) host.right - railGap.left else railGap.right - host.left
                                IntOffset(
                                    x = start.roundToInt(),
                                    y = (bounds.top - host.top).roundToInt(),
                                )
                            }.height(with(density) { bounds.height.toDp() }),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnchoredNavigationSurface(
                            source = railGap.anchorBeside(label.anchor.bounds),
                            progress = label.visible.progress(),
                            style =
                                GlassCardDefaults
                                    .style(backdrop = backdrop, containerColor = MiuixTheme.colorScheme.surfaceContainerHigh),
                            cornerRadius = CardCornerRadius,
                        ) {
                            Text(
                                text = label.text,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceContainer,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}
