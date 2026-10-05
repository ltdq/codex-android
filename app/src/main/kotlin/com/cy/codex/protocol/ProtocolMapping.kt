package com.cy.codex.protocol

import com.cy.codex.state.ConversationItem
import com.cy.codex.state.ThreadSummary
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun JsonObject.string(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun JsonObject.obj(key: String): JsonObject = get(key) as? JsonObject ?: JsonObject(emptyMap())

internal fun JsonObject.array(key: String): List<JsonElement> = (get(key) as? JsonArray).orEmpty()

internal fun JsonObject.optional(key: String): String? = string(key).takeIf { it.isNotEmpty() }

internal fun JsonElement.display(): String =
    when (this) {
        is JsonPrimitive -> contentOrNull.orEmpty()
        else -> toString()
    }

internal fun threadSummary(thread: JsonObject): ThreadSummary =
    ThreadSummary(
        id = thread.string("id"),
        title =
            thread.optional("name") ?: thread
                .string("preview")
                .lineSequence()
                .firstOrNull()
                .orEmpty(),
        preview = thread.string("preview"),
        cwd = thread.string("cwd"),
        status = thread.obj("status").string("type"),
    )

internal fun conversationItem(
    item: JsonObject,
    turnId: String,
): ConversationItem {
    val kind = item.string("type")
    val text =
        when (kind) {
            "userMessage" -> {
                item.array("content").joinToString("\n") { value ->
                    val content = value as? JsonObject ?: return@joinToString value.display()
                    content.optional("text") ?: content.optional("path") ?: content.optional("url") ?: content.toString()
                }
            }

            "agentMessage", "plan" -> {
                item.string("text")
            }

            "reasoning" -> {
                item.array("summary").joinToString("\n") { it.display() }
            }

            "commandExecution" -> {
                item.string("command")
            }

            "fileChange" -> {
                item.array("changes").joinToString("\n\n") { value ->
                    val change = value as? JsonObject ?: return@joinToString value.display()
                    change.string("path") + "\n" + change.string("diff")
                }
            }

            "mcpToolCall" -> {
                item.string("server") + "/" + item.string("tool")
            }

            "dynamicToolCall", "collabAgentToolCall" -> {
                item.string("tool")
            }

            "webSearch" -> {
                item.string("query")
            }

            "imageView", "imageGeneration" -> {
                item.optional("path") ?: item.string("revisedPrompt")
            }

            else -> {
                item.toString()
            }
        }
    val details =
        when (kind) {
            "commandExecution" -> item.string("aggregatedOutput")
            "mcpToolCall" -> listOfNotNull(item["arguments"], item["result"], item["error"]).filter { it != JsonNull }.joinToString("\n")
            "agentMessage", "userMessage", "reasoning", "plan", "fileChange" -> ""
            else -> item.toString()
        }
    return ConversationItem(item.string("id"), turnId, kind, text, details, item.string("status"))
}

/** Canonical completion replaces streamed text; replayed start events cannot erase it. */
internal class ConversationReducer {
    private val items = LinkedHashMap<String, ConversationItem>()
    private val completed = HashSet<String>()

    private fun key(
        turn: String,
        item: String,
    ) = "$turn/$item"

    fun clear() {
        items.clear()
        completed.clear()
    }

    fun snapshot(): List<ConversationItem> = items.values.toList()

    /**
     * Prepends chronological history. A snapshot replaces partial live text, while a completed
     * live item wins over a stale snapshot. The caller must buffer notifications during atomic
     * resume and replay them after hydration: deltas have no offsets for deduplicating overlap.
     */
    fun hydrate(
        history: List<ConversationItem>,
        completedTurnIds: Set<String> = emptySet(),
    ) {
        val live = items.toMap()
        items.clear()
        history.forEach { snapshot ->
            val itemKey = key(snapshot.turnId, snapshot.id)
            items[itemKey] = if (itemKey in completed) live[itemKey] ?: snapshot else snapshot
            if (snapshot.turnId in completedTurnIds) completed.add(itemKey)
        }
        live.forEach { [itemKey, value] ->
            if (itemKey !in items) items[itemKey] = value
        }
    }

    fun item(
        value: JsonObject,
        turnId: String,
        final: Boolean,
    ) {
        val mapped = conversationItem(value, turnId)
        val key = key(turnId, mapped.id)
        if (final || key !in items) items[key] = mapped
        if (final) completed.add(key)
    }

    fun put(value: ConversationItem) {
        items[key(value.turnId, value.id)] = value
    }

    fun delta(
        turnId: String,
        itemId: String,
        kind: String,
        delta: String,
        details: Boolean = false,
    ) {
        val key = key(turnId, itemId)
        if (key in completed) return
        val current = items[key] ?: ConversationItem(itemId, turnId, kind, "")
        // Bound each live tool transcript, keeping the useful tail of noisy command output.
        items[key] =
            if (details) {
                current.copy(details = (current.details + delta).takeLast(1_000_000))
            } else {
                current.copy(text = (current.text + delta).takeLast(2_000_000))
            }
    }
}
