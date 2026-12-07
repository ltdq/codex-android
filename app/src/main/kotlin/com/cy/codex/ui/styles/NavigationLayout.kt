package com.cy.codex.ui.styles

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.NavigationRailDefaults
import top.yukonga.miuix.kmp.material.GlassDefaults

/**
 * Margins surround the foreground once; [cardSpacing] separates the rail, list and page.
 * The page fills the window behind the cards, so its content only needs a start clearance.
 */
@Immutable
data class NavigationLayout(
    val cardMargin: Dp = 12.dp,
    val cardSpacing: Dp = 8.dp,
    val cardCornerRadius: Dp = GlassDefaults.CornerRadius,
    val menuCornerRadius: Dp = 20.dp,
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
