package com.cy.codex.ui.styles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults

internal fun screenEdgeBlurHeight(windowHeight: Dp) = 48.dp.coerceAtMost(windowHeight / 6)

@Composable
internal fun BoxScope.ScreenEdgeBlur(
    backdrop: Backdrop,
    height: Dp,
    bottomHeight: Dp = height,
    sideWidth: Dp = 16.dp,
) {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The side strips sample the vertical fades, so the four corners never expose the raw timeline.
    val verticalBackdrop =
        rememberLayerBackdrop(
            onDrawUnderlay = {
                coordinates?.takeIf { it.isAttached }?.let { with(backdrop) { drawBackdrop(this@rememberLayerBackdrop, it) } }
            },
        )
    Box(Modifier.matchParentSize().onGloballyPositioned { coordinates = it }.layerBackdrop(verticalBackdrop)) {
        Spacer(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(height)
                .testTag("edge-blur-top")
                .edgeBand(backdrop, ProgressiveBlur.Top, height),
        )
        Spacer(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomHeight)
                .testTag("edge-blur-bottom")
                .edgeBand(backdrop, ProgressiveBlur.Bottom, bottomHeight),
        )
    }
    if (sideWidth > 0.dp) {
        val side = Modifier.fillMaxHeight().width(sideWidth)
        Spacer(
            side.align(AbsoluteAlignment.CenterLeft).testTag("edge-blur-left").edgeBand(verticalBackdrop, ProgressiveBlur.Left, sideWidth),
        )
        Spacer(
            side
                .align(AbsoluteAlignment.CenterRight)
                .testTag("edge-blur-right")
                .edgeBand(verticalBackdrop, ProgressiveBlur.Right, sideWidth),
        )
    }
}

@Composable
private fun Modifier.edgeBand(
    backdrop: Backdrop,
    edge: ProgressiveBlur,
    extent: Dp,
): Modifier {
    val surface = shellSurfaceTones().background
    val horizontal = edge == ProgressiveBlur.Left || edge == ProgressiveBlur.Right
    val radius = if (horizontal) 8.dp else GlassTopAppBarDefaults.ProgressiveBlurRadius
    // Only the covered region grows with a multiline composer. Keep the ramp one header tall.
    val ramp = 72.dp
    val start = if (extent > ramp) 1f - ramp / extent else 0f
    val gradient = remember(edge, start) { edge.copy(startFraction = start) }
    return progressiveTextureBlur(
        backdrop = backdrop,
        shape = RectangleShape,
        blurRadius = radius.value,
        gradient = gradient,
    ).drawWithCache {
        val direction = if (horizontal) Offset(size.width, 0f) else Offset(0f, size.height)
        val reverse = edge == ProgressiveBlur.Bottom || edge == ProgressiveBlur.Right
        val origin = if (reverse) direction else Offset.Zero
        val delta = if (reverse) -direction else direction
        val tint = surface.copy(alpha = if (horizontal) .18f else .52f)
        val brush =
            Brush.linearGradient(
                colors =
                    listOf(
                        tint,
                        tint.copy(alpha = tint.alpha * .84f),
                        tint.copy(alpha = tint.alpha * .46f),
                        tint.copy(alpha = tint.alpha * .12f),
                        tint.copy(alpha = 0f),
                    ),
                start = origin + delta * start,
                end = origin + delta,
            )
        onDrawWithContent {
            drawContent()
            drawRect(brush)
        }
    }
}

@Composable
internal fun rememberSidebarBackdrop(): LayerBackdrop {
    // Transparent text produces dark halos in the blur. Only the sampled layer needs a solid base.
    val surface = GlassCardDefaults.color().compositeOver(shellSurfaceTones().background)
    return rememberLayerBackdrop(onDrawUnderlay = { drawRect(surface) })
}

@Composable
internal fun BoxScope.SidebarScrollFades(
    backdrop: Backdrop,
    list: LazyListState,
) {
    val band = Modifier.fillMaxWidth().height(24.dp)
    if (list.canScrollBackward) {
        Spacer(
            band
                .align(Alignment.TopCenter)
                .testTag("sidebar-fade-top")
                .progressiveTextureBlur(backdrop, RectangleShape, blurRadius = 8f, gradient = ProgressiveBlur.Top),
        )
    }
    if (list.canScrollForward) {
        Spacer(
            band
                .align(Alignment.BottomCenter)
                .testTag("sidebar-fade-bottom")
                .progressiveTextureBlur(backdrop, RectangleShape, blurRadius = 8f, gradient = ProgressiveBlur.Bottom),
        )
    }
}
