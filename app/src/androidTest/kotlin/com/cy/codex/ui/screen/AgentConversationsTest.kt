package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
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
import com.cy.codex.ui.styles.LocalRevealNavigationRail
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold

@RunWith(AndroidJUnit4::class)
class AgentConversationsTest {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()

    @Test
    fun swipeAndPickerOpenDescendantsWithoutSwitchingTheMainSession() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication
        val root = ThreadSummary("root", "Main task", "", "/work", "idle", "server")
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
        val actions =
            object : ClientActions by app.session {
                override suspend fun readAgentHistory(
                    id: String,
                    cursor: String?,
                ) = AgentHistoryPage(listOf(ConversationItem(id, "turn", "agentMessage", "Output from $id")), null)
            }
        var reveals = 0
        host.setContent {
            CodexTheme(dynamicColor = false) {
                Scaffold {
                    CompositionLocalProvider(LocalRevealNavigationRail provides { reveals++ }) {
                        Box(Modifier.fillMaxSize().testTag("pages")) {
                            AgentConversations(state, actions, onBack = {})
                        }
                    }
                }
            }
        }
        val pages = compose.onNodeWithTag("pages")
        pages.performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(1, reveals) }
        pages.performTouchInput { swipeLeft() }
        compose.onNodeWithTag("agent-timeline/b").assertIsDisplayed()
        compose.onNodeWithText("Output from b").assertIsDisplayed()
        compose.runOnIdle { state = state.copy(threads = listOf(root, first.copy(updatedAt = 40), nested, other)) }
        compose.onNodeWithTag("agent-timeline/b").assertIsDisplayed()
        compose.onNodeWithContentDescription(app.getString(R.string.agent_conversations)).performClick()
        compose.onNodeWithText("Other server").assertDoesNotExist()
        compose.onNodeWithText("Builder").performClick()
        compose.onNodeWithTag("agent-timeline/a").assertIsDisplayed()
        pages.performTouchInput { swipeRight() }
        compose.onNodeWithText("Main draft").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, reveals) }
    }
}
