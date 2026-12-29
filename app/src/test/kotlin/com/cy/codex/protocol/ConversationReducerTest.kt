package com.cy.codex.protocol

import com.cy.codex.state.ConversationItem
import com.cy.codex.state.PlanStep
import com.cy.codex.state.TurnPlan
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationReducerTest {
    private fun json(value: String) = Json.parseToJsonElement(value).jsonObject

    @Test
    fun subAgentActivityAndSpawnMetadataIdentifyTheAgent() {
        val thread =
            threadSummary(
                json(
                    """{"id":"child","updatedAt":15,"recencyAt":23,"source":{"subagent":{"thread_spawn":{"parent_thread_id":"root","agent_nickname":"Builder"}}}}""",
                ),
            )
        assertEquals("root", thread.parentThreadId)
        assertEquals("Builder", thread.agentName)
        assertEquals(23L, thread.updatedAt)
        val activity =
            json(
                """{"id":"a","type":"subAgentActivity","kind":"started","agentThreadId":"child","agentPath":"root/builder","model":"coder","reasoningEffort":"high"}""",
            )
        val entry = conversationItem(activity, "t")
        assertEquals("root/builder", entry.text)
        assertEquals("coder · high", entry.details)
        assertEquals("inProgress", entry.status)
    }

    @Test
    fun patchSnapshotsReplacePriorDiffsButNeverReplaceFinalItems() {
        val reducer = ConversationReducer()

        fun patch(diff: String) {
            reducer.stream(
                "item/fileChange/patchUpdated",
                json(
                    """{"itemId":"p","turnId":"t","changes":[{"path":"a","kind":{"type":"update","move_path":"b"},"diff":"$diff"}]}""",
                ),
            )
        }
        patch("first")
        patch("second")
        val updated = reducer.snapshot().single()
        assertEquals(listOf("a", "b"), updated.filePaths)
        assertEquals("a\nsecond", updated.text)
        reducer.item(json("""{"id":"p","type":"fileChange","status":"completed","changes":[]}"""), "t", final = true)
        patch("late")
        assertEquals("completed", reducer.snapshot().single().status)
        assertEquals("", reducer.snapshot().single().text)
    }

    @Test
    fun reasoningKeepsSummaryPartsSeparateAndDoesNotAppendRawContentToSummary() {
        val reducer = ConversationReducer()
        val content = json("""{"itemId":"r","turnId":"t","delta":"raw","contentIndex":0}""")
        reducer.stream("item/reasoning/textDelta", content)
        listOf(0 to "F", 0 to "irst", 1 to "Second").forEach { (index, text) ->
            reducer.stream(
                "item/reasoning/summaryTextDelta",
                json("""{"itemId":"r","turnId":"t","delta":"$text","summaryIndex":$index}"""),
            )
        }
        reducer.stream("item/reasoning/textDelta", content)
        assertEquals("First\nSecond", reducer.snapshot().single().text)
    }

    @Test
    fun planProposalAndChecklistCoexistForOneTurnOnly() {
        val checklist = json("""{"turnId":"t","plan":[{"step":"Check","status":"inProgress"}]}""")
        val proposal = json("""{"type":"plan","text":"# Proposal"}""")
        val combined = TurnPlan("t", null, listOf(PlanStep("Check", "inProgress")), "# Proposal")
        assertEquals(combined, checklist.turnPlan(proposal.proposedPlan("t")))
        assertEquals(combined, proposal.proposedPlan("t", checklist.turnPlan()))
        assertEquals(TurnPlan("next", null, emptyList(), "# Proposal"), proposal.proposedPlan("next", combined))
    }

    @Test
    fun turnModeUsesSelectedModelAndBuiltInInstructions() {
        assertEquals(
            Json.parseToJsonElement(
                """{"mode":"plan","settings":{"model":"model-a","reasoning_effort":"high","developer_instructions":null}}""",
            ),
            collaborationMode(true, "model-a", "high"),
        )
        assertEquals(
            Json.parseToJsonElement(
                """{"mode":"default","settings":{"model":"model-b","reasoning_effort":null,"developer_instructions":null}}""",
            ),
            collaborationMode(false, "model-b", null),
        )
    }

    @Test
    fun latestPlanSurvivesOlderPagesAndIsReplacedByANewerProposal() {
        fun turn(
            id: String,
            text: String?,
        ) = buildJsonObject {
            put("id", id)
            put(
                "items",
                buildJsonArray {
                    if (text != null) {
                        add(
                            buildJsonObject {
                                put("type", "plan")
                                put("text", text)
                            },
                        )
                    }
                },
            )
        }
        val checklist = TurnPlan("middle", "Work", listOf(PlanStep("Read", "completed")))
        val olderTurn = turn("first", "Earlier proposal")
        val middleTurn = turn("middle", null)
        val recentTurn = turn("last", "New proposal")
        assertEquals(checklist, latestHistoryPlan(listOf(olderTurn, middleTurn), checklist, older = false))
        assertEquals(checklist, latestHistoryPlan(listOf(olderTurn), checklist, older = true))
        assertEquals("New proposal", latestHistoryPlan(listOf(middleTurn, recentTurn), checklist, older = false)?.markdown)
        assertEquals("Earlier proposal", latestHistoryPlan(listOf(olderTurn), null, older = true)?.markdown)
    }

    @Test
    fun longStreamPreservesItsBeginningAndCompletionIsAuthoritative() {
        val reducer = ConversationReducer()
        val original = "开头" + "x".repeat(2_000_001)
        original.chunked(1024).forEach { reducer.delta("turn", "item", "agentMessage", it) }
        assertEquals(original, reducer.snapshot().single().text)
        reducer.item(
            buildJsonObject {
                put("id", "item")
                put("type", "agentMessage")
                put("text", "final")
            },
            "turn",
            true,
        )
        reducer.delta("turn", "item", "agentMessage", "late")
        val history =
            listOf(
                ConversationItem("item", "older", "agentMessage", "previous"),
                ConversationItem("item", "turn", "agentMessage", "partial"),
            )
        reducer.hydrate(history)
        assertEquals(listOf("previous", "final"), reducer.snapshot().map { it.text })
    }
}
