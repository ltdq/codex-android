package com.cy.codex.ui.component

/** Stroke endpoints use the mark's 28-unit design box. */
internal data class CodexMarkStroke(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
)

/**
 * Keep the launcher foreground and monochrome vectors consistent with [markToLauncher] when
 * changing the mark geometry.
 */
internal object CodexMarkGeometry {
    const val DESIGN_SIZE = 28f

    /** Round caps extend [STROKE_WIDTH] / 2 beyond each endpoint. */
    const val STROKE_WIDTH = 2.4f

    const val TILE_DESIGN_SIZE = 48f

    const val LAUNCHER_LAYER = 108f

    const val LAUNCHER_VIEWPORT = 72f

    const val LAUNCHER_SHADOW_SWEEP = 75f

    const val SHADOW_DIRECTION_X = 0.70710677f
    const val SHADOW_DIRECTION_Y = 0.70710677f

    val strokes =
        listOf(
            CodexMarkStroke(4f, 6f, 11f, 13f),
            CodexMarkStroke(11f, 13f, 4f, 20f),
            CodexMarkStroke(15f, 21f, 24f, 21f),
        )

    const val MARK_BOX_IN_TILE = (TILE_DESIGN_SIZE - DESIGN_SIZE) / 2f

    const val LAUNCHER_MARK_SCALE = LAUNCHER_VIEWPORT / TILE_DESIGN_SIZE

    const val LAUNCHER_INSET = (LAUNCHER_LAYER - LAUNCHER_VIEWPORT) / 2f

    /** Applies the design-box-to-launcher transform also used by the launcher vector drawables. */
    fun markToLauncher(
        x: Float,
        y: Float,
    ): Pair<Float, Float> {
        val scale = LAUNCHER_MARK_SCALE
        return LAUNCHER_INSET + (MARK_BOX_IN_TILE + x) * scale to
            LAUNCHER_INSET + (MARK_BOX_IN_TILE + y) * scale
    }
}
