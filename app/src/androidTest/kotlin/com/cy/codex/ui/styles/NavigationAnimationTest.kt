package com.cy.codex.ui.styles

import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
    fun dockAndPreviewKeepSquareContentProportionalWhileExpanding() {
        mountNavigation()
        val full = bounds(DOCK)
        val original = bounds(CONTENT_MARKER)
        tap(LOGO)
        settle()

        fun checkExpansion(
            surface: String,
            open: () -> Unit,
        ) {
            open()
            val middle = firstFrame(surface) { it.height in full.height * .45f..full.height * .65f }
            val marker = bounds(CONTENT_MARKER)
            assertTrue("Missing marker inside $surface: $marker", marker.width > original.width * .2f)
            assertEquals("Distorted marker inside $surface at $middle", marker.width, marker.height, 1f)
            val later = firstFrame(surface) { it.height in full.height * .7f..full.height * .9f }
            assertTrue("Expected $surface to expand between frames", later.width > middle.width)
            settle()
        }

        checkExpansion(DOCK) { tap(LOGO) }
        tap(LOGO)
        settle()
        checkExpansion(PREVIEW) { hover(CHAT_TILE) }
    }

    @Test
    fun dockAndPreviewExpandMonotonicallyAndCloseBesideTheirTrigger() {
        mountNavigation()
        val full = bounds(DOCK)
        tap(LOGO)
        settle()

        fun checkMotion(
            surface: String,
            trigger: String,
            open: () -> Unit,
            close: () -> Unit,
        ) {
            open()
            val opening = firstFrame(surface) { it.width < full.width }
            val widths =
                List(60) {
                    compose.mainClock.advanceTimeByFrame()
                    bounds(surface).width
                }
            assertTrue("Expected intermediate widths", widths.any { it > opening.width && it < full.width })
            assertTrue("Width increased past rest: $widths", widths.all { it <= full.width + .01f })
            assertTrue("Width reversed during opening: $widths", widths.zipWithNext().all { (a, b) -> a <= b + .01f })
            assertTrue("Did not settle at ${full.width}: $widths", widths.takeLast(5).all { it == full.width })

            val source = bounds(trigger)
            val gapWidth = with(compose.density) { NavigationLayout().cardSpacing.toPx() }
            val gapCenter = Offset(full.left - gapWidth / 2, source.center.y)
            close()
            var last = full
            repeat(90) {
                compose.mainClock.advanceTimeByFrame()
                val current = compose.onAllNodesWithTag(surface, useUnmergedTree = true).fetchSemanticsNodes().singleOrNull()
                if (current == null) {
                    assertTrue("Expected final x inside gap: $last", last.center.x in (full.left - gapWidth)..full.left)
                    val tolerance = maxOf(2f, (full.center - gapCenter).getDistance() * .015f)
                    assertTrue("Expected $surface to close at $gapCenter, got $last", (last.center - gapCenter).getDistance() <= tolerance)
                    return
                }
                current.boundsInRoot.takeUnless { it.isEmpty }?.let { last = it }
            }
            throw AssertionError("$surface remained visible at $last")
        }

        checkMotion(DOCK, LOGO, open = { tap(LOGO) }, close = { tap(LOGO) })
        checkMotion(PREVIEW, SETTINGS_TILE, open = { tap(SETTINGS_TILE) }, close = ::tapOutside)
    }

    @Test
    fun previewOpensFromHoveredIconAndClosesTowardTheLastIcon() {
        mountNavigation()
        val full = bounds(DOCK)
        val chats = bounds(CHAT_TILE)
        val settings = bounds(SETTINGS_TILE)
        tap(LOGO)
        settle()

        hover(CHAT_TILE)
        val opening = firstFrame(PREVIEW) { it.height < full.height * .55f }
        assertNearIcon(opening, chats, full)
        settle()
        hover(SETTINGS_TILE)
        compose.mainClock.advanceTimeBy(32)
        hover(CHAT_TILE)
        compose.mainClock.advanceTimeBy(32)
        hover(SETTINGS_TILE)
        settle()
        node(SETTINGS_PAGE).assertExists()
        node(CHAT_PAGE).assertDoesNotExist()
        compose.onNodeWithTag(DOCK).assertDoesNotExist()
        compose.onAllNodesWithTag(CONTENT).assertCountEquals(1)
        compose.onNodeWithTag(CHAT_TILE, useUnmergedTree = true).assertIsSelected()
        assertEquals(full.height, bounds(PREVIEW).height, 2f)

        compose.onNodeWithTag(SHELL).performMouseInput { moveTo(Offset(width - 2f, centerY)) }
        val closing = firstFrame(PREVIEW) { it.height < full.height * .3f && it.center.y > (settings.center.y + full.center.y) / 2 }
        assertNearIcon(closing, settings, full)
        settle()
        compose.onNodeWithTag(CONTENT).assertDoesNotExist()

        hover(SETTINGS_TILE)
        val reopening = firstFrame(PREVIEW) { it.height < full.height * .55f }
        assertNearIcon(reopening, settings, full)
    }

    @Test
    fun mouseClickPreviewStaysOpenAcrossTheGapUntilPointerLeavesTheMenu() {
        mountNavigation()
        tap(LOGO)
        settle()
        node(SETTINGS_TILE).performMouseInput {
            moveTo(center)
            press()
            release()
        }
        settle()
        val tile = bounds(SETTINGS_TILE)
        val menu = bounds(PREVIEW)
        val shell = bounds(SHELL)
        val gap = Offset((tile.right + menu.left) / 2, tile.center.y)
        assertTrue("Expected a gap between $tile and $menu", gap.x > tile.right && gap.x < menu.left)
        node(SHELL).performMouseInput { moveTo(gap - shell.topLeft) }
        compose.mainClock.advanceTimeBy(80)
        node(PREVIEW).assertExists()

        node(SHELL).performMouseInput { moveTo(menu.center - shell.topLeft) }
        settle()
        node(SETTINGS_PAGE).assertExists()
        node(CHAT_TILE).assertIsSelected()
        node(DOCK).assertDoesNotExist()

        val outside = Offset((menu.right + shell.right) / 2, menu.center.y)
        assertTrue("Expected page space beside $menu", outside.x > menu.right && outside.x < shell.right)
        node(SHELL).performMouseInput { moveTo(outside - shell.topLeft) }
        settle()
        node(PREVIEW).assertDoesNotExist()
        node(CONTENT).assertDoesNotExist()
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
    fun pinnedNamesFollowMouseHoverAndStayHiddenForTouchAndSemanticClicks() {
        mountNavigation()
        hover(CHAT_TILE)
        settle()
        hover(SETTINGS_TILE)
        compose.mainClock.advanceTimeBy(48)
        compose.onNodeWithText(CHAT_LABEL).assertExists()
        compose.onNodeWithText(SETTINGS_LABEL).assertExists()
        settle()
        compose.onNodeWithText(CHAT_LABEL).assertDoesNotExist()
        compose.onNodeWithText(SETTINGS_LABEL).assertExists()
        node(CHAT_TILE).assertIsSelected()
        node(CHAT_PAGE).assertExists()

        node(SETTINGS_TILE).performMouseInput { press() }
        compose.mainClock.advanceTimeBy(64)
        compose.onNodeWithText(SETTINGS_LABEL).assertExists()
        node(SETTINGS_TILE).performMouseInput { release() }
        settle()
        node(SETTINGS_TILE).assertIsSelected()
        compose.onNodeWithText(SETTINGS_LABEL).assertExists()

        node(SHELL).performMouseInput { moveTo(Offset(width - 2f, centerY)) }
        settle()
        compose.onNodeWithText(SETTINGS_LABEL).assertDoesNotExist()

        tap(CHAT_TILE)
        compose.mainClock.advanceTimeBy(48)
        node(CHAT_TILE).assertIsSelected()
        compose.onNodeWithText(CHAT_LABEL).assertDoesNotExist()
        node(SETTINGS_TILE).performClick()
        compose.mainClock.advanceTimeBy(48)
        node(SETTINGS_TILE).assertIsSelected()
        node(SETTINGS_PAGE).assertExists()
        compose.onNodeWithText(SETTINGS_LABEL).assertDoesNotExist()
        compose.onNodeWithTag(PREVIEW).assertDoesNotExist()
        compose.onNodeWithTag(DOCK).assertExists()
    }

    @Test
    fun longPressNamePersistsAfterReleaseAndDismissesOnOutsideTapOrDragAway() {
        mountNavigation()
        val timeout =
            android.view.ViewConfiguration
                .getLongPressTimeout()
                .toLong()

        fun holdSettings() {
            node(SETTINGS_TILE).performTouchInput { down(center) }
            compose.mainClock.advanceTimeBy(timeout + 160L)
        }
        holdSettings()
        compose.onNodeWithText(SETTINGS_LABEL).assertExists()
        node(CHAT_TILE).assertIsSelected()
        node(PREVIEW).assertDoesNotExist()
        node(SETTINGS_TILE).performTouchInput { up() }
        settle()
        compose.onNodeWithText(SETTINGS_LABEL).assertExists()
        node(CHAT_TILE).assertIsSelected()
        tapOutside()
        settle()
        compose.onNodeWithText(SETTINGS_LABEL).assertDoesNotExist()

        holdSettings()
        compose.onNodeWithText(SETTINGS_LABEL).assertExists()
        node(SHELL).performTouchInput { moveTo(Offset(width - 2f, centerY)) }
        settle()
        compose.onNodeWithText(SETTINGS_LABEL).assertDoesNotExist()
        node(SHELL).performTouchInput { up() }
        node(CHAT_TILE).assertIsSelected()

        tap(LOGO)
        settle()
        holdSettings()
        node(PREVIEW).assertDoesNotExist()
        node(SETTINGS_TILE).performTouchInput { up() }
        settle()
        node(PREVIEW).assertDoesNotExist()
        node(DOCK).assertDoesNotExist()
        node(CHAT_TILE).assertIsSelected()
    }

    @Test
    fun collapsedItemTapsPreviewTheirOwnMenusUntilAnOutsideTap() {
        mountNavigation()
        val full = bounds(DOCK)
        val settings = bounds(SETTINGS_TILE)
        tap(LOGO)
        settle()
        tap(SETTINGS_TILE)
        val opening = firstFrame(PREVIEW) { it.height < full.height * .55f }
        assertNearIcon(opening, settings, full)
        settle()
        node(SETTINGS_PAGE).assertExists()
        node(CHAT_TILE).assertIsSelected()
        compose.onNodeWithTag(DOCK).assertDoesNotExist()

        tap(CHAT_TILE)
        settle()
        node(CHAT_PAGE).assertExists()
        node(SETTINGS_PAGE).assertDoesNotExist()
        tap(SETTINGS_TILE)
        compose.mainClock.advanceTimeBy(32)
        tap(CHAT_TILE)
        compose.mainClock.advanceTimeBy(16)
        tap(SETTINGS_TILE)
        settle()
        node(SETTINGS_PAGE).assertExists()
        node(CHAT_PAGE).assertDoesNotExist()
        node(CHAT_TILE).assertIsSelected()
        compose.onAllNodesWithTag(CONTENT).assertCountEquals(1)
        compose.onNodeWithTag(DOCK).assertDoesNotExist()
        tapOutside()
        settle()
        compose.onNodeWithTag(PREVIEW).assertDoesNotExist()
        compose.onNodeWithTag(CONTENT).assertDoesNotExist()

        tap(SETTINGS_TILE)
        settle()
        tap(CONTENT)
        settle()
        compose.onNodeWithTag(PREVIEW).assertDoesNotExist()
        compose.onNodeWithTag(DOCK).assertDoesNotExist()

        tap(LOGO)
        settle()
        compose.onNodeWithTag(DOCK).assertExists()
        node(CHAT_PAGE).assertExists()
    }

    private fun node(tag: String): SemanticsNodeInteraction = compose.onNodeWithTag(tag, useUnmergedTree = true)

    private fun tapOutside() {
        compose.onNodeWithTag(SHELL).performTouchInput {
            down(Offset(width - 2f, centerY))
            up()
        }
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
                    val renderList: @Composable (String, () -> Unit) -> Unit = { page, onListAction ->
                        listState.SaveableStateProvider("list") {
                            Box(Modifier.fillMaxSize().testTag(CONTENT).clickable(onClick = onListAction)) {
                                Box(Modifier.fillMaxSize().testTag(page))
                                Box(
                                    Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(y = 24.dp)
                                        .size(24.dp)
                                        .testTag(CONTENT_MARKER),
                                )
                            }
                        }
                    }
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
                                onClick = { selected = CHAT_PAGE },
                                modifier = Modifier.testTag(CHAT_TILE),
                                contentDescription = CHAT_LABEL,
                            ) { Box(Modifier.fillMaxSize()) }
                        },
                        bottomItems = {
                            item(
                                key = SETTINGS_PAGE,
                                selected = selected == SETTINGS_PAGE,
                                onClick = { selected = SETTINGS_PAGE },
                                modifier = Modifier.testTag(SETTINGS_TILE),
                                contentDescription = SETTINGS_LABEL,
                            ) { Box(Modifier.fillMaxSize()) }
                        },
                        listCard = { renderList(selected) {} },
                        previewCard = { key, dismiss -> renderList(key as String, dismiss) },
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
        const val CONTENT_MARKER = "navigation-test-square"
        const val CONTENT = "navigation-test-content"
        const val CHAT_TILE = "navigation-test-chat-tile"
        const val SETTINGS_TILE = "navigation-test-settings-tile"
        const val CHAT_PAGE = "navigation-test-chat-page"
        const val SETTINGS_PAGE = "navigation-test-settings-page"
        const val CHAT_LABEL = "Chats"
        const val SETTINGS_LABEL = "Settings"
    }
}
