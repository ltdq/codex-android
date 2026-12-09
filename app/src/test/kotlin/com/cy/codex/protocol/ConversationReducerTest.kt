package com.cy.codex.protocol

import com.cy.codex.state.ConversationItem
import com.cy.codex.state.PlanStep
import com.cy.codex.state.TurnPlan
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationReducerTest {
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
