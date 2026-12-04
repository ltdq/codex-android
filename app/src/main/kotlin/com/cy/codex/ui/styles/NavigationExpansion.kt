package com.cy.codex.ui.styles

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.lerp
import top.yukonga.miuix.kmp.anim.folmeSpring
import kotlin.math.roundToInt

private val NavigationSpring = folmeSpring<Float>(damping = 1f, response = 0.35f)
private val ExpandedWidth = VerticalAlignmentLine(::maxOf)
private val ExpandedHeight = HorizontalAlignmentLine(::maxOf)

/** Collapse into the gap at the trigger's height, clear of its artwork and hit target. */
internal fun Rect.anchorBeside(trigger: Rect): Rect {
    if (trigger.isEmpty || height <= 0f) return Rect.Zero
    return Rect(center = Offset(center.x, trigger.center.y), radius = (width / 2f).coerceAtLeast(0.5f))
}

internal class NavigationVisibility(
    initiallyVisible: Boolean = false,
) {
    private val state = MutableTransitionState(initiallyVisible)

    var targetState: Boolean
        get() = state.targetState
        set(value) {
            state.targetState = value
        }
    val isPresent: Boolean get() = state.targetState || !state.isIdle

    @Composable
    fun progress(): Float {
        val transition = rememberTransition(state, label = "navigationVisibility")
        val progress by transition.animateFloat({ NavigationSpring }, label = "expansion") {
            if (it) 1f else 0f
        }
        return progress.coerceIn(0f, 1f)
    }
}

@Composable
internal fun AnchoredNavigationSurface(
    source: Rect,
    progress: Float,
    style: GlassCardStyle,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    surfaceModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var anchor by remember { mutableStateOf(source) }
    if ((progress == 0f || progress == 1f || anchor.isEmpty) && source != anchor) {
        SideEffect { anchor = source }
    }
    BoxWithConstraints(modifier, propagateMinConstraints = true) {
        val expandedConstraints = constraints
        val anchorRadius =
            if (anchor.isEmpty) {
                cornerRadius
            } else {
                with(LocalDensity.current) {
                    minOf(anchor.width, anchor.height).toDp() / 3f
                }
            }
        Layout(
            modifier = Modifier.onGloballyPositioned { origin = it.positionInWindow() },
            content = {
                GlassCard(style, modifier = surfaceModifier, cornerRadius = lerp(anchorRadius, cornerRadius, progress)) {
                    Layout(content = { Box(propagateMinConstraints = true, content = content) }) { children, _ ->
                        val body = children.single().measure(expandedConstraints)
                        val expanded = Size(body.width.toFloat(), body.height.toFloat())
                        val frame = lerp(if (anchor.isEmpty) expanded else anchor.size, expanded, progress)
                        // The glass clips the full-size layout. A single scale keeps text, icons and strokes in proportion.
                        val scale = if (expanded.isEmpty()) 1f else maxOf(frame.width / expanded.width, frame.height / expanded.height)
                        layout(
                            frame.width.roundToInt(),
                            frame.height.roundToInt(),
                            mapOf(ExpandedWidth to body.width, ExpandedHeight to body.height),
                        ) {
                            body.placeWithLayer(0, 0) {
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = scale
                                scaleY = scale
                                alpha = progress
                            }
                        }
                    }
                }
            },
        ) { children, _ ->
            val card = children.single().measure(Constraints())
            // Reserve the resting slot even for a label whose width comes from its text.
            layout(card[ExpandedWidth], card[ExpandedHeight]) {
                val offset = if (anchor.isEmpty) Offset.Zero else (anchor.topLeft - origin) * (1f - progress)
                card.placeWithLayer(offset.x.roundToInt(), offset.y.roundToInt()) {
                    alpha = (progress / .25f).coerceAtMost(1f)
                }
            }
        }
    }
}
