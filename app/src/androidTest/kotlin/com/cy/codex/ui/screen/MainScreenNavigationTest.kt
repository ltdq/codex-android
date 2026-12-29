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
import androidx.compose.ui.test.performScrollTo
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
import com.cy.codex.state.SshAccount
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
    fun settingsShareOnePageAndKeepTheWorkspaceSidebar() {
        mount(DpSize(1000.dp, 720.dp))
        val menu = compose.onNodeWithTag("workspace-menu")
        menu.assertIsDisplayed()
        railButton(R.string.nav_settings).performClick()
        menu.assertIsDisplayed()
        text(R.string.notification_settings).assertIsDisplayed()
        text(R.string.server_add).assertIsDisplayed()
        val body = compose.onNodeWithTag("shell-body")
        val before = body.fetchSemanticsNode().boundsInRoot
        assertTrue(before.left >= menu.fetchSemanticsNode().boundsInRoot.right - 1f)
        railButton(R.string.nav_collapse_sessions).performClick()
        menu.assertDoesNotExist()
        val after = body.fetchSemanticsNode().boundsInRoot
        assertEquals(before.width, after.width, 1f)
        assertTrue(after.left < before.left)
        railButton(R.string.nav_expand_sessions).performClick()
        railButton(R.string.nav_settings).performClick()
        text(R.string.home_first_project).assertIsDisplayed()
    }

    @Test
    fun connectionEditorRestoresHostnameAfterSwitchingPages() {
        mount(DpSize(1000.dp, 720.dp))
        railButton(R.string.nav_settings).performClick()
        text(R.string.server_add).performClick()
        text(R.string.connection_host).performTextInput("build.example.test")
        railButton(R.string.nav_settings).performClick()
        text(R.string.home_first_project).assertIsDisplayed()
        railButton(R.string.nav_settings).performClick()
        compose.onNodeWithText("build.example.test").assertIsDisplayed()
    }

    @Test
    fun firstServerGoesDirectlyToTheEditorAndBackToHome() {
        mount(DpSize(380.dp, 760.dp))
        text(R.string.server_add).performClick()
        text(R.string.servers_description).assertDoesNotExist()
        text(R.string.connection_host).assertIsDisplayed()
        host.pressBack()
        text(R.string.home_first_project).assertIsDisplayed()
        railButton(R.string.nav_expand_sessions).performClick()
        text(R.string.thread_new).performClick()
        text(R.string.servers_description).assertDoesNotExist()
        text(R.string.connection_host).assertIsDisplayed()
    }

    @Test
    fun savingTheFirstServerContinuesToProjectSelectionAndAllowsRetryAfterAnError() {
        val account = SshAccount("builder", "Build account")
        var state by mutableStateOf(ClientState(sshAccounts = listOf(account)))
        var attempts = 0
        mount(DpSize(380.dp, 760.dp)) { delegate ->
            MainScreen(
                state,
                object : ClientActions by delegate {
                    override fun dismissError() {
                        state = state.copy(error = null)
                    }

                    override fun saveServer(
                        id: String?,
                        name: String,
                        profile: SshProfile,
                        password: String,
                        privateKey: ByteArray?,
                        passphrase: String,
                        accountId: String?,
                        accountLabel: String?,
                    ) {
                        assertEquals(account.id, accountId)
                        attempts++
                        state =
                            if (attempts == 1) {
                                state.copy(error = "Could not save server")
                            } else {
                                state.copy(
                                    servers = listOf(RemoteServer("new", name, profile, account.id)),
                                    serverSaveRevision = state.serverSaveRevision + 1,
                                )
                            }
                    }
                },
            )
        }
        text(R.string.server_add).performClick()
        text(R.string.server_name).performTextInput("Build")
        text(R.string.connection_host).performTextInput("build.example.test")
        text(R.string.server_save).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(null, state.error) }
        compose.onNodeWithText("Could not save server").assertDoesNotExist()
        text(R.string.server_save).performScrollTo().performClick()
        compose.onNodeWithTag("directory-browse").assertIsDisplayed()
        compose.onNodeWithText("Build").assertIsDisplayed()
        text(R.string.connection_host).assertDoesNotExist()
        assertEquals(2, attempts)
    }

    @Test
    fun rightSwipeRevealsOnePanelAndBackReturnsToItsButton() {
        mount(DpSize(360.dp, 700.dp))
        railButton(R.string.nav_expand_sessions).assertIsDisplayed()
        railButton(R.string.nav_settings).assertDoesNotExist()
        compose.onNodeWithTag("shell-body").performTouchInput { swipeRight() }
        compose.onNodeWithTag("workspace-menu").assertIsDisplayed()
        railButton(R.string.nav_settings).assertIsDisplayed()
        host.pressBack()
        compose.onNodeWithTag("workspace-menu").assertDoesNotExist()
        railButton(R.string.nav_expand_sessions).assertIsDisplayed()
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
        val railBottom = dock.bottom
        assertTrue(bounds("sidebar-settings").bottom <= dock.bottom)
        assertEquals(dock.bottom, bounds("conversation-composer-card").bottom, 1f)
        val row = bounds("conversation-entry/example")
        val input = bounds("conversation-composer-area")
        val header = bounds("conversation-header")
        assertTrue(row.left >= dock.right && header.left >= dock.right && input.left >= dock.right)
        assertEquals(viewport.left, bounds("edge-blur-left").left, 1f)
        assertEquals(viewport.right, bounds("edge-blur-right").right, 1f)

        railButton(R.string.nav_collapse_sessions).performClick()
        compose.onNodeWithTag("workspace-menu").assertDoesNotExist()
        val collapsed = bounds("navigation_docked_surface")
        assertEquals(collapsed.width, collapsed.height, 1f)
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
    fun keyboardRaisesTheFocusedComposerAndKeepsTheSidebarInPlace() {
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
        val raisedBand = bottomBlur.fetchSemanticsNode().boundsInRoot
        assertEquals(blurBounds.bottom, raisedBand.bottom, 1f)
        assertEquals(blurBounds.top - (keyboardHeight - navigationBar.bottom), raisedBand.top, 2f)
        val cardBottomAboveKeyboard = listBounds.bottom - (keyboardHeight - navigationBar.bottom)
        assertEquals(cardBottomAboveKeyboard, card.fetchSemanticsNode().boundsInRoot.bottom, 1f)
        compose.runOnIdle { keyboardHeight = 0 }
        compose.waitForIdle()
        assertEquals(listBounds.bottom, card.fetchSemanticsNode().boundsInRoot.bottom, 1f)
    }

    @Test
    fun compactMenuStaysUntilSelectionAndKeepsTheUnderlyingPageInPlace() {
        mount(DpSize(360.dp, 700.dp))
        val body = compose.onNodeWithTag("shell-body")
        val initial = body.fetchSemanticsNode().boundsInRoot
        railButton(R.string.nav_expand_sessions).performClick()
        val menu = compose.onNodeWithTag("workspace-menu").fetchSemanticsNode().boundsInRoot
        val rail = railButton(R.string.nav_settings).fetchSemanticsNode().boundsInRoot
        assertTrue(initial.contains(menu.center))
        assertTrue(initial.contains(rail.center))
        assertTrue(menu.contains(rail.center))
        compose.mainClock.advanceTimeBy(5_000)
        compose.onNodeWithTag("workspace-menu").assertIsDisplayed()
        railButton(R.string.nav_settings).performClick()
        compose.onNodeWithTag("workspace-menu").assertDoesNotExist()
        text(R.string.server_add).assertIsDisplayed()
        railButton(R.string.nav_expand_sessions).performClick()
        compose.onNodeWithTag("workspace-menu").assertIsDisplayed()
        railButton(R.string.nav_collapse_sessions).performClick()
        railButton(R.string.nav_settings).assertDoesNotExist()
        assertEquals(initial, body.fetchSemanticsNode().boundsInRoot)
        host.pressBack()
        text(R.string.home_first_project).assertIsDisplayed()
    }

    @Test
    fun compactThreadSelectionClosesNavigationWithoutMovingOrCoveringTheNewConversation() {
        val server = RemoteServer("server", "Work", SshProfile(host = "work", username = ""))
        val project = ProjectWorkspace("project", server.id, "Demo", "/work")
        val first = ThreadSummary("a", "One", "", project.cwd, "idle", server.id)
        val second = first.copy(id = "b", title = "Two")
        var state by mutableStateOf(
            ClientState(
                servers = listOf(server),
                projects = listOf(project),
                selectedProjectId = project.id,
                activeServerId = server.id,
                selectedThreadId = first.id,
                connection = ConnectionStatus.CONNECTED,
                threads = listOf(first, second),
                items = listOf(ConversationItem("first", "turn", "agentMessage", "First response")),
            ),
        )
        mount(DpSize(352.dp, 720.dp)) { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun selectProjectThread(
                        projectId: String,
                        threadId: String,
                    ) {
                        state =
                            state.copy(
                                selectedThreadId = threadId,
                                items = listOf(ConversationItem("next", "turn", "agentMessage", "Second response")),
                            )
                    }
                }
            MainScreen(state, actions)
        }
        val composer = compose.onNodeWithTag("conversation-composer-card")
        val start = composer.fetchSemanticsNode().boundsInRoot
        railButton(R.string.nav_expand_sessions).performClick()
        compose.onNodeWithTag("project-chat/server/b").performClick()
        compose.onNodeWithTag("workspace-menu").assertDoesNotExist()
        compose.onNodeWithTag("conversation-entry/next").assertIsDisplayed()
        compose.onNodeWithTag("conversation-entry/first").assertDoesNotExist()
        assertEquals(start, composer.fetchSemanticsNode().boundsInRoot)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun compactTransitionCanReverseAndResizeWithALongTitleAndDraft() {
        val app = instrumentation.targetContext.applicationContext as CodexApplication
        val server = RemoteServer("server", "Dev", SshProfile(host = "work", username = ""))
        val project = ProjectWorkspace("p", server.id, "Workspace", "/work")
        val title = "长标题里的不同元素需要在手机分屏和宽屏之间保持正确的显示位置".repeat(3)
        val thread = ThreadSummary("thread", title, "", project.cwd, "idle", server.id)
        val state =
            ClientState(
                servers = listOf(server),
                projects = listOf(project),
                threads = listOf(thread),
                activeServerId = server.id,
                selectedProjectId = project.id,
                selectedThreadId = thread.id,
                connection = ConnectionStatus.CONNECTED,
                draft = "Keep this draft",
                items = List(32) { ConversationItem("m$it", "turn", "agentMessage", "Message $it") },
            )
        var size by mutableStateOf(DpSize(360.dp, 720.dp))
        host.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                CodexTheme(dynamicColor = false) { Scaffold { MainScreen(state, app.session) } }
            }
        }
        val expand = railButton(R.string.nav_expand_sessions)
        val collapse = railButton(R.string.nav_collapse_sessions)
        val header = compose.onNodeWithTag("conversation-header")
        val start = header.fetchSemanticsNode().boundsInRoot
        compose.mainClock.autoAdvance = false
        try {
            expand.performClick()
            compose.mainClock.advanceTimeBy(80)
            collapse.performClick()
            compose.mainClock.advanceTimeBy(72)
            expand.performClick()
            compose.mainClock.advanceTimeBy(500)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithTag("project-chat/server/thread").assertIsSelected()
        compose.runOnIdle { size = DpSize(1024.dp, 720.dp) }
        compose.onNodeWithTag("navigation_docked_surface").assertIsDisplayed()
        compose.onNodeWithText("Keep this draft").assertIsDisplayed()
        compose.onNodeWithTag("conversation-entry/m31").assertIsDisplayed()
        compose.runOnIdle { size = DpSize(360.dp, 720.dp) }
        compose.onNodeWithTag("workspace-menu").assertDoesNotExist()
        assertEquals(start, header.fetchSemanticsNode().boundsInRoot)
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText("Keep this draft").assertIsDisplayed()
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

        val menu = compose.onNodeWithTag("sidebar-scroll")
        val settings = compose.onNodeWithTag("sidebar-settings")
        val new = compose.onNodeWithTag("sidebar-new")
        val bottom = settings.fetchSemanticsNode().boundsInRoot
        val top = new.fetchSemanticsNode().boundsInRoot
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
        assertEquals(bottom, settings.fetchSemanticsNode().boundsInRoot)
        assertEquals(top, new.fetchSemanticsNode().boundsInRoot)
        assertEquals(bottom.top, menu.fetchSemanticsNode().boundsInRoot.bottom, 1f)
        assertEquals(top.bottom, menu.fetchSemanticsNode().boundsInRoot.top, 1f)
        assertTrue(lastRow.bottom <= bottom.top)
        assertTrue(lastRow.height > 0f)
        val inset = lastRow.left - card.left
        assertTrue(inset > 0f)
        assertEquals(inset, card.right - lastRow.right, 1f)
        assertTrue(bottom.top - lastRow.bottom <= inset + 1f)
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
        compose.onNodeWithTag("workspace-menu").assertIsDisplayed()
        compose.onNodeWithTag("conversation-timeline").assertDoesNotExist()
        railButton(R.string.nav_settings).performClick()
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
        railButton(R.string.nav_expand_sessions).performClick()
        val menu = compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("workspace-menu")))
        menu.performScrollToKey("recent:${target.serverId}/${target.id}")
        val fixed = compose.onNodeWithTag("sidebar-settings").fetchSemanticsNode().boundsInRoot
        assertEquals(fixed.top, menu.fetchSemanticsNode().boundsInRoot.bottom, 1f)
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
