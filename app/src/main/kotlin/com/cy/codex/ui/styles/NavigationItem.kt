package com.cy.codex.ui.styles

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.semantics.onClick as semanticsOnClick

private const val SELECTED_TILE_ALPHA = 0.14f

private val FocusBorderWidth = 2.dp

private val SelectedStrokeWidth = 1.dp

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
    // Monet container roles can blend into the rail; use a foreground overlay for selection.
    val background by animateColorAsState(
        targetValue = colors.onSurface.copy(alpha = if (selected) SELECTED_TILE_ALPHA else 0f),
        label = "navigationItemBackground",
    )
    val foreground by animateColorAsState(
        targetValue =
            when {
                !enabled -> colors.disabledOnSecondaryVariant
                selected -> colors.onSurfaceContainer
                else -> colors.onSurfaceVariantSummary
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
                )
                // A hairline rim marks the selected tile on the glass rail.
                .squircleBorder(
                    width = { if (selected) SelectedStrokeWidth else 0.dp },
                    color = { colors.onSurface.copy(alpha = 0.28f) },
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
