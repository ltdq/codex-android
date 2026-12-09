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
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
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
import com.cy.codex.ui.component.NAVIGATION_LOGO_BRAND_TAG
import com.cy.codex.ui.component.NAVIGATION_LOGO_SIDEBAR_TAG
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

    @Test
    fun hoveringCollapsedWideRailOpensAnActionableSettingsMenu() {
        mount(DpSize(1000.dp, 720.dp))
        railButton(R.string.nav_collapse_sessions).performClick()
        selectSettingsByHover()
    }

    @Test
    fun hoveringTemporaryCompactRailOpensAnActionableSettingsMenu() {
        mount(DpSize(360.dp, 700.dp))
        compose.mainClock.advanceTimeBy(4_000)
        railButton(R.string.nav_settings).assertDoesNotExist()
        compose.onNodeWithTag("shell-body").performTouchInput { swipeRight() }
        selectSettingsByHover()
    }

    private fun selectSettingsByHover() {
        val menu = compose.onNodeWithTag("settings-menu")
        menu.assertDoesNotExist()
        railButton(R.string.nav_settings).performMouseInput { moveTo(center) }
        menu.assertIsDisplayed()
        val system = compose.onNodeWithTag("settings-System")
        system.performMouseInput { moveTo(center) }
        compose.mainClock.advanceTimeBy(4_000)
        system.assertIsDisplayed()
        system.performMouseInput {
            press()
            release()
        }
        text(R.string.notification_settings).assertIsDisplayed()
    }

    @Test
    fun collapsingTheDockExpandsConversationControlsAndPreservesReadingWidth() {
        val state =
            ClientState(
                activeServerId = "server",
                selectedThreadId = "main",
                connection = ConnectionStatus.CONNECTED,
                items = listOf(ConversationItem("example", "turn", "agentMessage", "A line of text")),
            )
        mount(DpSize(920.dp, 700.dp)) { MainScreen(state, it) }

        fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val viewport = bounds("shell-body")
        val dock = bounds("navigation_docked_surface")
        val railBottom = bounds("navigation_rail_surface").bottom
        assertEquals(railBottom, dock.bottom, 1f)
        assertEquals(dock.bottom, bounds("conversation-composer-card").bottom, 1f)
        val row = bounds("conversation-entry/example")
        val input = bounds("conversation-composer-area")
        val header = bounds("conversation-header")
        assertTrue(row.left >= dock.right && header.left >= dock.right && input.left >= dock.right)
        assertEquals(viewport.left, bounds("edge-blur-left").left, 1f)
        assertEquals(viewport.right, bounds("edge-blur-right").right, 1f)

        railButton(R.string.nav_collapse_sessions).performClick()
        compose.onNodeWithTag("navigation_docked_surface").assertDoesNotExist()
        assertEquals(viewport, bounds("shell-body"))
        assertEquals(railBottom, bounds("conversation-composer-card").bottom, 1f)
        val expandedInput = bounds("conversation-composer-area")
        val expandedHeader = bounds("conversation-header")
        val centeredRow = bounds("conversation-entry/example")
        assertTrue(expandedInput.left < input.left && expandedHeader.left < header.left)
        assertEquals(input.right, expandedInput.right, 1f)
        assertEquals(header.right, expandedHeader.right, 1f)
        assertEquals(row.width, centeredRow.width, 1f)
        assertTrue(centeredRow.center.x < row.center.x)
        assertEquals(expandedInput.center.x, centeredRow.center.x, 1f)
        railButton(R.string.nav_expand_sessions).performClick()
        assertEquals(bounds("navigation_docked_surface").bottom, bounds("conversation-composer-card").bottom, 1f)
        assertEquals(row, bounds("conversation-entry/example"))
        assertEquals(input, bounds("conversation-composer-area"))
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
        val card = compose.onNodeWithTag("conversation-composer-card")
        assertEquals(listBounds.bottom, card.fetchSemanticsNode().boundsInRoot.bottom, 1f)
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
        val cardBottomAboveKeyboard = listBounds.bottom - (keyboardHeight - navigationBar.bottom)
        assertEquals(cardBottomAboveKeyboard, card.fetchSemanticsNode().boundsInRoot.bottom, 1f)
        compose.runOnIdle { keyboardHeight = 0 }
        compose.waitForIdle()
        assertEquals(listBounds.bottom, card.fetchSemanticsNode().boundsInRoot.bottom, 1f)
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
        compose.onNodeWithTag(NAVIGATION_LOGO_BRAND_TAG).assertIsDisplayed()
        railButton(R.string.nav_pin).performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag(NAVIGATION_LOGO_SIDEBAR_TAG).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(700)
        compose.onNodeWithTag(NAVIGATION_LOGO_BRAND_TAG).assertIsDisplayed()
        railButton(R.string.nav_settings).performClick()
        compose.onNodeWithTag("settings-System").performClick()
        compose.onNodeWithTag("settings-menu").assertDoesNotExist()
        text(R.string.notification_settings).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(5_000)
        railButton(R.string.nav_unpin).performClick()
        compose.mainClock.advanceTimeBy(2_000)
        railButton(R.string.nav_settings).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(1_500)
        railButton(R.string.nav_settings).assertDoesNotExist()
        assertEquals(initial, body.fetchSemanticsNode().boundsInRoot)
    }

    @Test
    fun projectsShowTheirOwnServerAndStaySelectableDuringStartup() {
        val servers =
            listOf("Build", "Laptop", "Lab").map {
                RemoteServer(it, it, SshProfile(host = it, username = "tester"))
            }
        val projects = servers.map { ProjectWorkspace(it.id, it.id, "Android", "/android") }
        val threads =
            servers.map { ThreadSummary("main", "Review", "", "/android", "", it.id, updatedAt = 20) } +
                List(16) { ThreadSummary("older-$it", "Older chat $it", "", "/android", "", "Lab", updatedAt = it.toLong()) }
        val state =
            ClientState(
                servers = servers,
                activeServerId = "Build",
                projects = projects,
                threads = threads,
                connection = ConnectionStatus.CONNECTED,
                backgroundConnections = mapOf("Laptop" to ConnectionStatus.CONNECTING),
                busy = true,
                restoring = true,
            )
        var selectedProject: String? = null
        mount(DpSize(1000.dp, 900.dp)) { delegate ->
            MainScreen(
                state,
                object : ClientActions by delegate {
                    override fun selectProjectThread(
                        projectId: String,
                        threadId: String,
                    ) {
                        selectedProject = projectId
                    }
                },
            )
        }
        for ((server, status) in listOf(
            "Build" to R.string.connection_connected,
            "Laptop" to R.string.connection_connecting,
            "Lab" to R.string.connection_disconnected,
        )) {
            compose.onNode(hasText(server) and hasContentDescription(instrumentation.targetContext.getString(status))).assertIsDisplayed()
        }
        compose.onNodeWithTag("project-chat/Lab/main").performClick()
        assertEquals("Lab", selectedProject)

        val menu = compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("workspace-menu")))
        menu.performScrollToKey("recent:Lab/main")
        compose
            .onNodeWithTag("recent-chat/Lab/main")
            .assert(
                hasText("Android · Lab") and
                    hasContentDescription(instrumentation.targetContext.getString(R.string.connection_disconnected)),
            )
        val last = threads.minBy { it.updatedAt }
        menu.performScrollToKey("recent:${last.serverId}/${last.id}")
        val lastRow = compose.onNodeWithTag("recent-chat/${last.serverId}/${last.id}").fetchSemanticsNode().boundsInRoot
        val card = compose.onNodeWithTag("navigation_docked_surface").fetchSemanticsNode().boundsInRoot
        assertEquals(card.bottom, lastRow.bottom, 1f)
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

    @Test
    fun projectLongPressAndRecentRightClickManageTheTargetThreadWithoutOpeningIt() {
        val servers = listOf("Studio", "Build").map { RemoteServer(it, it, SshProfile(it, username = "test")) }
        val projects = servers.map { ProjectWorkspace(it.id, it.id, "Android", "/work") }
        val current = ThreadSummary("shared-id", "Current conversation", "", "/work", "idle", "Studio")
        val target = current.copy(serverId = "Build", title = "Build conversation")
        val draft = "Keep this message"
        var selections = 0
        var state by mutableStateOf(
            ClientState(
                servers = servers,
                projects = projects,
                activeServerId = current.serverId,
                selectedProjectId = current.serverId,
                selectedThreadId = current.id,
                threads = listOf(current, target),
                connection = ConnectionStatus.CONNECTED,
                backgroundConnections = mapOf(target.serverId to ConnectionStatus.CONNECTED),
                draft = draft,
            ),
        )
        mount(DpSize(1000.dp, 720.dp)) { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun selectProjectThread(
                        projectId: String,
                        threadId: String,
                    ) {
                        selections++
                    }

                    override fun renameThread(
                        serverId: String,
                        threadId: String,
                        name: String,
                    ) {
                        state =
                            state.copy(
                                threads =
                                    state.threads.map {
                                        if (it.serverId == serverId && it.id == threadId) it.copy(title = name) else it
                                    },
                            )
                    }

                    override fun archiveThread(
                        serverId: String,
                        threadId: String,
                    ) {
                        state = state.copy(threads = state.threads.filterNot { it.serverId == serverId && it.id == threadId })
                    }
                }
            MainScreen(state, actions)
        }

        fun action(label: Int) = compose.onNode(hasClickAction() and hasText(instrumentation.targetContext.getString(label)))
        val row = compose.onNodeWithTag("project-chat/${target.serverId}/${target.id}")
        row.performTouchInput { longClick() }
        action(R.string.conversation_rename).performClick()
        val newTitle = "Build release notes"
        compose.onNode(hasSetTextAction() and hasText(target.title)).performTextReplacement(newTitle)
        action(R.string.conversation_save_name).performClick()
        row.assert(hasText(newTitle))
        assertEquals(current, state.threads.single { it.serverId == current.serverId })

        railButton(R.string.nav_collapse_sessions).performClick()
        railButton(R.string.nav_threads).performMouseInput { moveTo(center) }
        val menu = compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("workspace-menu")))
        menu.performScrollToKey("recent:${target.serverId}/${target.id}")
        compose.onNodeWithTag("recent-chat/${target.serverId}/${target.id}").performMouseInput { rightClick() }
        action(R.string.conversation_archive).performMouseInput { moveTo(center) }
        compose.mainClock.advanceTimeBy(1_000)
        action(R.string.conversation_archive).performClick()
        val prompt = compose.onNodeWithText(instrumentation.targetContext.getString(R.string.conversation_archive_prompt, newTitle))
        prompt.performMouseInput { moveTo(center) }
        compose.mainClock.advanceTimeBy(1_000)
        prompt.assertIsDisplayed()
        action(R.string.conversation_archive).performClick()
        compose.waitForIdle()
        assertEquals(listOf(current), state.threads)
        assertEquals(0, selections)
        compose.onNodeWithText(draft).assertIsDisplayed()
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
