package com.cy.codex.ui.styles

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults

internal val shellWindowInsets: WindowInsets
    @Composable get() = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

internal val DefaultCardMargin = GlassNavigationRailDefaults.Margin

@Immutable
internal data class WorkspaceViewport(
    val compact: Boolean = false,
    val sidebarButton: Boolean = false,
    val start: Dp = 0.dp,
    val end: Dp = 0.dp,
    val columnWidth: Dp = Dp.Infinity,
    val bottomMargin: Dp = DefaultCardMargin,
) {
    val readingWidth get() = columnWidth.coerceAtMost(800.dp)
}

internal val LocalWorkspaceViewport = compositionLocalOf { WorkspaceViewport() }

@Composable
internal fun WindowInsets.availableWidth(width: Dp): Dp {
    val safe = asPaddingValues()
    val direction = LocalLayoutDirection.current
    return width - safe.calculateLeftPadding(direction) - safe.calculateRightPadding(direction)
}
