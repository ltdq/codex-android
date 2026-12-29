package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.state.AgentHistoryPage
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ConversationItem
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.styles.LocalOpenSidebar
import com.cy.codex.ui.theme.CodexTheme
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold

@RunWith(AndroidJUnit4::class)
class AgentConversationsTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()

    @Test
    fun lateAgentCanBeOpenedAfterEachThreadListRefresh() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication
        val root = ThreadSummary("root", "Main task", "", "/work", "idle", "server")
        val agent = root.copy(id = "child", parentThreadId = root.id, agentName = "Builder")
        var state by mutableStateOf(
            ClientState(
                activeServerId = root.serverId,
                selectedThreadId = root.id,
                connection = ConnectionStatus.CONNECTED,
                threads = listOf(root),
                draft = "Main draft",
            ),
        )
        val actions =
            object : ClientActions by app.session {
                override suspend fun readAgentHistory(
                    id: String,
                    cursor: String?,
                ) = AgentHistoryPage(listOf(ConversationItem(id, "turn", "agentMessage", "Agent reply")), null)
            }
        host.setContent {
            CodexTheme(dynamicColor = false) {
                Scaffold { AgentConversations(state, actions, onBack = {}) }
            }
        }

        val mainDraft = compose.onNodeWithText("Main draft")
        mainDraft.assertIsDisplayed()
        repeat(2) {
            compose.runOnIdle { state = state.copy(threads = listOf(root, agent)) }
            mainDraft.assertIsDisplayed()
            compose.onNodeWithContentDescription(app.getString(R.string.conversation_menu)).performClick()
            compose.onNodeWithText("Builder").assertDoesNotExist()
            compose.onNodeWithText(app.getString(R.string.agent_switch)).performClick()
            compose.onNodeWithText("Builder").performClick()
            compose.onNodeWithTag("agent-timeline/child").assertIsDisplayed()
            compose.onNodeWithText("Agent reply").assertIsDisplayed()

            compose.runOnIdle { state = state.copy(threads = listOf(root)) }
            compose.onNodeWithText(root.title).assertIsDisplayed()
            mainDraft.assertIsDisplayed()
            compose.onNodeWithTag("agent-timeline/child").assertDoesNotExist()
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun swipeAndPickerOpenDescendantsWithoutSwitchingTheMainSession() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication
        val root = ThreadSummary("root", "Main task", "", "/work", "idle", "server", gitBranch = "feature")
        val first = root.copy(id = "a", parentThreadId = root.id, agentName = "Builder", updatedAt = 10)
        val nested = root.copy(id = "b", parentThreadId = first.id, agentName = "Reviewer", updatedAt = 20)
        val other = first.copy(id = "c", serverId = "other", agentName = "Other server", updatedAt = 30)
        var state by mutableStateOf(
            ClientState(
                activeServerId = root.serverId,
                selectedThreadId = root.id,
                connection = ConnectionStatus.CONNECTED,
                threads = listOf(root, first, nested, other),
                draft = "Main draft",
            ),
        )
        val history =
            List(39) { index -> ConversationItem("b-$index", "turn", "agentMessage", "Review note $index") } +
                ConversationItem("b", "turn", "agentMessage", "Output from b")
        val actions =
            object : ClientActions by app.session {
                override suspend fun readAgentHistory(
                    id: String,
                    cursor: String?,
                ) = AgentHistoryPage(
                    if (id ==
                        "b"
                    ) {
                        history
                    } else {
                        listOf(ConversationItem(id, "turn", "agentMessage", "Output from $id"))
                    },
                    null,
                )
            }
        var reveals = 0
        host.setContent {
            CodexTheme(dynamicColor = false) {
                Scaffold {
                    CompositionLocalProvider(LocalOpenSidebar provides { reveals++ }) {
                        Box(Modifier.fillMaxSize().testTag("pages")) {
                            InterceptPlatformTextInput(interceptor = { _, _ -> awaitCancellation() }) {
                                AgentConversations(state, actions, onBack = {})
                            }
                        }
                    }
                }
            }
        }
        val pages = compose.onNodeWithTag("pages")
        val picker = compose.onNodeWithContentDescription(app.getString(R.string.conversation_menu))
        val back = compose.onNodeWithTag("conversation-back")
        val composer = compose.onNodeWithTag("conversation-composer-area")
        val initialBack = back.fetchSemanticsNode().boundsInRoot
        val initialPicker = picker.fetchSemanticsNode().boundsInRoot
        val draft = compose.onNodeWithContentDescription(app.getString(R.string.conversation_draft))
        val caret = TextRange(4)
        draft.performTextInputSelection(caret)
        val initialComposer = composer.fetchSemanticsNode().boundsInRoot
        val title = compose.onNodeWithTag("conversation-title")
        val titleLeft = title.fetchSemanticsNode().boundsInRoot.left
        compose.onNodeWithText(root.title).assertIsDisplayed()
        picker.performClick()
        compose.onNodeWithText(app.getString(R.string.thread_new)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.conversation_rename)).assertDoesNotExist()
        compose.onNodeWithText(app.getString(R.string.conversation_archive)).assertDoesNotExist()
        val submenu = compose.onNodeWithText(app.getString(R.string.agent_switch))
        val mainChoice = compose.onNodeWithText(app.getString(R.string.agent_main))
        mainChoice.assertDoesNotExist()
        compose.onNodeWithText("Builder").assertDoesNotExist()
        compose.onNodeWithText("Reviewer").assertDoesNotExist()
        submenu.performClick()
        mainChoice.assertIsSelected()
        compose.onNodeWithText("Builder").assertIsDisplayed()
        compose.onNodeWithText("Reviewer").assertIsDisplayed()
        compose.onNodeWithText("Other server").assertDoesNotExist()
        host.pressBack()
        compose.waitUntil(timeoutMillis = 3_000) { compose.onAllNodesWithText("Reviewer").fetchSemanticsNodes().isEmpty() }
        mainChoice.assertDoesNotExist()
        submenu.assertIsDisplayed()
        host.pressBack()
        compose.waitUntil(timeoutMillis = 3_000) {
            compose.onAllNodesWithText(app.getString(R.string.agent_switch)).fetchSemanticsNodes().isEmpty()
        }
        pages.performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(1, reveals) }
        pages.performTouchInput {
            down(Offset(width * 0.85f, centerY))
            moveTo(Offset(width * 0.78f, centerY))
            moveTo(Offset(width * 0.50f, centerY))
        }
        assertEquals(initialBack, back.fetchSemanticsNode().boundsInRoot)
        assertEquals(initialPicker, picker.fetchSemanticsNode().boundsInRoot)
        assertEquals(titleLeft, title.fetchSemanticsNode().boundsInRoot.left, 1f)
        compose.onNodeWithText("Main task").assertIsDisplayed()
        compose.onNodeWithText("Reviewer").assertDoesNotExist()
        compose.onNodeWithText("Output from b").assertExists()
        val sliding = composer.fetchSemanticsNode().boundsInRoot
        assertEquals(initialComposer.left, sliding.left, 1f)
        assertEquals(initialComposer.right, sliding.right, 1f)
        assertTrue("Composer should move down during the swipe: $initialComposer -> $sliding", sliding.top > initialComposer.top)
        pages.performTouchInput { moveTo(Offset(width * 0.23f, centerY)) }
        compose.onNodeWithText("Main task").assertDoesNotExist()
        compose.onNodeWithText("Reviewer").assertIsDisplayed()
        pages.performTouchInput {
            moveTo(Offset(width * 0.12f, centerY))
            up()
        }
        compose.onNodeWithTag("agent-timeline/b").assertIsDisplayed()
        compose.onNodeWithText("Reviewer").assertIsDisplayed()
        composer.assertDoesNotExist()
        assertEquals(initialBack, back.fetchSemanticsNode().boundsInRoot)
        assertEquals(initialPicker, picker.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText("Output from b").assertIsDisplayed()
        val agentPage = hasAnyAncestor(hasTestTag("agent-timeline/b"))
        val newest = compose.onNode(agentPage and hasTestTag("conversation-entry/b")).fetchSemanticsNode()
        val fadeBottom = compose.onNodeWithTag("edge-blur-bottom").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Newest agent item overlaps bottom fade: ${newest.boundsInRoot}",
            newest.positionInRoot.y + newest.size.height <= fadeBottom.top + 1f,
        )
        assertEquals(newest.size.height.toFloat(), newest.boundsInRoot.height, 1f)
        val agentList = compose.onNode(agentPage and hasScrollToIndexAction())
        agentList.performScrollToIndex(0)
        agentList.performTouchInput { swipeDown() }
        val oldest = compose.onNode(agentPage and hasTestTag("conversation-entry/b-0")).fetchSemanticsNode()
        val fadeTop = compose.onNodeWithTag("edge-blur-top").fetchSemanticsNode().boundsInRoot
        val header = compose.onNodeWithTag("conversation-header").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Oldest agent item overlaps title or fade: ${oldest.boundsInRoot} / $header / $fadeTop",
            oldest.positionInRoot.y >= maxOf(header.bottom, fadeTop.bottom) - 1f,
        )
        assertEquals(oldest.size.height.toFloat(), oldest.boundsInRoot.height, 1f)
        compose.runOnIdle { state = state.copy(threads = listOf(root, first.copy(updatedAt = 40), nested, other)) }
        compose.onNodeWithTag("agent-timeline/b").assertIsDisplayed()
        picker.performClick()
        compose.onNodeWithText(app.getString(R.string.agent_refresh)).assertIsDisplayed()
        submenu.performClick()
        compose.onNode(hasText("Reviewer") and isSelected()).assertIsDisplayed()
        compose.onNodeWithText("Other server").assertDoesNotExist()
        compose.onNodeWithText("Builder").performClick()
        compose.onNodeWithTag("agent-timeline/a").assertIsDisplayed()
        pages.performTouchInput {
            down(Offset(width * 0.10f, centerY))
            moveTo(Offset(width * 0.18f, centerY))
            moveTo(Offset(width * 0.55f, centerY))
        }
        val returning = composer.fetchSemanticsNode().boundsInRoot
        assertTrue(returning.top > initialComposer.top && returning.height > 0f)
        assertEquals(initialComposer.left, returning.left, 1f)
        assertEquals(initialPicker, picker.fetchSemanticsNode().boundsInRoot)
        pages.performTouchInput {
            moveTo(Offset(width * 0.93f, centerY))
            up()
        }
        compose.onNodeWithText(root.title).assertIsDisplayed()
        compose.onNodeWithText("Main draft").assertIsDisplayed()
        assertEquals(initialComposer, composer.fetchSemanticsNode().boundsInRoot)
        assertEquals(caret, draft.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        compose.runOnIdle { assertEquals(1, reveals) }
    }
}
