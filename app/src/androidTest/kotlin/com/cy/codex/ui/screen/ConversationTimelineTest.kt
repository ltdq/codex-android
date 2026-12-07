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
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ConversationItem
import com.cy.codex.state.InputOption
import com.cy.codex.state.InputQuestion
import com.cy.codex.state.ModelOption
import com.cy.codex.state.PendingApproval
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
    }

    @Test
    fun shortWindowKeepsDraftAndSendBelowTimeline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var sent = false
        showContent { delegate ->
            val state =
                ClientState(
                    connection = ConnectionStatus.CONNECTED,
                    selectedThreadId = "thread",
                    activeServerId = "server",
                    draft = "hello",
                    items = listOf(entry(0)),
                )
            val actions =
                object : ClientActions by delegate {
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
        compose.onNodeWithContentDescription(context.getString(R.string.conversation_send)).performClick()
        compose.runOnIdle { assertTrue(sent) }
    }

    @Test
    fun composerUsesSelectedModelsReasoningLevels() {
        val first = ModelOption("first", "First", listOf("low"), "low", true)
        val second = ModelOption("second", "Second", listOf("high", "max"), "high")
        var state by mutableStateOf(
            ClientState(
                activeServerId = "server",
                selectedThreadId = "thread",
                connection = ConnectionStatus.CONNECTED,
                models = listOf(first, second),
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
        compose.onNodeWithText(first.label).performClick()
        compose.onNodeWithText(context.getString(R.string.conversation_model, first.label)).performClick()
        compose.onNodeWithText(second.label).performClick()
        val max = context.getString(R.string.effort_max)
        compose.onNode(hasClickAction() and hasText(max)).performClick()
        compose.runOnIdle {
            assertEquals(second.id, state.selectedModel)
            assertEquals("max", state.selectedEffort)
        }
    }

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
        compose.onNodeWithText(context.getString(R.string.approval_submit)).performClick()
        compose.runOnIdle { assertEquals(mapOf("q" to "Custom choice"), submitted) }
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
        assertEquals(viewport.top, topBlur.top, 1f)
        assertEquals(viewport.bottom, bottomBlur.bottom, 1f)
        assertEquals(topBlur.height, bottomBlur.height, 1f)
        val overhang = with(compose.density) { GlassTopAppBarDefaults.BandOverhang.roundToPx() }
        assertEquals(minOf(header.bottom + overhang, viewport.center.y), topBlur.bottom, 2f)
        assertTrue(topBlur.overlaps(header) && bottomBlur.overlaps(composer))
        assertTrue(viewport.overlaps(header) && viewport.overlaps(composer))
        val gap = with(compose.density) { 8.dp.roundToPx() }
        assertEquals(composer.top - gap, bottom, 2f)
        return row.boundsInRoot
    }
}
