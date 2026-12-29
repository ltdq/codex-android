package com.cy.codex.protocol

import com.cy.codex.state.ConversationItem
import com.cy.codex.state.PlanStep
import com.cy.codex.state.ThreadGoal
import com.cy.codex.state.ThreadSummary
import com.cy.codex.state.TurnPlan
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

internal fun collaborationMode(
    plan: Boolean,
    model: String,
    effort: String?,
): JsonObject =
    buildJsonObject {
        put("mode", if (plan) "plan" else "default")
        put(
            "settings",
            buildJsonObject {
                put("model", model)
                put("reasoning_effort", effort)
                put("developer_instructions", JsonNull)
            },
        )
    }

internal fun JsonObject.string(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun JsonObject.obj(key: String): JsonObject = get(key) as? JsonObject ?: JsonObject(emptyMap())

internal fun JsonObject.array(key: String): List<JsonElement> = (get(key) as? JsonArray).orEmpty()

internal fun JsonObject.optional(key: String): String? = string(key).takeIf { it.isNotEmpty() }

internal fun JsonObject.turnPlan(current: TurnPlan? = null): TurnPlan? {
    val turnId = string("turnId")
    val steps = array("plan").filterIsInstance<JsonObject>().map { PlanStep(it.string("step"), it.string("status")) }
    val markdown = current?.takeIf { it.turnId == turnId }?.markdown
    val explanation = optional("explanation")
    return if (steps.isEmpty() && explanation == null && markdown == null) null else TurnPlan(turnId, explanation, steps, markdown)
}

internal fun JsonObject.proposedPlan(
    turnId: String,
    current: TurnPlan? = null,
): TurnPlan? {
    if (string("type") != "plan") return null
    val text = optional("text") ?: return null
    return current?.takeIf { it.turnId == turnId }?.copy(markdown = text) ?: TurnPlan(turnId, null, emptyList(), text)
}

internal fun latestHistoryPlan(
    turns: List<JsonObject>,
    cached: TurnPlan?,
    older: Boolean,
): TurnPlan? {
    if (older && cached != null && turns.none { it.string("id") == cached.turnId }) return cached
    for (turn in turns.asReversed()) {
        val id = turn.string("id")
        val proposal =
            turn
                .array("items")
                .asReversed()
                .filterIsInstance<JsonObject>()
                .firstNotNullOfOrNull { it.proposedPlan(id, cached) }
        if (proposal != null) return proposal
        if (id == cached?.turnId) return cached
    }
    return cached
}

internal fun JsonObject.threadGoal(): ThreadGoal =
    ThreadGoal(
        objective = string("objective"),
        status = string("status"),
        tokensUsed = string("tokensUsed").toLongOrNull() ?: 0,
        tokenBudget = string("tokenBudget").toLongOrNull(),
        timeUsedSeconds = string("timeUsedSeconds").toLongOrNull() ?: 0,
    )

internal fun JsonElement.display(): String =
    when (this) {
        is JsonPrimitive -> contentOrNull.orEmpty()
        else -> toString()
    }

internal fun threadStatus(status: JsonObject): String = status.array("activeFlags").firstOrNull()?.display() ?: status.string("type")

internal fun threadSummary(thread: JsonObject): ThreadSummary {
    val spawn = thread.obj("source").obj("subagent").obj("thread_spawn")
    return ThreadSummary(
        id = thread.string("id"),
        title =
            thread.optional("name") ?: thread
                .string("preview")
                .lineSequence()
                .firstOrNull()
                .orEmpty(),
        preview = thread.string("preview"),
        cwd = thread.string("cwd"),
        status = threadStatus(thread.obj("status")),
        parentThreadId = thread.optional("parentThreadId") ?: spawn.optional("parent_thread_id"),
        agentName =
            thread.optional("agentNickname") ?: spawn.optional("agent_nickname") ?: thread.optional("agentRole")
                ?: spawn.optional("agent_role"),
        updatedAt = (thread.optional("recencyAt") ?: thread.string("updatedAt")).toLongOrNull() ?: 0,
        gitBranch = thread.obj("gitInfo").optional("branch"),
    )
}

private fun JsonObject.fileChange(
    turnId: String,
    id: String,
    status: String,
): ConversationItem {
    val changes = array("changes").filterIsInstance<JsonObject>()
    return ConversationItem(
        id,
        turnId,
        "fileChange",
        changes.joinToString("\n\n") { it.string("path") + "\n" + it.string("diff") },
        status = status,
        filePaths = changes.flatMap { listOfNotNull(it.optional("path"), it.obj("kind").optional("move_path")) },
    )
}

internal fun conversationItem(
    item: JsonObject,
    turnId: String,
): ConversationItem {
    val kind = item.string("type")
    if (kind == "fileChange") return item.fileChange(turnId, item.string("id"), item.string("status"))
    if (kind == "subAgentActivity") {
        val status =
            when (val activity = item.string("kind")) {
                "started", "interacted" -> "inProgress"
                else -> activity
            }
        return ConversationItem(
            id = item.string("id"),
            turnId = turnId,
            kind = kind,
            text = item.optional("agentPath") ?: item.string("agentThreadId"),
            details = listOfNotNull(item.optional("model"), item.optional("reasoningEffort")).joinToString(" · "),
            status = status,
        )
    }
    val text =
        when (kind) {
            "userMessage" -> {
                item.array("content").joinToString("\n") { value ->
                    val content = value as? JsonObject ?: return@joinToString value.display()
                    content.optional("text") ?: content.optional("path") ?: content.optional("fileId") ?: content.optional("url")
                        ?: content.toString()
                }
            }

            "agentMessage", "plan" -> {
                item.string("text")
            }

            "reasoning" -> {
                (item.array("summary").ifEmpty { item.array("content") }).joinToString("\n") { it.display() }
            }

            "commandExecution" -> {
                item.string("command")
            }

            "hookPrompt" -> {
                item.array("fragments").filterIsInstance<JsonObject>().joinToString("\n") { it.string("text") }
            }

            "functionCallOutput" -> {
                item.string("name")
            }

            "enteredReviewMode", "exitedReviewMode" -> {
                item.string("review")
            }

            "sleep" -> {
                "clock.sleep(" + item.string("durationMs") + " ms)"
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
            "commandExecution" -> {
                item.string("aggregatedOutput")
            }

            "mcpToolCall" -> {
                listOfNotNull(item["arguments"], item["result"], item["error"]).filter { it != JsonNull }.joinToString("\n")
            }

            "functionCallOutput" -> {
                when (val output = item["output"]) {
                    is JsonArray -> output.filterIsInstance<JsonObject>().mapNotNull { it.optional("text") }.joinToString("\n")
                    else -> item.string("output")
                }
            }

            "agentMessage", "userMessage", "reasoning", "plan", "hookPrompt", "enteredReviewMode", "exitedReviewMode", "sleep" -> {
                ""
            }

            else -> {
                item.toString()
            }
        }
    return ConversationItem(item.string("id"), turnId, kind, text, details, item.string("status"))
}

/** Canonical completion replaces streamed text; replayed start events cannot erase it. */
internal class ConversationReducer {
    private val items = LinkedHashMap<String, ConversationItem>()
    private val completed = HashSet<String>()
    private val textDeltas = mutableMapOf<String, StringBuilder>()
    private val outputDeltas = mutableMapOf<String, StringBuilder>()
    private val reasoningParts = mutableMapOf<String, ReasoningPart>()

    private data class ReasoningPart(
        val summary: Boolean,
        val index: Int,
    )

    private fun key(
        turn: String,
        item: String,
    ) = "$turn/$item"

    fun clear() {
        items.clear()
        completed.clear()
        textDeltas.clear()
        outputDeltas.clear()
        reasoningParts.clear()
    }

    fun snapshot(): List<ConversationItem> {
        textDeltas.forEach { (key, text) -> items[key] = items.getValue(key).copy(text = text.toString()) }
        outputDeltas.forEach { (key, text) -> items[key] = items.getValue(key).copy(details = text.toString()) }
        return items.values.toList()
    }

    /**
     * Prepends chronological history. A snapshot replaces partial live text, while a completed
     * live item wins over a stale snapshot. The caller must buffer notifications during atomic
     * resume and replay them after hydration: deltas have no offsets for deduplicating overlap.
     */
    fun hydrate(
        history: List<ConversationItem>,
        completedTurnIds: Set<String> = emptySet(),
    ) {
        snapshot()
        val live = items.toMap()
        items.clear()
        history.forEach { snapshot ->
            val itemKey = key(snapshot.turnId, snapshot.id)
            items[itemKey] = if (itemKey in completed) live[itemKey] ?: snapshot else snapshot
            textDeltas.remove(itemKey)
            outputDeltas.remove(itemKey)
            reasoningParts.remove(itemKey)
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
        if (final) {
            completed.add(key)
            textDeltas.remove(key)
            outputDeltas.remove(key)
            reasoningParts.remove(key)
        }
    }

    fun put(value: ConversationItem) {
        items[key(value.turnId, value.id)] = value
    }

    fun stream(
        method: String,
        params: JsonObject,
    ) {
        val turn = params.string("turnId")
        val id = params.string("itemId")
        val key = key(turn, id)
        if (key in completed) return
        val text = params.string("delta")
        when (method) {
            "item/agentMessage/delta" -> {
                delta(turn, id, "agentMessage", text)
            }

            "item/plan/delta" -> {
                delta(turn, id, "plan", text)
            }

            "item/commandExecution/outputDelta" -> {
                delta(turn, id, "commandExecution", text, details = true)
            }

            "item/fileChange/outputDelta" -> {
                delta(turn, id, "fileChange", text, details = true)
            }

            // Each patch is a full snapshot of the changes observed so far.
            "item/fileChange/patchUpdated" -> {
                put(params.fileChange(turn, id, "inProgress"))
            }

            "item/mcpToolCall/progress" -> {
                delta(turn, id, "mcpToolCall", params.string("message") + "\n", details = true)
            }

            "item/reasoning/summaryTextDelta", "item/reasoning/textDelta" -> {
                val summary = method == "item/reasoning/summaryTextDelta"
                val part = ReasoningPart(summary, params.string(if (summary) "summaryIndex" else "contentIndex").toIntOrNull() ?: 0)
                val previous = reasoningParts[key]
                if (previous?.summary == true && !summary) return
                // The final reasoning item prefers the summary over raw content as well.
                if (previous?.summary == false && summary) textDeltas[key] = StringBuilder()
                val separate = previous?.summary == summary && previous.index != part.index
                delta(turn, id, "reasoning", if (separate) "\n$text" else text)
                reasoningParts[key] = part
            }
        }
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
        val current = items.getOrPut(key) { ConversationItem(itemId, turnId, kind, "") }
        val buffer =
            if (details) {
                outputDeltas.getOrPut(key) { StringBuilder(current.details) }
            } else {
                textDeltas.getOrPut(key) { StringBuilder(current.text) }
            }
        buffer.append(delta)
    }
}
