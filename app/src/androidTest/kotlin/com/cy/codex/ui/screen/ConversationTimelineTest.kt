package com.cy.codex.ui.screen

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.cy.codex.CodexApplication
import com.cy.codex.R
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ConversationItem
import com.cy.codex.state.InputOption
import com.cy.codex.state.InputQuestion
import com.cy.codex.state.ModelOption
import com.cy.codex.state.PendingApproval
import com.cy.codex.state.PlanStep
import com.cy.codex.state.RemoteServer
import com.cy.codex.state.ThreadGoal
import com.cy.codex.state.TurnPlan
import com.cy.codex.ui.theme.CodexTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults

@RunWith(AndroidJUnit4::class)
class ConversationTimelineTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private var host: ComponentActivity? = null

    @After
    fun closeHost() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { host?.finish() }
    }

    @Test
    fun shortConversationGrowsUpwardAboveComposer() {
        var entries by mutableStateOf(listOf(entry(0)))
        showTimeline { entries }
        awaitText("message 0")
        val first = assertAtReadingEdge(0)
        compose.runOnIdle { entries = entries + entry(1) }
        awaitText("message 1")
        assertAtReadingEdge(1)
        assertTrue(bounds("conversation-entry/0").top < first.top)
    }

    @Test
    fun longConversationFollowsStreamingUntilReaderScrollsToHistory() {
        var entries by mutableStateOf(List(32, ::entry))
        showTimeline { entries }
        awaitText("message 31")
        assertAtReadingEdge(31)
        compose.runOnIdle {
            entries = entries.dropLast(1) + entries.last().copy(text = List(30) { "stream row $it" }.joinToString("\n"))
        }
        awaitText("stream row 29", substring = true)
        assertAtReadingEdge(31)
        val timeline = compose.onNodeWithTag("conversation-timeline")
        repeat(3) { timeline.performTouchInput { swipeDown(startY = height * 0.30f, endY = height * 0.70f) } }
        compose.waitForIdle()
        val viewport = bounds("conversation-timeline")
        val anchor =
            (0..30).first { index ->
                compose.onAllNodesWithTag("conversation-entry/$index").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.let {
                    it.height > 0 && it.top > viewport.top && it.bottom < viewport.bottom
                } == true
            }
        val before = bounds("conversation-entry/$anchor").top
        compose.runOnIdle { entries = entries + entry(32) }
        compose.waitForIdle()
        val after = bounds("conversation-entry/$anchor").top
        Log.i("TimelineTest", "history item $anchor top before=$before after=$after")
        assertEquals(before, after, 1f)
        timeline.performScrollToIndex(0)
        timeline.performTouchInput { swipeDown() }
        val oldest = compose.onNodeWithTag("conversation-entry/0").fetchSemanticsNode()
        val clearTop = maxOf(bounds("conversation-header").bottom, bounds("edge-blur-top").bottom)
        assertEquals(clearTop + with(compose.density) { 8.dp.roundToPx() }, oldest.positionInRoot.y, 2f)
        assertEquals(oldest.size.height.toFloat(), oldest.boundsInRoot.height, 1f)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val latest = compose.onNodeWithContentDescription(context.getString(R.string.conversation_latest))
        val arrow = latest.fetchSemanticsNode().boundsInRoot
        val composer = bounds("conversation-composer-area")
        assertEquals(composer.center.x, arrow.center.x, 1f)
        assertTrue(arrow.bottom < composer.top)
        latest.performClick()
        assertAtReadingEdge(32)
        latest.assertDoesNotExist()
    }

    @Test
    fun draggingToHistoryLoadsOnePageAndKeepsTheVisibleMessageInPlace() {
        var entries by mutableStateOf(List(30, ::entry))
        var requests = 0
        showContent { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun loadOlder() {
                        requests++
                    }
                }
            Conversation(
                ClientState(
                    connection = ConnectionStatus.CONNECTED,
                    selectedThreadId = "thread",
                    activeServerId = "server",
                    items = entries,
                    hasOlder = true,
                ),
                actions,
                onBack = {},
            )
        }
        awaitText("message 29")
        val timeline = compose.onNodeWithTag("conversation-timeline")
        timeline.performScrollToIndex(0)
        compose.onNodeWithTag("conversation-entry/0").assertExists()
        compose.runOnIdle { assertEquals(0, requests) }
        timeline.performTouchInput { swipeDown(startY = height * .25f, endY = height * .50f, durationMillis = 400) }
        compose.runOnIdle { assertEquals(1, requests) }
        val original = bounds("conversation-entry/0")
        compose.runOnIdle { entries = List(10) { entry(it - 10).copy(text = "**Older message** $it") } + entries }
        compose.waitForIdle()
        assertEquals(original.top, bounds("conversation-entry/0").top, 1f)
        compose.runOnIdle { assertEquals(1, requests) }
        timeline.performScrollToIndex(0)
        timeline.performTouchInput { swipeDown() }
        compose.runOnIdle { assertEquals(2, requests) }
    }

    @Test
    fun disconnectedConversationOffersItsServerAboveDraft() {
        val server = RemoteServer("offline", "Studio", SshProfile(host = "localhost", username = "tester"))
        var connection by mutableStateOf(ConnectionStatus.DISCONNECTED)
        showContent { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun connectServer(id: String) {
                        assertEquals(server.id, id)
                        connection = ConnectionStatus.CONNECTING
                    }
                }
            Conversation(
                ClientState(servers = listOf(server), activeServerId = server.id, selectedThreadId = "thread", connection = connection),
                actions,
                onBack = {},
            )
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reconnect = compose.onNodeWithText(context.getString(R.string.home_reconnect, server.name))
        val card = reconnect.fetchSemanticsNode().boundsInRoot
        val draft = compose.onNodeWithContentDescription(context.getString(R.string.conversation_draft)).fetchSemanticsNode().boundsInRoot
        val composer = bounds("conversation-composer-area")
        assertEquals(composer.center.x, card.center.x, 1f)
        assertTrue(card.top >= composer.top && card.bottom < draft.top)
        reconnect.performClick()
        reconnect.assertDoesNotExist()
    }

    @Test
    fun draftStaysEditableAndSendWaitsForTheSelectedThread() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state by mutableStateOf(
            ClientState(activeServerId = "server", selectedThreadId = "thread", connection = ConnectionStatus.CONNECTED, busy = true),
        )
        showContent { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun updateDraft(
                        serverId: String,
                        threadId: String,
                        text: String,
                    ) {
                        state = state.copy(draft = text)
                    }

                    override fun selectThread(id: String) {
                        assertEquals("thread", id)
                        state = state.copy(resumeFailed = false, items = listOf(entry(1)))
                    }
                }
            Conversation(state, actions, onBack = {})
        }
        val retry = compose.onNodeWithText(context.getString(R.string.thread_resume_retry))
        val send = compose.onNodeWithContentDescription(context.getString(R.string.conversation_send))
        val draft = compose.onNodeWithContentDescription(context.getString(R.string.conversation_draft))
        draft.performTextInput("Waiting for history")
        send.assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.thread_empty_conversation)).assertDoesNotExist()
        compose.runOnIdle { state = state.copy(busy = false, resumeFailed = true) }
        send.assertIsNotEnabled()
        retry.performClick()
        retry.assertDoesNotExist()
        awaitText("message 1")
        draft.assert(hasText("Waiting for history"))
        send.assertIsEnabled()
    }

    @Test
    fun composerRetainsItsTouchTargetWhenSwitchingBetweenSendAndInterrupt() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state by mutableStateOf(
            ClientState(activeServerId = "server", selectedThreadId = "thread", connection = ConnectionStatus.CONNECTED),
        )
        var interrupted = false
        showContent { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun sendDraft(
                        serverId: String,
                        threadId: String,
                    ) {
                        state = state.copy(draft = "", activeTurnId = "active")
                    }

                    override fun interrupt() {
                        interrupted = true
                        state = state.copy(activeTurnId = null)
                    }
                }
            Conversation(state, actions, onBack = {})
        }
        val send = compose.onNodeWithContentDescription(context.getString(R.string.conversation_send))
        val stop = compose.onNodeWithContentDescription(context.getString(R.string.conversation_interrupt))
        send.assertIsNotEnabled()
        val target = send.fetchSemanticsNode().boundsInRoot
        assertEquals(with(compose.density) { 48.dp.toPx() }, target.width, 1f)
        compose.runOnIdle { state = state.copy(draft = "Run checks") }
        send.performClick()
        assertEquals(target, stop.fetchSemanticsNode().boundsInRoot)
        stop.performClick()
        send.assertIsNotEnabled()
        assertTrue(interrupted)
    }

    @Test
    fun shortWindowKeepsDraftAndSendBelowTimeline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var sent = false
        var selectedEffort: String? = null
        showContent { delegate ->
            val state =
                ClientState(
                    connection = ConnectionStatus.CONNECTED,
                    selectedThreadId = "thread",
                    activeServerId = "server",
                    draft = "hello",
                    planMode = true,
                    models = listOf(ModelOption("fixture", "Fixture", listOf("high"), "high", true)),
                    items = listOf(entry(0)),
                )
            val actions =
                object : ClientActions by delegate {
                    override fun selectEffort(effort: String) {
                        selectedEffort = effort
                    }

                    override fun sendDraft(
                        serverId: String,
                        threadId: String,
                    ) {
                        sent = serverId == "server" && threadId == "thread"
                    }
                }
            Box(Modifier.height(240.dp)) {
                Conversation(state, actions, onBack = {})
            }
        }
        assertAtReadingEdge(0)
        assertNoComposerModeSwitch()
        compose.onNode(hasSetTextAction()).assert(hasText("hello"))
        compose.onNodeWithContentDescription(context.getString(R.string.conversation_model_settings)).performClick()
        menuItem("model-menu", "Fixture").performClick()
        menuItem("effort-menu", context.getString(R.string.effort_high)).performClick()
        compose.onNodeWithContentDescription(context.getString(R.string.conversation_send)).performClick()
        compose.runOnIdle {
            assertEquals("high", selectedEffort)
            assertTrue(sent)
        }
    }

    @Test
    fun veryShortWindowLimitsEachFadeToHalfItsHeight() {
        showContent { actions ->
            Box(Modifier.height(80.dp)) {
                Conversation(ClientState(selectedThreadId = "thread"), actions, onBack = {})
            }
        }
        val viewport = bounds("conversation-timeline")
        val header = bounds("conversation-header")
        val overhang = with(compose.density) { GlassTopAppBarDefaults.ProgressiveBlurOverhang.toPx() }
        assertTrue(header.bottom - viewport.top + overhang > viewport.height / 2f)
        assertEquals(viewport.center.y, bounds("edge-blur-top").bottom, 1f)
        assertEquals(viewport.center.y, bounds("edge-blur-bottom").top, 1f)
    }

    @Test
    fun progressAboveDraftFollowsTheConversationAndCanExpand() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val goal = ThreadGoal("Ship the patch", "paused", 20, 100, 70)
        val plan =
            TurnPlan(
                "turn",
                "Verify on device",
                listOf(PlanStep("Read the layout", "completed"), PlanStep("Run checks", "inProgress"), PlanStep("Publish", "pending")),
                markdown = "Release notes",
            )
        var state by mutableStateOf(ClientState(activeServerId = "host", selectedThreadId = "first", plan = plan))
        showContent { Conversation(state, it, onBack = {}) }

        val goalRow = compose.onNodeWithTag("composer-goal")
        val planRow = compose.onNodeWithTag("composer-plan")
        val goalDetails = compose.onNodeWithTag("composer-goal-details")
        val planDetails = compose.onNodeWithTag("composer-plan-details")
        val rowHeight = with(compose.density) { 48.dp.toPx() }
        val inset = with(compose.density) { 12.dp.toPx() }

        goalRow.assertDoesNotExist()
        planRow.assert(hasText("Run checks")).assert(hasText("1/3"))
        assertEquals(rowHeight, bounds("composer-plan").height, 1f)
        assertEquals(bounds("conversation-composer-card").top, bounds("composer-plan").bottom, 1f)
        compose.runOnIdle { state = state.copy(goal = goal) }
        goalRow.assert(hasText(goal.objective)).assert(hasText(context.getString(R.string.goal_paused)))
        assertEquals(rowHeight, bounds("composer-goal").height, 1f)
        assertEquals(bounds("composer-plan").top, bounds("composer-goal").bottom, with(compose.density) { 1.dp.toPx() })
        assertEquals(bounds("composer-plan").left, bounds("composer-goal").left, 1f)
        assertEquals(bounds("composer-plan").right, bounds("composer-goal").right, 1f)
        assertEquals(inset, bounds("composer-plan").left - bounds("conversation-composer-card").left, 1f)

        planRow.performClick()
        goalDetails.assertDoesNotExist()
        planDetails.assertExists()
        compose.onNodeWithText("Verify on device").assertExists()
        plan.steps.forEach { compose.onNodeWithText(it.step).assertExists() }
        awaitText("Release notes")
        assertTrue(bounds("composer-plan-details").bottom <= bounds("conversation-composer-card").top)
        goalRow.performClick()
        planDetails.assertDoesNotExist()
        goalDetails.assertExists()
        compose.onNodeWithText(goal.objective).assertExists()
        compose.onNodeWithText(context.getString(R.string.goal_tokens, 20L, 100L)).assertExists()
        assertTrue(bounds("composer-goal-details").bottom <= bounds("composer-plan").top)
        goalRow.performClick()
        goalDetails.assertDoesNotExist()

        goalRow.performClick()
        compose.runOnIdle { state = state.copy(selectedThreadId = "second") }
        goalDetails.assertDoesNotExist()
        compose.runOnIdle { state = state.copy(plan = null) }
        planRow.assertDoesNotExist()
        assertEquals(bounds("conversation-composer-card").top, bounds("composer-goal").bottom, 1f)
        assertEquals(inset, bounds("composer-goal").left - bounds("conversation-composer-card").left, 1f)
        goalRow.performClick()
        compose.onNodeWithText(context.getString(R.string.goal_tokens, 20L, 100L)).assertExists()
        compose.runOnIdle { state = state.copy(goal = null) }
        goalRow.assertDoesNotExist()
        goalDetails.assertDoesNotExist()
    }

    @Test
    fun composerUsesSelectedModelsReasoningLevels() {
        val first = ModelOption("first", "First", listOf("low"), "low", true)
        val second = ModelOption("second", "Second", listOf("high", "max"), "high")
        val fixed = ModelOption("fixed", "Fixed")
        var state by mutableStateOf(
            ClientState(
                activeServerId = "server",
                selectedThreadId = "thread",
                connection = ConnectionStatus.CONNECTED,
                models = listOf(first, second, fixed),
                planMode = true,
                selectedModel = first.id,
                selectedEffort = "low",
            ),
        )
        showContent { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun selectModel(id: String) {
                        state = state.copy(selectedModel = id, selectedEffort = null)
                    }

                    override fun selectEffort(effort: String) {
                        state = state.copy(selectedEffort = effort)
                    }
                }
            Conversation(state, actions, onBack = {})
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val low = context.getString(R.string.effort_low)
        val high = context.getString(R.string.effort_high)
        val max = context.getString(R.string.effort_max)
        assertNoComposerModeSwitch()
        compose.onNodeWithText(first.label).performClick()
        menuItem("model-menu", first.label).assert(hasText(low))
        menuItem("model-menu", max).assertDoesNotExist()
        menuItem("model-menu", second.label).performClick()
        menuItem("effort-menu", low).assertDoesNotExist()
        menuItem("effort-menu", high).assertExists()
        menuItem("effort-menu", max).assertExists()
        menuItem("effort-menu", context.getString(R.string.conversation_pick_effort)).performClick()
        compose.runOnIdle {
            assertEquals(first.id, state.selectedModel)
            assertEquals("low", state.selectedEffort)
        }
        menuItem("model-menu", first.label).performClick()
        menuItem("effort-menu", low).assertExists()
        menuItem("effort-menu", max).assertDoesNotExist()
        menuItem("effort-menu", context.getString(R.string.conversation_pick_effort)).performClick()
        menuItem("model-menu", second.label).performClick()
        menuItem("effort-menu", max).performClick()
        compose.runOnIdle {
            assertEquals(second.id, state.selectedModel)
            assertEquals("max", state.selectedEffort)
        }
        compose.onNodeWithTag("effort-menu").assertDoesNotExist()
        compose.onNodeWithText(second.label).performClick()
        menuItem("model-menu", fixed.label).performClick()
        compose.onNodeWithTag("effort-menu").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(fixed.id, state.selectedModel)
            assertEquals(null, state.selectedEffort)
        }
    }

    private fun assertNoComposerModeSwitch() {
        val composer = hasAnyAncestor(hasTestTag("conversation-composer-area"))
        compose.onNode(composer and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertDoesNotExist()
    }

    private fun menuItem(
        menuTag: String,
        label: String,
    ) = compose.onNode(hasAnyAncestor(hasTestTag(menuTag)) and hasText(label))

    @Test
    fun questionWithOtherOptionSubmitsTypedAnswer() {
        val request =
            PendingApproval(
                "request",
                "thread",
                "item/tool/requestUserInput",
                "",
                "",
                questions =
                    listOf(
                        InputQuestion("q", "Answer", "Which option?", listOf(InputOption("First option", "")), allowsOther = true),
                    ),
            )
        val state = ClientState(selectedThreadId = "thread", connection = ConnectionStatus.CONNECTED, approvals = listOf(request))
        var submitted: Map<String, String>? = null
        showContent { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun answer(
                        id: String,
                        answers: Map<String, String>,
                    ) {
                        assertEquals(request.id, id)
                        submitted = answers
                    }
                }
            ApprovalPanel(state, actions)
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText("First option").performClick()
        compose.onNodeWithText(context.getString(R.string.approval_other_answer)).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Custom choice")
        compose.onNodeWithText("First option").performClick()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.approval_other_answer)).performClick()
        compose.onNode(hasSetTextAction()).assert(hasText("Custom choice"))
        compose.onNodeWithText(context.getString(R.string.approval_submit)).performClick()
        compose.runOnIdle { assertEquals(mapOf("q" to "Custom choice"), submitted) }
    }

    @Test
    fun approvalDialogClosesWhenTheQueueDrainsAndStaysClosedForANewRequest() {
        val request = PendingApproval("request", "thread", "item/commandExecution/requestApproval", "", "", command = "pwd")
        var state by mutableStateOf(
            ClientState(selectedThreadId = "thread", connection = ConnectionStatus.CONNECTED, approvals = listOf(request)),
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        showContent { Conversation(state, it, onBack = {}) }

        val pending = compose.onNodeWithText(context.getString(R.string.approval_pending, 1))
        pending.performClick()
        compose.onNodeWithText("pwd").assertExists()
        compose.runOnIdle { state = state.copy(approvals = emptyList()) }
        compose.onNodeWithText("pwd").assertDoesNotExist()
        compose.runOnIdle { state = state.copy(approvals = listOf(request.copy(id = "next", command = "whoami"))) }
        compose.onNodeWithText("whoami").assertDoesNotExist()
        pending.performClick()
        compose.onNodeWithText("whoami").assertExists()
    }

    @Test
    fun draftFollowsTheSelectedThreadAndClearsAfterSending() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var state by mutableStateOf(
            ClientState(activeServerId = "server", selectedThreadId = "first", connection = ConnectionStatus.CONNECTED),
        )
        var sent: String? = null
        showContent { delegate ->
            val actions =
                object : ClientActions by delegate {
                    override fun updateDraft(
                        serverId: String,
                        threadId: String,
                        text: String,
                    ) {
                        assertEquals(state.activeServerId, serverId)
                        assertEquals(state.selectedThreadId, threadId)
                        state = state.copy(draft = text)
                    }

                    override fun sendDraft(
                        serverId: String,
                        threadId: String,
                    ) {
                        sent = state.draft
                        state = state.copy(draft = "")
                    }
                }
            Conversation(state, actions, onBack = {})
        }
        val draft = compose.onNodeWithContentDescription(context.getString(R.string.conversation_draft))
        draft.performTextInput("First draft")
        compose.runOnIdle {
            assertEquals("First draft", state.draft)
            state = state.copy(selectedThreadId = "second", draft = "Second draft")
        }
        draft.assert(hasText("Second draft"))
        draft.performTextInput("!")
        compose.onNodeWithContentDescription(context.getString(R.string.conversation_send)).performClick()
        compose.runOnIdle {
            assertEquals("Second draft!", sent)
            assertEquals("", state.draft)
        }
        draft.assert(hasText(""))
    }

    private fun entry(index: Int) = ConversationItem(index.toString(), "turn", "agentMessage", "message $index")

    private fun showTimeline(items: () -> List<ConversationItem>) {
        showContent { actions ->
            Conversation(
                ClientState(
                    connection = ConnectionStatus.CONNECTED,
                    selectedThreadId = "thread",
                    activeServerId = "server",
                    items = items(),
                ),
                actions,
                onBack = {},
            )
        }
    }

    private fun showContent(content: @Composable (ClientActions) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as CodexApplication
        // HyperOS requires the test host to be launched from a foreground-capable caller.
        val command = "am start -W -n ${app.packageName}/${ComponentActivity::class.java.name}"
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use {
            val result = it.readText()
            assertTrue(result, "Status: ok" in result)
        }
        instrumentation.runOnMainSync {
            val activity =
                ActivityLifecycleMonitorRegistry
                    .getInstance()
                    .getActivitiesInStage(Stage.RESUMED)
                    .single { it.javaClass == ComponentActivity::class.java } as ComponentActivity
            host = activity
            activity.setContent {
                CodexTheme(dynamicColor = false) {
                    Scaffold {
                        content(app.session)
                    }
                }
            }
        }
    }

    private fun awaitText(
        text: String,
        substring: Boolean = false,
    ) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun bounds(tag: String): Rect = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun assertAtReadingEdge(index: Int): Rect {
        val viewport = bounds("conversation-timeline")
        val row = compose.onNodeWithTag("conversation-entry/$index").fetchSemanticsNode()
        val bottom = row.positionInRoot.y + row.size.height
        val composer = bounds("conversation-composer-area")
        val header = bounds("conversation-header")
        val topBlur = bounds("edge-blur-top")
        val bottomBlur = bounds("edge-blur-bottom")
        val leftBlur = bounds("edge-blur-left")
        val rightBlur = bounds("edge-blur-right")
        val sideWidth = minOf(with(compose.density) { 16.dp.toPx() }, viewport.width / 8)
        assertEquals(viewport.left, leftBlur.left, 1f)
        assertEquals(viewport.right, rightBlur.right, 1f)
        for (side in listOf(leftBlur, rightBlur)) {
            assertEquals(sideWidth, side.width, 1f)
            assertEquals(viewport.top, side.top, 1f)
            assertEquals(viewport.bottom, side.bottom, 1f)
        }
        assertEquals(viewport.top, topBlur.top, 1f)
        assertEquals(viewport.bottom, bottomBlur.bottom, 1f)
        val overhang = with(compose.density) { GlassTopAppBarDefaults.ProgressiveBlurOverhang.toPx() }
        val bandHeight = minOf(header.bottom - viewport.top + overhang, viewport.height / 2f)
        assertEquals(bandHeight, topBlur.height, 1f)
        val bottomHeight = minOf(viewport.bottom - composer.top + overhang, viewport.height / 2f)
        assertEquals(bottomHeight, bottomBlur.height, 2f)
        assertTrue(topBlur.overlaps(header) && bottomBlur.overlaps(composer))
        assertTrue(viewport.overlaps(header) && viewport.overlaps(composer))
        val gap = with(compose.density) { 8.dp.roundToPx() }
        assertEquals(minOf(composer.top, bottomBlur.top) - gap, bottom, 2f)
        return row.boundsInRoot
    }
}
