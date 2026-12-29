package com.cy.codex.ui.screen

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.AgentHistoryPage
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ConversationItem
import com.cy.codex.state.ModelOption
import com.cy.codex.state.PlanStep
import com.cy.codex.state.ProjectWorkspace
import com.cy.codex.state.RemoteDirectory
import com.cy.codex.state.RemoteServer
import com.cy.codex.state.ThreadGoal
import com.cy.codex.state.ThreadSummary
import com.cy.codex.state.TurnPlan
import com.cy.codex.ui.ForegroundComposeHost
import com.cy.codex.ui.theme.CodexTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.basic.Scaffold
import java.io.File

@OptIn(ExperimentalTestApi::class)
class ConversationDesignCapture {
    @get:Rule val compose = createEmptyComposeRule()

    @get:Rule val host = ForegroundComposeHost()

    @Test
    fun richConversationOnPhone() {
        captureRichConversation(DpSize(400.dp, 820.dp), dark = true, name = "conversation-phone.png")
    }

    @Test
    fun richConversationOnTablet() {
        captureRichConversation(DpSize(1120.dp, 740.dp), dark = false, name = "conversation-rich.png")
    }

    private fun captureRichConversation(
        size: DpSize,
        dark: Boolean,
        name: String,
    ) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication
        val server = RemoteServer("studio", "Studio", SshProfile(host = "studio", username = ""))
        val project = ProjectWorkspace("vectors", server.id, "geometry", "/work/geometry")
        val thread = ThreadSummary("length", "计算向量长度", "", project.cwd, "idle", server.id)
        val answer =
            """
            ### 用勾股定理求长度

            向量 ${'$'}v = (3, 4)$ 的两个分量就是直角边的长度。

            $$
            \sqrt{3^2 + 4^2} = 5
            $$

            - 用 **hypot** 直接计算斜边长度。
            - 返回值是 `Double`，这里得到 `5.0`。

            ```kotlin
            import kotlin.math.hypot

            val length = hypot(3.0, 4.0)
            ```
            """.trimIndent()
        val state =
            ClientState(
                servers = listOf(server),
                projects = listOf(project),
                threads = listOf(thread),
                activeServerId = server.id,
                selectedProjectId = project.id,
                selectedThreadId = thread.id,
                connection = ConnectionStatus.CONNECTED,
                items =
                    listOf(
                        ConversationItem("question", "turn", "userMessage", "用 Kotlin 算一下向量 (3, 4) 的长度。"),
                        ConversationItem("answer", "turn", "agentMessage", answer),
                    ),
            )
        val actions =
            object : ClientActions by app.session {
                override fun selectProjectThread(
                    projectId: String,
                    threadId: String,
                ) {
                    assertEquals(project.id, projectId)
                    assertEquals(thread.id, threadId)
                }
            }
        host.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                CodexTheme(darkTheme = dark, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().testTag("design")) { Scaffold { MainScreen(state, actions) } }
                }
            }
        }
        val copy = app.getString(R.string.markdown_copy)
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(copy).fetchSemanticsNodes().isNotEmpty()
        }
        if (size.width < 600.dp) {
            compose.onNodeWithTag("workspace-menu").assertDoesNotExist()

            fun captureMotion(
                filename: String,
                action: () -> Unit,
            ) {
                compose.mainClock.autoAdvance = false
                try {
                    action()
                    compose.mainClock.advanceTimeByFrame()
                    compose.mainClock.advanceTimeBy(80)
                    val frame = compose.onNodeWithTag("design").captureToImage().asAndroidBitmap()
                    File(app.cacheDir, filename).outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
                } finally {
                    compose.mainClock.autoAdvance = true
                }
            }
            val openMenu = compose.onNodeWithContentDescription(app.getString(R.string.nav_expand_sessions))
            captureMotion("conversation-phone-open.png") { openMenu.performClick() }
            compose.onNodeWithTag("workspace-menu").assertIsDisplayed()
            val navigation = compose.onNodeWithTag("design").captureToImage().asAndroidBitmap()
            File(app.cacheDir, "conversation-phone-menu.png").outputStream().use { navigation.compress(Bitmap.CompressFormat.PNG, 100, it) }
            captureMotion("conversation-phone-close.png") {
                compose.onNodeWithTag("project-chat/${server.id}/${thread.id}").performClick()
            }
            compose.onNodeWithTag("workspace-menu").assertDoesNotExist()
            openMenu.performClick()
            compose.onNodeWithTag("workspace-menu").assertIsDisplayed()
            captureMotion("conversation-phone-recent.png") {
                compose.onNodeWithTag("recent-chat/${server.id}/${thread.id}").performClick()
            }
            compose.onNodeWithTag("workspace-menu").assertDoesNotExist()
            compose.onNodeWithText(thread.title).assertIsDisplayed()
        }
        compose.onNodeWithTag("conversation-timeline").performScrollToIndex(0)
        compose.onNodeWithContentDescription("5", substring = true, useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText(copy).assertIsDisplayed()
        val image = compose.onNodeWithTag("design").captureToImage().asAndroidBitmap()
        File(app.cacheDir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun directoryBrowser() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as CodexApplication
        val server = RemoteServer("studio", "Studio", SshProfile(host = "studio", username = ""))
        val state = ClientState(servers = listOf(server), activeServerId = server.id, connection = ConnectionStatus.CONNECTED)
        val actions =
            object : ClientActions by app.session {
                override suspend fun readDirectory(
                    serverId: String,
                    path: String?,
                ): RemoteDirectory =
                    RemoteDirectory("/home/cy", listOf(".config", "Desktop", "Documents", "Downloads", "Project", "Workspace"))
            }
        host.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(400.dp, 820.dp))) {
                CodexTheme(darkTheme = false, dynamicColor = false) {
                    Box(Modifier.fillMaxSize().testTag("design")) { Scaffold { MainScreen(state, actions) } }
                }
            }
        }
        compose.onNodeWithText(app.getString(R.string.workspace_add)).performClick()
        compose.onNodeWithTag("directory-browse").performClick()
        compose.onNodeWithTag("folder/Project").assertIsDisplayed()
        compose.onNodeWithTag("folder/.config").assertDoesNotExist()
        val image = compose.onNodeWithTag("design").captureToImage().asAndroidBitmap()
        File(app.cacheDir, "conversation-browser.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun capture() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as CodexApplication
        val servers = listOf("cy-builder", "WSL: Ubuntu", "studio").map { RemoteServer(it, it, SshProfile(host = it, username = "")) }
        val names = listOf("BLE-LOCATE", "codex-android", "hmwk")
        val projects = servers.mapIndexed { i, s -> ProjectWorkspace(names[i], s.id, names[i], "/work/${names[i]}") }
        val titles = listOf("检查蓝牙扫描结果", "调整会话布局", "整理实验记录")
        val threads =
            projects.mapIndexed { i, p -> ThreadSummary("chat-$i", titles[i], "", p.cwd, "idle", p.serverId, gitBranch = "main") } +
                listOf(
                    ThreadSummary("layout", "检查窄屏布局", "", projects[1].cwd, "completed", servers[1].id, parentThreadId = "chat-1"),
                    ThreadSummary("device", "验证平板交互", "", projects[1].cwd, "running", servers[1].id, parentThreadId = "chat-1"),
                )
        val conversation =
            listOf(
                "先看一下平板上的项目列表。" to "userMessage",
                "三个项目已分别关联到各自的服务器。" to "agentMessage",
                "BLE-LOCATE 的扫描结果在哪里？" to "userMessage",
                "在 cy-builder 上。展开 BLE-LOCATE，可以打开「检查蓝牙扫描结果」。" to "agentMessage",
                "我想在 Ubuntu 上接着调整会话布局。" to "userMessage",
                "这里是 codex-android 项目的会话。上次修改的是输入框和消息列表之间的间距。" to "agentMessage",
                "断线时还能编辑草稿吗？" to "userMessage",
                "可以。草稿按会话保存，恢复连接后可以继续发送。" to "agentMessage",
                "窄屏和平板的检查进展如何？" to "userMessage",
                "窄屏检查已完成，平板上的交互还在验证。可以从右上角直接进入对应的代理会话。" to "agentMessage",
            )
        val entries =
            conversation.mapIndexed { i, (text, kind) ->
                ConversationItem(i.toString(), "turn-$i", kind, text)
            } +
                listOf(
                    ConversationItem("search", "turn-35", "webSearch", "Android 多窗口布局"),
                    ConversationItem("edit", "turn-36", "fileChange", "已调整输入框", filePaths = listOf("ConversationScreen.kt")),
                )
        var state by mutableStateOf(
            ClientState(
                servers = servers,
                projects = projects,
                threads = threads,
                selectedProjectId = projects[1].id,
                activeServerId = servers[1].id,
                selectedThreadId = threads[1].id,
                items = entries,
                draft = "检查窄屏下模型菜单的位置，然后继续验证平板上的输入体验。",
                models =
                    listOf(
                        ModelOption("sol", "6.2 Sol", listOf("low", "medium", "high"), "medium", true),
                        ModelOption("astra", "6.2 Astra", listOf("high", "max", "ultra"), "high"),
                    ),
                selectedModel = "astra",
                selectedEffort = "ultra",
                goal = ThreadGoal("验证不同屏幕尺寸下的会话布局", "active", 12000, null, 740),
                plan = TurnPlan("last", null, listOf(PlanStep("检查窄屏布局", "completed"), PlanStep("验证平板交互", "inProgress"))),
                backgroundConnections = mapOf(servers[0].id to ConnectionStatus.CONNECTED, servers[2].id to ConnectionStatus.CONNECTING),
            ),
        )
        val agentReplies =
            mapOf(
                "layout" to
                    listOf(
                        "在窄屏上打开会话列表，再切回输入框。左上角的图标有没有恢复？",
                        "松开按钮约一秒后，左上角恢复为 Codex 标志。收起列表后，草稿仍留在原会话里。",
                        "把系统字体调大，再看一次列表底部。",
                        "最后一行可以完整滚入视野。服务器名较长时会截断，右侧的连接圆点仍然可见。",
                    ),
                "device" to
                    listOf(
                        "在平板上对比侧栏展开和收起时的正文。",
                        "展开时，正文从会话列表右侧开始。收起列表后，同一段消息移到中央，换行位置保持一致。",
                        "切换到子代理会话时，草稿和返回按钮分别在哪里？",
                        "拖动时输入框随手势向下收起，返回按钮留在左上角。滑回主会话，原来的草稿重新出现。",
                    ),
            )
        val actions =
            object : ClientActions by app.session {
                override fun selectModel(id: String) {
                    state = state.copy(selectedModel = id, selectedEffort = state.models.first { it.id == id }.defaultEffort)
                }

                override fun selectEffort(effort: String) {
                    state = state.copy(selectedEffort = effort)
                }

                override suspend fun readAgentHistory(
                    id: String,
                    cursor: String?,
                ): AgentHistoryPage {
                    val entries =
                        agentReplies.getValue(id).mapIndexed { index, text ->
                            ConversationItem("$id-$index", "$id-${index / 2}", if (index % 2 == 0) "userMessage" else "agentMessage", text)
                        }
                    return AgentHistoryPage(entries, null)
                }
            }
        host.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(1120.dp, 740.dp))) {
                CodexTheme(dynamicColor = false) {
                    Box(Modifier.fillMaxSize().testTag("design")) { Scaffold { MainScreen(state, actions) } }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("conversation-timeline").performTouchInput {
            swipeDown(startY = height * .3f, endY = height * .68f, durationMillis = 800)
        }
        compose.onNodeWithContentDescription(app.getString(R.string.conversation_latest)).assertIsDisplayed()

        fun save(name: String) {
            compose.waitForIdle()
            val image = compose.onNodeWithTag("design").captureToImage().asAndroidBitmap()
            File(app.cacheDir, name).outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        save("conversation-layout.png")
        compose.runOnIdle { state = state.copy(connection = ConnectionStatus.CONNECTED) }
        save("conversation-connected.png")
        val sidebar = compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("workspace-menu")))
        val last = threads[2]
        sidebar.performScrollToKey("recent:${last.serverId}/${last.id}")
        val row = compose.onNodeWithTag("recent-chat/${last.serverId}/${last.id}").fetchSemanticsNode()
        val card = compose.onNodeWithTag("navigation_docked_surface").fetchSemanticsNode().boundsInRoot
        assertEquals(row.size.height.toFloat(), row.boundsInRoot.height, 1f)
        val settings = compose.onNodeWithTag("sidebar-settings").fetchSemanticsNode().boundsInRoot
        assertEquals(settings.top, sidebar.fetchSemanticsNode().boundsInRoot.bottom, 1f)
        assertTrue(row.boundsInRoot.bottom <= settings.top)
        save("conversation-sidebar-end.png")
        sidebar.performScrollToIndex(0)
        compose.onNodeWithTag("composer-plan").performClick()
        save("conversation-plan.png")
        compose.onNodeWithTag("composer-goal").performClick()
        save("conversation-goal.png")
        compose.onNodeWithTag("composer-goal").performClick()
        val contextRow = compose.onNodeWithTag("project-chat/${servers[0].id}/${threads[0].id}")
        contextRow.performMouseInput { rightClick() }
        compose.onNodeWithText(app.getString(R.string.conversation_rename)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.conversation_archive)).assertIsDisplayed()
        save("conversation-context.png")
        pressBack()
        compose.onNodeWithText(app.getString(R.string.conversation_archive)).assertDoesNotExist()
        compose.onNodeWithText("6.2 Astra").performClick()
        val targetModel = compose.onNode(hasAnyAncestor(hasTestTag("model-menu")) and hasText("6.2 Astra"))
        targetModel.assertIsDisplayed()
        targetModel.assertIsSelected()
        save("conversation-models.png")
        targetModel.performClick()
        val effort = compose.onNode(hasAnyAncestor(hasTestTag("effort-menu")) and hasText(app.getString(R.string.effort_ultra)))
        effort.assertIsDisplayed()
        effort.assertIsSelected()
        save("conversation-efforts.png")
        effort.performClick()
        compose.waitForIdle()
        val switchAgent = compose.onNodeWithText(app.getString(R.string.agent_switch))
        compose.mainClock.autoAdvance = false
        val openingRowWidth =
            try {
                compose.onNodeWithContentDescription(app.getString(R.string.conversation_menu)).performClick()
                compose.mainClock.advanceTimeByFrame()
                compose.mainClock.advanceTimeBy(80)
                save("conversation-agent-menu-opening.png")
                switchAgent.fetchSemanticsNode().boundsInRoot.width
            } finally {
                compose.mainClock.autoAdvance = true
            }
        switchAgent.assertIsDisplayed()
        val expandedRowWidth = switchAgent.fetchSemanticsNode().boundsInRoot.width
        assertTrue(
            "Menu row width during opening: $openingRowWidth, expanded: $expandedRowWidth",
            openingRowWidth > 0 && openingRowWidth < expandedRowWidth - 1f,
        )
        save("conversation-summary.png")
        switchAgent.performClick()
        val mainChoice = compose.onNodeWithText(app.getString(R.string.agent_main))
        mainChoice.assertIsDisplayed().assertIsSelected()
        save("conversation-subagents.png")
        mainChoice.performClick()
        switchAgent.assertDoesNotExist()
        val screen = compose.onNodeWithTag("design")
        val timelineBefore = compose.onNodeWithTag("conversation-timeline").fetchSemanticsNode().boundsInRoot
        val frame = screen.fetchSemanticsNode().boundsInRoot
        assertEquals(frame.width, timelineBefore.width, 1f)
        assertEquals(frame.left, timelineBefore.left, 1f)
        screen.performTouchInput {
            down(Offset(width * .90f, centerY))
            moveTo(Offset(width * .83f, centerY))
            moveTo(Offset(width * .46f, centerY))
        }
        val title = hasAnyAncestor(hasTestTag("conversation-title"))
        compose.onNode(title and hasText("调整会话布局")).assertIsDisplayed()
        compose.onNode(title and hasText("验证平板交互")).assertDoesNotExist()
        val timelineDuring = compose.onNodeWithTag("conversation-timeline").fetchSemanticsNode()
        val neighbor = compose.onNodeWithTag("agent-timeline/device").fetchSemanticsNode()
        assertEquals(frame.width, neighbor.positionInRoot.x - timelineDuring.positionInRoot.x, 2f)
        assertEquals(card, compose.onNodeWithTag("navigation_docked_surface").fetchSemanticsNode().boundsInRoot)
        val movingRows = compose.onAllNodes(hasAnyAncestor(hasTestTag("conversation-timeline")) and hasText("平板", substring = true))
        assertTrue(
            "Expected the transcript to cross behind the dock",
            movingRows.fetchSemanticsNodes().any {
                it.boundsInRoot.overlaps(card)
            },
        )
        save("conversation-swipe.png")
        screen.performTouchInput {
            moveTo(Offset(width * .10f, centerY))
            up()
        }
        compose.onNodeWithTag("agent-timeline/device").assertIsDisplayed()
        compose.onNodeWithText(agentReplies.getValue("device").last()).assertIsDisplayed()
        compose.onNodeWithTag("conversation-composer-area").assertDoesNotExist()
        save("conversation-agent.png")
        compose.onNodeWithContentDescription(app.getString(R.string.agent_return_main)).performClick()
        val timeline = compose.onNodeWithTag("conversation-timeline")
        timeline.performScrollToIndex(0)
        timeline.performTouchInput { swipeDown() }
        val first = compose.onNodeWithTag("conversation-entry/0").fetchSemanticsNode()
        val clearTop =
            maxOf(
                compose
                    .onNodeWithTag("conversation-header")
                    .fetchSemanticsNode()
                    .boundsInRoot.bottom,
                compose
                    .onNodeWithTag("edge-blur-top")
                    .fetchSemanticsNode()
                    .boundsInRoot.bottom,
            )
        assertTrue("First message starts inside header or blur", first.positionInRoot.y >= clearTop - 1f)
        assertEquals(first.size.height.toFloat(), first.boundsInRoot.height, 1f)
        compose.onNodeWithText(conversation.first().first).assertIsDisplayed()
        save("conversation-top.png")
        compose.onNodeWithContentDescription(app.getString(R.string.nav_collapse_sessions)).performClick()
        compose.onNodeWithTag("workspace-menu").assertDoesNotExist()
        save("conversation-wide.png")
    }
}
