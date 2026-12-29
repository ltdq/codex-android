package com.cy.codex.ui.styles

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.screen.ConversationFrame
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class ScreenEdgeBlurTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()

    @Test
    fun sidebarBlursTransparentRowsWithoutBlackHalosOrCoveringTheGlass() {
        host.setContent {
            CodexTheme(darkTheme = false, dynamicColor = false) {
                val backdrop = rememberSidebarBackdrop()
                val list = rememberLazyListState()
                Box(Modifier.size(200.dp).background(Color.Cyan).testTag("sidebar-sample")) {
                    LazyColumn(state = list, modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                        items(4) {
                            Canvas(Modifier.fillMaxWidth().height(100.dp)) {
                                val stripe = 2.dp.toPx()
                                var x = 0f
                                while (x < size.width / 2) {
                                    drawRect(Color.Black, Offset(x, 0f), Size(stripe, size.height))
                                    x += stripe * 2
                                }
                            }
                        }
                    }
                    SidebarScrollFades(backdrop, list)
                }
            }
        }
        val pixels = compose.onNodeWithTag("sidebar-sample").captureToImage().toPixelMap()
        val edge = pixels.height - with(compose.density) { 4.dp.roundToPx() }
        val values = (pixels.width / 8 until pixels.width * 3 / 8).map { pixels[it, edge].green }
        assertTrue("Expected blurred stripes, got ${values.min()}..${values.max()}", values.min() > .2f && values.max() < .8f)
        assertTrue("The sampling base leaked into the clear area", pixels[pixels.width * 3 / 4, pixels.height / 2].red < .05f)
    }

    @Test
    fun conversationBlurFadesBelowTheTitleBeforeTheFirstReadingLine() {
        host.setContent {
            CodexTheme(dynamicColor = false) {
                ConversationFrame(
                    modifier = Modifier.testTag("striped-frame"),
                    footerVisibility = { 0f },
                    header = { Spacer(Modifier.weight(1f)) },
                    notices = {},
                ) { _, _ ->
                    Canvas(Modifier.fillMaxSize()) {
                        drawRect(Color.White)
                        val stripe = 2.dp.toPx()
                        var x = 0f
                        while (x < size.width) {
                            drawRect(Color.Black, Offset(x, 0f), Size(stripe, size.height))
                            x += stripe * 2
                        }
                    }
                }
            }
        }
        val frame = compose.onNodeWithTag("striped-frame")
        val origin = frame.fetchSemanticsNode().boundsInRoot.top
        val titleEnd =
            compose
                .onNodeWithTag("conversation-header")
                .fetchSemanticsNode()
                .boundsInRoot.bottom - origin
        val blurEnd =
            compose
                .onNodeWithTag("edge-blur-top")
                .fetchSemanticsNode()
                .boundsInRoot.bottom - origin
        val pixels = frame.captureToImage().toPixelMap()
        val inset = with(compose.density) { 2.dp.roundToPx() }

        fun contrast(y: Int): Float {
            val values = (pixels.width / 3 until 2 * pixels.width / 3).map { x -> pixels[x, y].red }
            return values.max() - values.min()
        }
        val inFade = contrast(titleEnd.toInt() + inset)
        val clear = contrast(blurEnd.toInt() + inset)
        assertTrue("Contrast below the header was $inFade and past the blur was $clear", clear > .9f && inFade < clear * .8f)
    }

    @Test
    fun allFourEdgesBlurTextureProgressivelyAndLeaveTheCenterSharp() {
        var cells by mutableIntStateOf(80)
        host.setContent {
            CodexTheme(dynamicColor = false) {
                val backdrop = rememberLayerBackdrop(backgroundColor = Color.White)
                Box(Modifier.size(240.dp).testTag("blur-sample")) {
                    Canvas(Modifier.matchParentSize().layerBackdrop(backdrop)) {
                        drawRect(Color.White)
                        val width = size.width / cells
                        val height = size.height / cells
                        for (row in 0 until cells) {
                            for (column in row % 2 until cells step 2) {
                                drawRect(Color.Black, Offset(column * width, row * height), Size(width, height))
                            }
                        }
                    }
                    ScreenEdgeBlur(backdrop, height = 48.dp, sideWidth = 48.dp)
                }
            }
        }
        val sample = compose.onNodeWithTag("blur-sample")
        val fine = sample.captureToImage().toPixelMap()
        compose.runOnIdle { cells = 4 }
        val coarse = sample.captureToImage().toPixelMap()
        for (edge in Edge.entries) {
            // Successive scan lines are parallel to the edge and stay clear of the corners.
            fun contrast(row: Int): Float {
                val depth = (row + .5f) / 80
                val values = (24 until 56).map { cell -> edge.sample(fine, depth, (cell + .5f) / 80) }
                return values.max() - values.min()
            }
            val outer = contrast(1)
            val transition = (2..14).map(::contrast)
            val inner = contrast(15)
            val center = contrast(36)
            val description = "$edge contrast from edge to center: $outer, $transition, $inner, $center"
            assertTrue(description, center > .9f && outer < center * .7f)
            assertTrue(description, transition.any { it > outer + .03f && it < inner - .03f })
            assertTrue(description, transition.zipWithNext().all { (a, b) -> b >= a - .04f })
            assertTrue(description, inner <= center + .03f)

            // A uniform tint lowers contrast but cannot soften a single black/white boundary.
            fun boundaryContrast(
                depth: Float,
                distance: Float,
            ) = abs(edge.sample(coarse, depth, .5f - distance) - edge.sample(coarse, depth, .5f + distance))
            val near = boundaryContrast(.06f, .008f)
            val far = boundaryContrast(.06f, .09f)
            assertTrue("$edge did not spread the boundary: near=$near far=$far", far > near + .05f)
            assertTrue("$edge blurred the central boundary", boundaryContrast(.36f, .008f) > .9f)
        }
    }

    private enum class Edge {
        Top,
        Bottom,
        Left,
        Right,
        ;

        fun sample(
            image: PixelMap,
            depth: Float,
            along: Float,
        ): Float {
            val x =
                when (this) {
                    Top, Bottom -> along
                    Left -> depth
                    Right -> 1f - depth
                }
            val y =
                when (this) {
                    Left, Right -> along
                    Top -> depth
                    Bottom -> 1f - depth
                }
            return image[(x * image.width).toInt(), (y * image.height).toInt()].red
        }
    }
}
