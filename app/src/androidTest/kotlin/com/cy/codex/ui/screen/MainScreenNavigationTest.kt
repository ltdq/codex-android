package com.cy.codex.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ConversationItem
import com.cy.codex.state.ProjectWorkspace
import com.cy.codex.state.RemoteServer
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold

@RunWith(AndroidJUnit4::class)
class MainScreenNavigationTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val host = ForegroundComposeHost()

    @Test
    fun wideWindowKeepsSettingsMenuBesideSelectedPageAndReclaimsSpaceOnCollapse() {
        mount(DpSize(1000.dp, 720.dp))
        compose.onNodeWithTag("workspace-menu").assertIsDisplayed()
        railButton(R.string.nav_settings).performClick()
        compose.onNodeWithTag("workspace-menu").assertDoesNotExist()

        compose.onNodeWithTag("settings-System").performClick()
        text(R.string.notification_settings).assertIsDisplayed()
        text(R.string.server_add).assertDoesNotExist()
        compose.onNodeWithTag("settings-Connections").performClick()
        text(R.string.server_add).assertIsDisplayed()
        text(R.string.notification_settings).assertDoesNotExist()

        val menu = compose.onNodeWithTag("settings-menu").fetchSemanticsNode().boundsInRoot
        val body = compose.onNodeWithTag("shell-body")
        val before = body.fetchSemanticsNode().boundsInRoot
        assertTrue("Menu $menu overlaps body $before", before.left >= menu.right - 1f)
        railButton(R.string.nav_collapse_sessions).performClick()
        compose.onNodeWithTag("settings-menu").assertDoesNotExist()
        text(R.string.server_add).assertIsDisplayed()
        val after = body.fetchSemanticsNode().boundsInRoot
        assertTrue("Body did not gain menu space: $before -> $after", after.width >= before.width + menu.width - 1f)
    }

    @Test
    fun connectionEditorRestoresHostnameAfterSwitchingSettingsSections() {
        mount(DpSize(1000.dp, 720.dp))
        railButton(R.string.nav_settings).performClick()
        text(R.string.server_add).performClick()
        text(R.string.connection_host).performTextInput("build.example.test")

        compose.onNodeWithTag("settings-System").performClick()
        text(R.string.notification_settings).assertIsDisplayed()
        compose.onNodeWithTag("settings-Connections").performClick()
        compose.onNodeWithText("build.example.test").assertIsDisplayed()
    }

    @Test
    fun compactWindowClosesSecondaryMenuOnSelectionAndKeepsPrimaryNavigation() {
        mount(DpSize(360.dp, 700.dp))
        railButton(R.string.nav_settings).performClick()
        compose.onNodeWithTag("settings-menu").assertIsDisplayed()
        compose.onNodeWithTag("settings-System").performClick()
        compose.onNodeWithTag("settings-menu").assertDoesNotExist()
        text(R.string.notification_settings).assertIsDisplayed()
        text(R.string.network_settings).assertIsDisplayed()
        railButton(R.string.nav_settings).assertIsDisplayed()
        railButton(R.string.nav_threads).assertIsDisplayed()
        railButton(R.string.nav_expand_sessions).performClick()
        compose.onNodeWithTag("settings-System").assertIsDisplayed()
        compose.onNodeWithTag("settings-Connections").performClick()
        text(R.string.server_add).assertIsDisplayed()
    }

    @Test
    fun selectedChatControlsTimelineAndSurvivesSettingsVisit() {
        val server = RemoteServer("server", "Development", SshProfile(host = "localhost", username = "tester"))
        val project = ProjectWorkspace("project", server.id, "Android", "/workspace/android")
        val first = ThreadSummary("first", "Review layout", "", project.cwd, "idle", server.id)
        val second = first.copy(id = "second", title = "Run tests")

        fun messages(id: String) = listOf(ConversationItem(id, "turn", "agentMessage", "Reply for $id"))
        var state by mutableStateOf(
            ClientState(
                servers = listOf(server),
                activeServerId = server.id,
                projects = listOf(project),
                selectedProjectId = project.id,
                connection = ConnectionStatus.CONNECTED,
                threads = listOf(first, second),
                selectedThreadId = first.id,
                items = messages(first.id),
            ),
        )
        mount(DpSize(1000.dp, 720.dp)) { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun selectProjectThread(
                        projectId: String,
                        threadId: String,
                    ) {
                        assertEquals(project.id, projectId)
                        state = state.copy(selectedThreadId = threadId, items = messages(threadId))
                    }
                }
            MainScreen(state, actions)
        }

        fun row(thread: ThreadSummary) = compose.onNodeWithTag("project-chat/${thread.serverId}/${thread.id}")
        row(first).assertIsSelected()
        compose.onNodeWithTag("conversation-entry/first").assertIsDisplayed()
        row(second).performClick()
        row(first).assertIsNotSelected()
        row(second).assertIsSelected()
        compose.onNodeWithTag("conversation-entry/second").assertIsDisplayed()
        compose.onNodeWithTag("conversation-entry/first").assertDoesNotExist()

        railButton(R.string.nav_settings).performClick()
        compose.onNodeWithTag("settings-menu").assertIsDisplayed()
        compose.onNodeWithTag("conversation-timeline").assertDoesNotExist()
        railButton(R.string.nav_threads).performClick()
        row(second).assertIsSelected()
        compose.onNodeWithTag("conversation-entry/second").assertIsDisplayed()

        railButton(R.string.conversation_back).performClick()
        text(R.string.home_new_chat).assertIsDisplayed()
        row(second).assertIsNotSelected()
        row(first).assertIsNotSelected()
    }

    private fun railButton(label: Int) = compose.onNodeWithContentDescription(instrumentation.targetContext.getString(label))

    private fun text(label: Int) = compose.onNodeWithText(instrumentation.targetContext.getString(label))

    @OptIn(ExperimentalTestApi::class)
    private fun mount(
        size: DpSize,
        content: @Composable (ClientActions) -> Unit = { MainScreen(ClientState(), it) },
    ) {
        val app = instrumentation.targetContext.applicationContext as CodexApplication
        host.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                CodexTheme(dynamicColor = false) {
                    Scaffold { content(app.session) }
                }
            }
        }
    }
}
