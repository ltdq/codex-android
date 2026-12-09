package com.cy.codex.ui.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val CardCornerRadius = CardDefaults.CornerRadius

@Immutable
internal data class GlassCardStyle(
    val backdrop: Backdrop?,
    val containerColor: Color,
    val material: GlassMaterial?,
    val stroke: EdgeStroke?,
    val shadow: GlassShadow?,
)

internal object GlassCardDefaults {
    @Composable
    fun style(
        backdrop: Backdrop? = null,
        containerColor: Color = shellSurfaceTones().card,
        material: GlassMaterial? = GlassMaterials.puredThinGlass(MiuixTheme.colorScheme.background.luminance() < 0.5f),
        stroke: EdgeStroke? = GlassEdgeStrokes.forTheme(MiuixTheme.colorScheme.background.luminance() < 0.5f),
        shadow: GlassShadow? = GlassShadows.Float,
    ): GlassCardStyle =
        remember(backdrop, containerColor, material, stroke, shadow) {
            GlassCardStyle(
                backdrop = backdrop,
                containerColor = containerColor,
                material = material,
                stroke = stroke,
                shadow = shadow,
            )
        }

    /** One [GlassShape] feeds the surface, stroke and shadow passes so their corners stay aligned. */
    @Composable
    fun shape(cornerRadius: Dp): GlassShape =
        remember(cornerRadius) {
            GlassShape(cornerRadius)
        }
}

@Immutable
internal data class ShellSurfaceTones(
    val background: Color,
    val card: Color,
)

/** Monet can reverse the luminance order of surface roles, so choose lighter cards by luminance. */
@Composable
internal fun shellSurfaceTones(): ShellSurfaceTones {
    val surface = MiuixTheme.colorScheme.surface
    val container = MiuixTheme.colorScheme.surfaceContainer
    return remember(surface, container) {
        if (surface.luminance() <= container.luminance()) {
            ShellSurfaceTones(background = surface, card = container)
        } else {
            ShellSurfaceTones(background = container, card = surface)
        }
    }
}

@Composable
internal fun GlassCard(
    style: GlassCardStyle,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CardCornerRadius,
    elevated: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = GlassCardDefaults.shape(cornerRadius)
    val fallback =
        remember(shape, style.containerColor) {
            Modifier.clip(shape).background(style.containerColor)
        }
    Box(
        modifier =
            modifier.glassPanel(
                backdrop = style.backdrop,
                shape = shape,
                material = style.material,
                stroke = style.stroke,
                shadow = if (elevated) style.shadow else null,
                shading = false,
                fallback = fallback,
            ),
        content = content,
    )
}

internal fun screenEdgeBlurHeight(windowHeight: Dp) = 48.dp.coerceAtMost(windowHeight / 6)

@Composable
internal fun BoxScope.ScreenEdgeBlur(
    backdrop: Backdrop,
    height: Dp,
    sideWidth: Dp = 16.dp,
    verticalFadeLength: Dp = height,
) {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // The side bands sample the finished top and bottom fades where they meet at the corners.
    val verticalBackdrop =
        rememberLayerBackdrop(
            onDrawUnderlay = {
                coordinates?.takeIf { it.isAttached }?.let { with(backdrop) { drawBackdrop(this@rememberLayerBackdrop, it) } }
            },
        )
    val band = Modifier.fillMaxWidth().height(height)
    val fadeStart = if (height > verticalFadeLength) 1f - verticalFadeLength / height else 0f
    Box(Modifier.matchParentSize().onGloballyPositioned { coordinates = it }.layerBackdrop(verticalBackdrop)) {
        Spacer(
            band
                .align(Alignment.TopCenter)
                .testTag("edge-blur-top")
                .shellEdgeBlur(backdrop, ProgressiveBlur.Top, startFraction = fadeStart),
        )
        Spacer(
            band
                .align(Alignment.BottomCenter)
                .testTag("edge-blur-bottom")
                .shellEdgeBlur(backdrop, ProgressiveBlur.Bottom, startFraction = fadeStart),
        )
    }
    if (sideWidth > 0.dp) {
        val side = Modifier.fillMaxHeight().width(sideWidth)
        val sideRadius = sideWidth.coerceAtMost(GlassTopAppBarDefaults.ProgressiveBlurRadius)
        Spacer(
            side
                .align(AbsoluteAlignment.CenterLeft)
                .testTag("edge-blur-left")
                .shellEdgeBlur(verticalBackdrop, ProgressiveBlur.Left, sideRadius),
        )
        Spacer(
            side
                .align(AbsoluteAlignment.CenterRight)
                .testTag("edge-blur-right")
                .shellEdgeBlur(verticalBackdrop, ProgressiveBlur.Right, sideRadius),
        )
    }
}

@Composable
private fun Modifier.shellEdgeBlur(
    backdrop: Backdrop,
    gradient: ProgressiveBlur,
    radius: Dp = GlassTopAppBarDefaults.ProgressiveBlurRadius,
    startFraction: Float = 0f,
): Modifier {
    val surface = MiuixTheme.colorScheme.surface
    val scrim =
        remember(surface, gradient, startFraction) {
            val stops =
                listOf(
                    0f to surface.copy(alpha = 0.56f),
                    0.25f to surface.copy(alpha = 0.48f),
                    0.5f to surface.copy(alpha = 0.34f),
                    0.75f to surface.copy(alpha = 0.16f),
                    0.9f to surface.copy(alpha = 0.05f),
                    1f to Color.Transparent,
                )
            val reversed = gradient == ProgressiveBlur.Right || gradient == ProgressiveBlur.Bottom
            val fade = stops.map { (position, color) -> startFraction + (1f - startFraction) * position to color }
            val colors = if (reversed) fade.asReversed().map { (position, color) -> 1f - position to color } else fade
            if (gradient == ProgressiveBlur.Left || gradient == ProgressiveBlur.Right) {
                Brush.horizontalGradient(*colors.toTypedArray())
            } else {
                Brush.verticalGradient(*colors.toTypedArray())
            }
        }
    return progressiveTextureBlur(
        backdrop = backdrop,
        shape = RectangleShape,
        blurRadius = radius.value,
        gradient = gradient.copy(startFraction = startFraction, curve = 0.6f),
    ).drawWithContent {
        drawContent()
        drawRect(scrim)
    }
}
