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
import top.yukonga.miuix.kmp.basic.NavigationRailDefaults

internal val shellWindowInsets: WindowInsets
    @Composable get() = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)

private val DefaultCardMargin = 12.dp

@Immutable
internal data class ConversationLayout(
    val start: Dp = 0.dp,
    val end: Dp = 0.dp,
    val readingWidth: Dp = 800.dp,
    val bottomMargin: Dp = DefaultCardMargin,
)

internal val LocalConversationLayout = compositionLocalOf { ConversationLayout() }

@Composable
internal fun WindowInsets.availableWidth(width: Dp): Dp {
    val safe = asPaddingValues()
    val direction = LocalLayoutDirection.current
    return width - safe.calculateLeftPadding(direction) - safe.calculateRightPadding(direction)
}

/**
 * Margins surround the foreground once; [cardSpacing] separates the rail, list and page.
 */
@Immutable
data class NavigationLayout(
    val cardMargin: Dp = DefaultCardMargin,
    val cardSpacing: Dp = 8.dp,
    val cardCornerRadius: Dp = CardCornerRadius,
    val menuCornerRadius: Dp = cardCornerRadius,
    val railPadding: Dp = 8.dp,
    val itemSize: Dp =
        NavigationRailDefaults.IconSize +
            NavigationRailDefaults.ExpandedItemContentHorizontalPadding * 2,
    val iconSize: Dp = NavigationRailDefaults.IconSize,
    val itemSpacing: Dp = NavigationRailDefaults.ItemVerticalPadding,
    val itemCornerRadius: Dp = NavigationRailDefaults.ExpandedItemCornerRadius,
    val headerHeight: Dp = 64.dp,
    val headerSpacing: Dp = 32.dp,
    val listWidth: Dp = 288.dp,
    val minContentWidth: Dp = 280.dp,
) {
    val railWidth: Dp get() = itemSize + railPadding * 2

    /** Returns zero when the list cannot fit while preserving [minContentWidth] for the page. */
    fun listCardWidth(foregroundWidth: Dp): Dp {
        val maxListWidth =
            foregroundWidth - cardMargin * 2 - railWidth - cardSpacing * 2 -
                minContentWidth
        return listWidth.coerceAtMost(maxListWidth.coerceAtLeast(0.dp))
    }

    init {
        require(itemSize.value.isFinite() && itemSize >= 48.dp) {
            "Navigation items need a touch target of at least 48 dp"
        }
        require(iconSize.value.isFinite() && iconSize > 0.dp && iconSize <= itemSize)
        require(minContentWidth.value.isFinite() && minContentWidth > 0.dp)
        listOf(
            cardMargin,
            cardSpacing,
            cardCornerRadius,
            menuCornerRadius,
            railPadding,
            itemSpacing,
            itemCornerRadius,
            headerHeight,
            headerSpacing,
            listWidth,
        ).forEach { require(it.value.isFinite() && it >= 0.dp) }
    }
}
