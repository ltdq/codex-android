package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ModelOption
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.styles.NavigationOverlayHost
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModelMenuPlacementTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()

    @Test
    fun compactComposerKeepsItsSelectionVisibleUnderTheStackedMenus() {
        assertStackedMenus(DpSize(380.dp, 280.dp))
    }

    @Test
    fun wideComposerKeepsItsSelectionVisibleUnderTheStackedMenus() {
        assertStackedMenus(DpSize(1000.dp, 720.dp))
    }

    @OptIn(ExperimentalTestApi::class)
    private fun assertStackedMenus(size: DpSize) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication
        val efforts = listOf("none", "minimal", "low", "medium", "high", "xhigh", "max", "ultra")
        val current = ModelOption("sol", "6.2 Sol", efforts, "medium")
        val effortLabel = app.getString(R.string.effort_ultra)
        // Both selected rows are at the end, beyond the initial scroll position on a short window.
        val state =
            ClientState(
                activeServerId = "server",
                selectedThreadId = "thread",
                connection = ConnectionStatus.CONNECTED,
                models = List(16) { ModelOption("other-$it", "Model $it") } + current,
                selectedModel = current.id,
                selectedEffort = "ultra",
            )
        host.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                CodexTheme(dynamicColor = false) {
                    NavigationOverlayHost(Modifier.fillMaxSize().testTag("viewport"), Modifier) {
                        Conversation(state, app.session, onBack = {})
                    }
                }
            }
        }

        val viewport = compose.onNodeWithTag("viewport").getBoundsInRoot()
        val trigger = compose.onNodeWithTag("model-trigger")
        val triggerBounds = trigger.getUnclippedBoundsInRoot()
        trigger.performClick()
        assertContains(viewport, triggerBounds)
        for (label in listOf(current.label, effortLabel)) {
            val triggerText = compose.onNode(hasAnyAncestor(hasTestTag("model-trigger")) and hasText(label), useUnmergedTree = true)
            assertFullyVisible(triggerText, triggerBounds)
        }

        val models = compose.onNodeWithTag("model-menu-surface")
        val primary = models.getBoundsInRoot()
        val currentModel = compose.onNode(hasAnyAncestor(hasTestTag("model-menu")) and hasText(current.label))
        assertContains(viewport, primary)
        assertTrue("The model popup $primary covers the trigger $triggerBounds", primary.bottom <= triggerBounds.top - 2.dp)
        currentModel.assertIsSelected().assert(hasText(effortLabel))
        assertFullyVisible(currentModel, primary)
        currentModel.performClick()

        val back = models.getBoundsInRoot()
        val effortsMenu = compose.onNodeWithTag("effort-menu-surface")
        val front = effortsMenu.getBoundsInRoot()
        assertContains(viewport, front)
        val backCenterX = back.left + back.width / 2
        val frontCenterX = front.left + front.width / 2
        assertEquals(
            "The cards have different horizontal centers: back=$back front=$front",
            backCenterX.value,
            frontCenterX.value,
            2.dp.value,
        )
        assertTrue("The rear card did not recede: $primary -> $back", back.width < primary.width * .99f)
        assertTrue("No visible band of the rear card: back=$back front=$front", front.top >= back.top + 3.dp)
        val overlapWidth = minOf(back.right, front.right) - maxOf(back.left, front.left)
        assertTrue("The cards are separated: back=$back front=$front", overlapWidth >= minOf(back.width, front.width) * .8f)
        assertTrue("The cards have no vertical overlap: back=$back front=$front", minOf(front.bottom, back.bottom) - front.top > 20.dp)
        val checkedEffort = compose.onNode(hasAnyAncestor(hasTestTag("effort-menu")) and hasText(effortLabel))
        checkedEffort.assertIsSelected()
        assertFullyVisible(checkedEffort, front)
        checkedEffort.performTouchInput { click() }
        effortsMenu.assertDoesNotExist()
        models.assertDoesNotExist()
    }

    private fun assertFullyVisible(
        node: SemanticsNodeInteraction,
        container: DpRect,
    ) {
        val full = node.getUnclippedBoundsInRoot()
        val visible = node.getBoundsInRoot()
        assertContains(container, full)
        assertContains(visible, full)
    }

    private fun assertContains(
        outer: DpRect,
        inner: DpRect,
    ) {
        val tolerance = 1.dp
        assertTrue(
            "Expected $inner to be fully visible inside $outer",
            inner.width > 0.dp && inner.height > 0.dp &&
                inner.left >= outer.left - tolerance && inner.right <= outer.right + tolerance &&
                inner.top >= outer.top - tolerance && inner.bottom <= outer.bottom + tolerance,
        )
    }
}
