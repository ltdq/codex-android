package com.cy.codex.ui.styles

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.R
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

@OptIn(ExperimentalTestApi::class)
class NavigationAnimationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()

    private fun mount(compact: Boolean) {
        host.setContent {
            val size = DpSize(if (compact) 480.dp else 960.dp, 720.dp)
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                CodexTheme(dynamicColor = false) {
                    var expanded by remember { mutableStateOf(!compact) }
                    Navigation(
                        scene = rememberLayerBackdrop(),
                        compact = compact,
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        sidebar = { Box(Modifier.fillMaxSize().testTag("list")) },
                    ) {
                        Box(Modifier.fillMaxSize().testTag("page"))
                    }
                }
            }
        }
    }

    private fun toggle(open: Boolean) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val label = if (open) R.string.nav_expand_sessions else R.string.nav_collapse_sessions
        compose.onNodeWithContentDescription(app.getString(label)).performClick()
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test
    fun oneGlassPanelClosesIntoTheTopLeftButton() {
        mount(false)
        val full = bounds("navigation_docked_surface")
        val page = bounds("page")
        toggle(false)
        val button = bounds("navigation_docked_surface")
        assertEquals(button.width, button.height, 1f)
        assertEquals(full.left, button.left, 1f)
        assertTrue(button.bottom < full.center.y)
        assertEquals(page, bounds("page"))
        compose.onNodeWithTag("list").assertDoesNotExist()
        toggle(true)
        assertEquals(full, bounds("navigation_docked_surface"))
        compose.onAllNodesWithTag("list").assertCountEquals(1)
    }

    @Test
    fun reversalKeepsTheSamePanelAndTheFullSizeList() {
        mount(false)
        val panel = "navigation_docked_surface"
        val full = bounds(panel)
        val labelSize = compose.onNodeWithTag("list").fetchSemanticsNode().size
        compose.mainClock.autoAdvance = false
        try {
            toggle(false)
            compose.mainClock.advanceTimeBy(96)
            val middle = bounds(panel)
            assertTrue(middle.width < full.width && middle.height < full.height)
            toggle(true)
            compose.mainClock.advanceTimeByFrame()
            val reversed = bounds(panel)
            assertTrue(reversed.width < full.width && reversed.height < full.height)
            compose.mainClock.advanceTimeBy(100)
            assertTrue(bounds(panel).width > middle.width)
            assertEquals(labelSize, compose.onNodeWithTag("list").fetchSemanticsNode().size)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertEquals(full, bounds(panel))
    }

    @Test
    fun compactMenuDismissesFromTheAreaOutsideIt() {
        mount(true)
        val button = bounds("navigation_compact_surface")
        val page = bounds("page")
        toggle(true)
        compose.onNodeWithTag("list").assertIsDisplayed()
        val full = bounds("navigation_compact_surface")
        assertTrue(full.width < page.width)
        compose.onNodeWithTag("navigation_compact_surface").performTouchInput {
            click(
                androidx.compose.ui.geometry
                    .Offset(width + 20f, centerY),
            )
        }
        compose.onNodeWithTag("list").assertDoesNotExist()
        assertEquals(page, bounds("page"))
        assertEquals(button, bounds("navigation_compact_surface"))
    }
}
