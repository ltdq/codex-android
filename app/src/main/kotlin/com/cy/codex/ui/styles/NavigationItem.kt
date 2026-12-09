package com.cy.codex.ui.styles

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.onClick as semanticsOnClick

private val FocusBorderWidth = 2.dp

/** Click callbacks also run on re-selection; the caller owns navigation state. */
@Composable
fun NavigationItem(
    selected: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    layout: NavigationLayout = NavigationLayout(),
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
    selectedContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused = source.collectIsFocusedAsState()
    val anchor = LocalNavigationIconAnchor.current
    val colors = MiuixTheme.colorScheme
    val pressed by source.collectIsPressedAsState()
    val background by animateColorAsState(
        targetValue =
            when {
                pressed -> GlassNavigationBarDefaults.indicatorPressedColor()
                selected -> GlassNavigationBarDefaults.indicatorColor()
                else -> Color.Transparent
            },
        label = "navigationItemBackground",
    )
    val foreground by animateColorAsState(
        targetValue =
            when {
                !enabled -> colors.disabledOnSecondaryVariant
                selected && MiuixTheme.isDynamicColor -> colors.primary
                else -> colors.onSurface
            },
        label = "navigationItemForeground",
    )
    Box(
        modifier =
            modifier
                .size(layout.itemSize)
                .squircleSurface(background, layout.itemCornerRadius)
                // Defer focus reads to drawing so focus changes do not recompose the tile.
                .squircleBorder(
                    width = { if (focused.value && enabled) FocusBorderWidth else 0.dp },
                    color = { colors.primary },
                    cornerRadius = layout.itemCornerRadius,
                ).semantics {
                    this.selected = selected
                    this.contentDescription = contentDescription
                    if (enabled) {
                        semanticsOnClick {
                            onClick()
                            true
                        }
                    }
                }.combinedClickable(
                    enabled = enabled,
                    role = Role.Tab,
                    interactionSource = source,
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = onLongClickLabel,
                ),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides foreground) {
            Box(
                modifier =
                    Modifier.size(layout.iconSize).onGloballyPositioned { anchor?.icon = it.boundsInWindow() }.clearAndSetSemantics {
                    },
                contentAlignment = Alignment.Center,
            ) {
                val visual = if (selected) selectedContent ?: content else content
                visual()
            }
        }
    }
}

@Composable
internal fun NavigationMenuItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    icon: (@Composable () -> Unit)? = null,
    onContextMenu: (() -> Unit)? = null,
) {
    val indicator = if (selected) GlassNavigationBarDefaults.indicatorColor() else Color.Transparent
    val openMenu by rememberUpdatedState(onContextMenu)
    val gestures =
        if (onContextMenu != null) {
            Modifier
                .onPreviewKeyEvent { event ->
                    if (enabled && (event.key == Key.Menu || (event.key == Key.F10 && event.isShiftPressed))) {
                        if (event.type == KeyEventType.KeyUp) onContextMenu()
                        true
                    } else {
                        false
                    }
                }.pointerInput(enabled) {
                    if (enabled) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                    event.changes.forEach { it.consume() }
                                    openMenu?.invoke()
                                }
                            }
                        }
                    }
                }.combinedClickable(enabled = enabled, role = Role.Tab, onClick = onClick, onLongClick = onContextMenu)
        } else {
            Modifier
        }
    BasicComponent(
        modifier =
            modifier.squircleSurface(indicator, 12.dp).then(gestures).semantics {
                this.selected = selected
                if (!enabled) disabled()
            },
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        startAction = icon,
        role = Role.Tab,
        enabled = enabled,
        onClick = if (onContextMenu == null) onClick else null,
    ) {
        Text(
            title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
        if (summary != null) {
            Text(
                summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
