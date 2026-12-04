package com.cy.codex.protocol

import com.cy.codex.state.ConversationItem
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationReducerTest {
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
