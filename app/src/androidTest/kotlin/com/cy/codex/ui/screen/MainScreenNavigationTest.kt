package com.cy.codex.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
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
import kotlinx.coroutines.awaitCancellation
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
    fun wideWindowCentersTheSameBodyWidthAndOverlaysTheCollapsedMenu() {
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
        assertEquals(before.width, after.width, 1f)
        assertTrue("Body did not move toward the center: $before -> $after", after.left < before.left)
        railButton(R.string.nav_settings).performClick()
        val preview = compose.onNodeWithTag("navigation_preview_surface").fetchSemanticsNode().boundsInRoot
        assertTrue("Preview $preview should overlap the body $after", preview.right > after.left)
        assertEquals(after, body.fetchSemanticsNode().boundsInRoot)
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

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun keyboardRaisesTheFocusedComposerAndKeepsBothSidebarsInPlace() {
        val statusBar = Insets.of(0, 64, 0, 0)
        val navigationBar = Insets.of(0, 0, 0, 48)
        var keyboardHeight by mutableIntStateOf(0)
        val state = ClientState(selectedThreadId = "main", activeServerId = "server", connection = ConnectionStatus.CONNECTED)
        mount(DpSize(1000.dp, 720.dp)) { actions ->
            val ime = WindowInsetsCompat.Type.ime()
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(WindowInsetsCompat.Type.statusBars(), statusBar)
                    .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars(), statusBar)
                    .setInsets(WindowInsetsCompat.Type.navigationBars(), navigationBar)
                    .setInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars(), navigationBar)
                    .setInsets(ime, Insets.of(0, 0, 0, keyboardHeight))
                    .setVisible(ime, keyboardHeight > 0)
                    .build()
            DeviceConfigurationOverride(DeviceConfigurationOverride.WindowInsets(insets)) {
                InterceptPlatformTextInput(interceptor = { _, _ -> awaitCancellation() }) {
                    MainScreen(state, actions)
                }
            }
        }
        val rail = railButton(R.string.nav_settings)
        val list = compose.onNodeWithTag("navigation_docked_surface")
        val editor = compose.onNodeWithContentDescription(instrumentation.targetContext.getString(R.string.conversation_draft))
        val railBounds = rail.fetchSemanticsNode().boundsInRoot
        val listBounds = list.fetchSemanticsNode().boundsInRoot
        val editorBounds = editor.fetchSemanticsNode().boundsInRoot
        val bottomBlur = compose.onNodeWithTag("edge-blur-bottom")
        val blurBounds = bottomBlur.fetchSemanticsNode().boundsInRoot
        val body = compose.onNodeWithTag("shell-body").fetchSemanticsNode().boundsInRoot
        assertTrue("Page must extend under the status bar", listBounds.top - body.top >= statusBar.top)
        assertTrue("Page must extend under the navigation bar", body.bottom - listBounds.bottom >= navigationBar.bottom)
        editor.performClick()
        compose.runOnIdle { keyboardHeight = 180 }
        compose.waitUntil(5_000) { editor.fetchSemanticsNode().boundsInRoot.bottom < editorBounds.bottom - 1f }
        assertEquals(railBounds, rail.fetchSemanticsNode().boundsInRoot)
        assertEquals(listBounds, list.fetchSemanticsNode().boundsInRoot)
        assertEquals(blurBounds, bottomBlur.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun compactMenuFloatsOverTheBodyAndPinControlsRetraction() {
        mount(DpSize(360.dp, 700.dp))
        val body = compose.onNodeWithTag("shell-body")
        val initial = body.fetchSemanticsNode().boundsInRoot
        railButton(R.string.nav_settings).performClick()
        val menu = compose.onNodeWithTag("settings-menu").fetchSemanticsNode().boundsInRoot
        assertTrue(initial.contains(menu.center))
        val rail = railButton(R.string.nav_settings).fetchSemanticsNode().boundsInRoot
        assertTrue(initial.contains(rail.center))
        assertEquals(initial, body.fetchSemanticsNode().boundsInRoot)
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithTag("settings-menu").assertIsDisplayed()
        railButton(R.string.nav_settings).performClick()
        compose.onNodeWithTag("settings-menu").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(5_000)
        railButton(R.string.nav_settings).assertDoesNotExist()
        body.performTouchInput { swipeRight() }
        railButton(R.string.nav_pin).performClick()
        compose.mainClock.advanceTimeBy(5_000)
        railButton(R.string.nav_settings).performClick()
        compose.onNodeWithTag("settings-System").performClick()
        compose.onNodeWithTag("settings-menu").assertDoesNotExist()
        text(R.string.notification_settings).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(5_000)
        railButton(R.string.nav_unpin).performClick()
        compose.mainClock.advanceTimeBy(5_000)
        railButton(R.string.nav_settings).assertDoesNotExist()
        assertEquals(initial, body.fetchSemanticsNode().boundsInRoot)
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
