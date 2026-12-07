package com.cy.codex.ui.styles

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    cornerRadius: Dp = GlassDefaults.CornerRadius,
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

@Composable
internal fun BoxScope.ScreenEdgeBlur(
    backdrop: Backdrop,
    height: Dp = 40.dp,
) {
    val band = Modifier.fillMaxWidth().height(height)
    Spacer(band.align(Alignment.TopCenter).testTag("edge-blur-top").shellEdgeBlur(backdrop, ProgressiveBlur.Top))
    Spacer(band.align(Alignment.BottomCenter).testTag("edge-blur-bottom").shellEdgeBlur(backdrop, ProgressiveBlur.Bottom))
}

@Composable
private fun Modifier.shellEdgeBlur(
    backdrop: Backdrop,
    gradient: ProgressiveBlur,
): Modifier {
    val surface = MiuixTheme.colorScheme.surface
    val scrim =
        remember(surface, gradient) {
            val colors = listOf(0.56f, 0.48f, 0.34f, 0.16f, 0f).map { surface.copy(alpha = it) }
            Brush.verticalGradient(if (gradient == ProgressiveBlur.Top) colors else colors.asReversed())
        }
    return progressiveTextureBlur(
        backdrop = backdrop,
        shape = RectangleShape,
        blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
        gradient = gradient.copy(curve = 0.6f),
    ).background(scrim)
}
