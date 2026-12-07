package com.cy.codex.ui.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.ui.styles.LocalNavigationLogoBounds
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.icon.symbol.Sidebar
import top.yukonga.miuix.kmp.icon.symbol.Unpin
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import kotlin.time.Duration.Companion.milliseconds

private val LogoSize = 48.dp

private val LogoCornerRadius = 14.dp

private val LogoClickableSize = 56.dp

private val LogoSidebarIconSize = 28.dp

private const val LOGO_SIDEBAR_HOLD_MILLIS = 3_000L

private const val LOGO_SWAP_MILLIS = 140

private const val LOGO_SWAP_SCALE = 0.72f

internal const val NAVIGATION_LOGO_BRAND_TAG = "navigation_logo_brand"
internal const val NAVIGATION_LOGO_SIDEBAR_TAG = "navigation_logo_sidebar"

/**
 * Each tap restarts the Sidebar icon hold; leaving hover restores the brand tile immediately.
 * Both visuals are decorative, so the header retains the toggle action's accessibility label.
 */
@Composable
internal fun NavigationLogo(
    expanded: Boolean,
    pin: Boolean = false,
    onClick: () -> Unit,
) {
    val label =
        stringResource(
            when {
                pin && expanded -> R.string.nav_unpin
                pin -> R.string.nav_pin
                expanded -> R.string.nav_collapse_sessions
                else -> R.string.nav_expand_sessions
            },
        )
    val reportBounds = LocalNavigationLogoBounds.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    var holdToken by remember { mutableIntStateOf(0) }
    var holdActive by remember { mutableStateOf(false) }
    // A new token cancels the previous deadline even when the hold is already active.
    LaunchedEffect(holdToken) {
        if (holdToken == 0) return@LaunchedEffect
        holdActive = true
        delay(LOGO_SIDEBAR_HOLD_MILLIS.milliseconds)
        holdActive = false
    }
    LaunchedEffect(hovered) {
        if (!hovered) holdActive = false
    }
    val showSidebar = pin || hovered || holdActive
    Box(
        modifier =
            Modifier
                .size(LogoClickableSize)
                // Expose visual state to tests without adding a screen-reader announcement.
                .testTag(if (showSidebar) NAVIGATION_LOGO_SIDEBAR_TAG else NAVIGATION_LOGO_BRAND_TAG)
                .clickable(
                    interactionSource = interactionSource,
                    // Draw feedback inside the smaller squircle, not over the whole touch target.
                    indication = null,
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = {
                        holdToken++
                        onClick()
                    },
                ).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(LogoSize)
                    .onGloballyPositioned { reportBounds(it.boundsInWindow()) }
                    .squircleClip(LogoCornerRadius)
                    .indication(interactionSource, LocalIndication.current),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = showSidebar,
                modifier = Modifier.size(LogoSize),
                transitionSpec = {
                    val swap = tween<Float>(LOGO_SWAP_MILLIS)
                    (fadeIn(swap) + scaleIn(swap, initialScale = LOGO_SWAP_SCALE))
                        .togetherWith(fadeOut(swap) + scaleOut(swap, targetScale = LOGO_SWAP_SCALE))
                },
                contentAlignment = Alignment.Center,
                label = "navigationLogoSwap",
            ) { sidebar ->
                if (sidebar) {
                    Box(
                        modifier = Modifier.size(LogoSize),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter =
                                rememberSymbolPainter(
                                    when {
                                        pin && expanded -> MiuixIcons.Symbol.Unpin
                                        pin -> MiuixIcons.Symbol.Pin
                                        else -> MiuixIcons.Symbol.Sidebar
                                    },
                                ),
                            contentDescription = null,
                            modifier = Modifier.size(LogoSidebarIconSize),
                        )
                    }
                } else {
                    CodexLogo(
                        modifier = Modifier.size(LogoSize),
                        cornerRadius = LogoCornerRadius,
                    )
                }
            }
        }
    }
}
