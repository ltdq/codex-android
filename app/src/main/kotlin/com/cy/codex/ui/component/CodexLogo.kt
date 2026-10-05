package com.cy.codex.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cy.codex.ui.theme.CodexBrandMark
import com.cy.codex.ui.theme.CodexBrandTile
import com.cy.codex.ui.theme.CodexBrandTileShadow
import top.yukonga.miuix.kmp.squircle.squircleSurface

/**
 * Default brand colors stay fixed across themes to match the launcher icon.
 * An opaque shadow tone prevents overlapping swept strokes from darkening each other.
 */
@Composable
fun CodexLogo(
    modifier: Modifier = Modifier,
    tileColor: Color = CodexBrandTile,
    markColor: Color = CodexBrandMark,
    shadowColor: Color = CodexBrandTileShadow,
    cornerRadius: Dp = 14.dp,
) {
    Box(modifier.squircleSurface(color = tileColor, cornerRadius = cornerRadius)) {
        Canvas(Modifier.matchParentSize()) {
            val unit = size.minDimension / CodexMarkGeometry.TILE_DESIGN_SIZE
            val stroke = CodexMarkGeometry.STROKE_WIDTH * unit
            val sweep = CodexMarkGeometry.LAUNCHER_SHADOW_SWEEP / CodexMarkGeometry.LAUNCHER_MARK_SCALE
            val directionX = CodexMarkGeometry.SHADOW_DIRECTION_X
            val directionY = CodexMarkGeometry.SHADOW_DIRECTION_Y

            fun tileX(designX: Float) = (CodexMarkGeometry.MARK_BOX_IN_TILE + designX) * unit

            fun tileY(designY: Float) = (CodexMarkGeometry.MARK_BOX_IN_TILE + designY) * unit

            CodexMarkGeometry.strokes.forEach { s ->
                // Fill and round-stroke the swept centerline hull to retain the mark's round caps.
                val hull =
                    Path().apply {
                        moveTo(tileX(s.startX), tileY(s.startY))
                        lineTo(tileX(s.endX), tileY(s.endY))
                        lineTo(tileX(s.endX + sweep * directionX), tileY(s.endY + sweep * directionY))
                        lineTo(tileX(s.startX + sweep * directionX), tileY(s.startY + sweep * directionY))
                        close()
                    }
                drawPath(hull, shadowColor)
                drawPath(
                    hull,
                    shadowColor,
                    style = Stroke(width = stroke, join = StrokeJoin.Round, cap = StrokeCap.Round),
                )
            }

            CodexMarkGeometry.strokes.forEach { s ->
                drawLine(
                    color = markColor,
                    start = Offset(tileX(s.startX), tileY(s.startY)),
                    end = Offset(tileX(s.endX), tileY(s.endY)),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
