package com.cy.codex.ui.styles

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun NavigationMenuItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    sharedTitle: WorkspaceElement.ThreadTitle? = null,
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
                }.combinedClickable(
                    enabled = enabled,
                    role = Role.Tab,
                    interactionSource = null,
                    indication = null,
                    onClick = onClick,
                    onLongClick = onContextMenu,
                )
        } else {
            Modifier
        }
    BasicComponent(
        modifier =
            modifier.squircleSurface(indicator, MenuItemRadius).then(gestures).semantics {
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
            modifier = Modifier.workspaceElement(sharedTitle, inMenu = true),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = if (selected) MiuixTheme.textStyles.headline2 else MiuixTheme.textStyles.body1,
        )
        if (summary != null) {
            Text(
                summary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
