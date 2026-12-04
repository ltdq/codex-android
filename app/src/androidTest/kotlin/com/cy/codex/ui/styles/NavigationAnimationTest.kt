package com.cy.codex.ui.styles

import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.cy.codex.ui.component.NavigationLogo
import com.cy.codex.ui.theme.CodexTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class NavigationAnimationTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private var host: ComponentActivity? = null

    @After
    fun closeHost() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { host?.finish() }
    }

    @Test
    fun logoCanReverseTheDockTwiceWithoutJumpingToEitherEnd() {
        mountNavigation()
        val full = bounds(DOCK)
        val source = bounds(LOGO)
        tap(LOGO)
        settle()
        compose.onNodeWithTag(CONTENT).assertDoesNotExist()

        tap(LOGO)
        val opening = firstFrame(DOCK) { it.height < full.height * .55f }
        assertNearIcon(opening, source, full)
        firstFrame(DOCK) { it.height > full.height * .45f && it.height < full.height * .85f }

        tap(LOGO)
        val closing = firstFrame(DOCK) { it.height > source.height && it.height < full.height }
        val smaller = firstFrame(DOCK) { it.height < closing.height - 1f && it.height > source.height }
        tap(LOGO)
        val reversed = firstFrame(DOCK) { it.height > source.height && it.height < full.height }
        assertTrue("Panel jumped on reversal: $smaller -> $reversed", abs(reversed.height - smaller.height) < full.height * .35f)
        settle()
        assertEquals(full.height, bounds(DOCK).height, 2f)
        compose.onAllNodesWithTag(CONTENT).assertCountEquals(1)
        compose.onNodeWithTag(CHAT_PAGE, useUnmergedTree = true).assertExists()
    }

    @Test
    fun previewOpensFromHoveredIconAndClosesTowardTheLastIcon() {
        mountNavigation()
        val full = bounds(CONTENT)
        val chats = bounds(CHAT_TILE)
        val settings = bounds(SETTINGS_TILE)
        tap(LOGO)
        settle()

        hover(CHAT_TILE)
        val opening = firstFrame(CONTENT) { it.height < full.height * .55f }
        assertNearIcon(opening, chats, full)
        settle()
        hover(SETTINGS_TILE)
        compose.mainClock.advanceTimeBy(32)
        hover(CHAT_TILE)
        compose.mainClock.advanceTimeBy(32)
        hover(SETTINGS_TILE)
        settle()
        compose.onAllNodesWithTag(CONTENT).assertCountEquals(1)
        compose.onNodeWithTag(CHAT_TILE, useUnmergedTree = true).assertIsSelected()
        assertEquals(full.height, bounds(CONTENT).height, 2f)

        compose.onNodeWithTag(SHELL).performMouseInput { moveTo(Offset(width - 2f, centerY)) }
        val closing = firstFrame(CONTENT) { it.height < full.height * .3f && it.center.y > (settings.center.y + full.center.y) / 2 }
        assertNearIcon(closing, settings, full)
        settle()
        compose.onNodeWithTag(CONTENT).assertDoesNotExist()

        hover(SETTINGS_TILE)
        val reopening = firstFrame(CONTENT) { it.height < full.height * .55f }
        assertNearIcon(reopening, settings, full)
    }

    @Test
    fun previewOpensWhileTheDockIsStillClosingWithOneActionableList() {
        mountNavigation()
        val full = bounds(DOCK)
        val settings = bounds(SETTINGS_TILE)
        tap(LOGO)
        firstFrame(DOCK) { it.height < full.height * .98f }
        hover(SETTINGS_TILE)
        val opening = firstFrame(PREVIEW) { it.height < full.height * .55f }
        val closing = bounds(DOCK)
        assertNearIcon(opening, settings, full)
        assertTrue("Dock already closed: $closing", closing.height > bounds(LOGO).height)
        compose.onAllNodes(hasClickAction() and hasTestTag(CONTENT), useUnmergedTree = true).assertCountEquals(1)

        compose.mainClock.advanceTimeBy(48)
        assertTrue("Dock stopped closing", bounds(DOCK).height < closing.height)
        assertTrue("Preview stopped expanding", bounds(PREVIEW).height > opening.height)
        settle()
        compose.onNodeWithTag(DOCK).assertDoesNotExist()
        compose.onNodeWithTag(PREVIEW).assertExists()
        compose.onAllNodes(hasClickAction() and hasTestTag(CONTENT), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun rapidHoverThenDestinationTapsLeaveOnlyTheSelectedDockContent() {
        mountNavigation()
        hover(CHAT_TILE)
        settle()
        hover(SETTINGS_TILE)
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithText(CHAT_LABEL).assertExists()
        compose.onNodeWithText(SETTINGS_LABEL).assertExists()
        hover(CHAT_TILE)
        settle()
        compose.onNodeWithText(CHAT_LABEL).assertExists()
        compose.onNodeWithText(SETTINGS_LABEL).assertDoesNotExist()

        tap(LOGO)
        settle()
        hover(SETTINGS_TILE)
        firstFrame(CONTENT) { true }
        tap(SETTINGS_TILE)
        compose.mainClock.advanceTimeBy(32)
        tap(CHAT_TILE)
        compose.mainClock.advanceTimeBy(16)
        tap(SETTINGS_TILE)
        settle()
        compose.onNodeWithTag(SETTINGS_TILE, useUnmergedTree = true).assertIsSelected()
        compose.onNodeWithTag(SETTINGS_PAGE, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(CHAT_PAGE, useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodesWithTag(CONTENT).assertCountEquals(1)
        assertEquals(bounds(DOCK).height, bounds(CONTENT).height, 2f)
    }

    private fun mountNavigation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val command = "am start -W -n ${instrumentation.targetContext.packageName}/${ComponentActivity::class.java.name}"
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use {
            val output = it.readText()
            assertTrue(output, "Status: ok" in output)
        }
        compose.waitUntil(timeoutMillis = 10_000) {
            instrumentation.runOnMainSync {
                host =
                    ActivityLifecycleMonitorRegistry
                        .getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .firstOrNull { it.javaClass == ComponentActivity::class.java } as? ComponentActivity
            }
            host != null
        }
        instrumentation.runOnMainSync {
            requireNotNull(host).setContent {
                CodexTheme(dynamicColor = false) {
                    var expanded by remember { mutableStateOf(true) }
                    var selected by remember { mutableStateOf(CHAT_PAGE) }
                    val listState = rememberSaveableStateHolder()
                    Navigation(
                        modifier = Modifier.testTag(SHELL),
                        layout = NavigationLayout(listWidth = 164.dp, minContentWidth = 24.dp),
                        windowInsets = WindowInsets(0),
                        listVisible = expanded,
                        header = {
                            Box(Modifier.testTag(LOGO)) {
                                NavigationLogo(expanded, onClick = { expanded = !expanded })
                            }
                        },
                        topItems = {
                            item(
                                key = CHAT_PAGE,
                                selected = selected == CHAT_PAGE,
                                onClick = {
                                    selected = CHAT_PAGE
                                    expanded = true
                                },
                                modifier = Modifier.testTag(CHAT_TILE),
                                contentDescription = CHAT_LABEL,
                            ) { Box(Modifier.fillMaxSize()) }
                        },
                        bottomItems = {
                            item(
                                key = SETTINGS_PAGE,
                                selected = selected == SETTINGS_PAGE,
                                onClick = {
                                    selected = SETTINGS_PAGE
                                    expanded = true
                                },
                                modifier = Modifier.testTag(SETTINGS_TILE),
                                contentDescription = SETTINGS_LABEL,
                            ) { Box(Modifier.fillMaxSize()) }
                        },
                        listCard = {
                            listState.SaveableStateProvider("list") {
                                Box(Modifier.fillMaxSize().testTag(CONTENT).clickable { }) {
                                    Box(Modifier.fillMaxSize().testTag(selected))
                                }
                            }
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun tap(tag: String) {
        compose.onNodeWithTag(tag, useUnmergedTree = true).performTouchInput {
            down(center)
            up()
        }
    }

    private fun hover(tag: String) {
        compose.onNodeWithTag(tag, useUnmergedTree = true).performMouseInput { moveTo(center) }
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
    }

    private fun firstFrame(
        tag: String,
        matches: (Rect) -> Boolean,
    ): Rect {
        var previous: Rect? = null
        repeat(70) {
            compose.mainClock.advanceTimeByFrame()
            val nodes = compose.onAllNodesWithTag(tag, useUnmergedTree = true).fetchSemanticsNodes()
            assertTrue("Duplicate $tag surfaces", nodes.size < 2)
            previous = nodes.singleOrNull()?.boundsInRoot
            previous?.takeIf { !it.isEmpty && matches(it) }?.let { return it }
        }
        throw AssertionError("No matching animation frame for $tag. Last bounds $previous")
    }

    private fun assertNearIcon(
        frame: Rect,
        icon: Rect,
        full: Rect,
    ) {
        val iconDistance = (frame.center - icon.center).getDistance()
        val dockDistance = (frame.center - full.center).getDistance()
        assertTrue("Expected motion from $icon toward $full, saw $frame", iconDistance < dockDistance)
    }

    private companion object {
        const val SHELL = "navigation-test-shell"
        const val PREVIEW = "navigation_preview_surface"
        const val DOCK = "navigation_docked_surface"
        const val LOGO = "navigation-test-logo"
        const val CONTENT = "navigation-test-content"
        const val CHAT_TILE = "navigation-test-chat-tile"
        const val SETTINGS_TILE = "navigation-test-settings-tile"
        const val CHAT_PAGE = "navigation-test-chat-page"
        const val SETTINGS_PAGE = "navigation-test-settings-page"
        const val CHAT_LABEL = "Chats"
        const val SETTINGS_LABEL = "Settings"
    }
}
