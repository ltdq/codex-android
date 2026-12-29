package com.cy.codex.ui.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val CardCornerRadius = GlassDefaults.CornerRadius
internal val MenuInset = 10.dp
internal val MenuItemRadius = CardCornerRadius - MenuInset
internal val PanelShadow = GlassShadows.Float.copy(radius = 18f, color = Color.Black.copy(alpha = .035f))

internal val glassStyle: GlassStyle
    @Composable get() = GlassDefaults.style(MiuixTheme.colorScheme.background.luminance() < .5f)

@Immutable
internal data class ShellSurfaceTones(
    val background: Color,
    val card: Color,
)

// Monet can reverse the luminance order of the two surface roles.
@Composable
internal fun shellSurfaceTones(): ShellSurfaceTones {
    val surface = MiuixTheme.colorScheme.surface
    val container = MiuixTheme.colorScheme.surfaceContainer
    return remember(surface, container) {
        if (surface.luminance() <= container.luminance()) ShellSurfaceTones(surface, container) else ShellSurfaceTones(container, surface)
    }
}

@Composable
internal fun WorkspaceCard(
    modifier: Modifier = Modifier,
    backdrop: Backdrop?,
    cornerRadius: Dp = CardCornerRadius,
    recessed: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = remember(cornerRadius) { GlassShape(cornerRadius) }
    // GlassCard supplies grouping and content colors. Its backing panel owns sampling and clipping.
    GlassCard(
        modifier =
            modifier.glassPanel(
                backdrop = backdrop,
                shape = shape,
                style = glassStyle,
                material = GlassNavigationRailDefaults.material(),
                stroke = if (recessed) null else GlassNavigationRailDefaults.stroke(),
                shadow = if (recessed) null else PanelShadow,
                shading = false,
                fallback = Modifier.background(shellSurfaceTones().card),
            ),
        cornerRadius = cornerRadius,
        colors = GlassCardDefaults.colors(color = if (recessed) Color.Black.copy(alpha = .045f) else Color.Transparent),
        content = content,
    )
}
