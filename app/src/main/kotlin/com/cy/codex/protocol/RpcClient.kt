package com.cy.codex.protocol

import com.cy.codex.remote.WebSocketConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

sealed interface RpcEvent {
    data class Notification(
        val method: String,
        val params: JsonObject,
    ) : RpcEvent

    data class ServerRequest(
        val id: JsonElement,
        val method: String,
        val params: JsonObject,
    ) : RpcEvent

    data class Disconnected(
        val cause: Throwable,
    ) : RpcEvent
}

/** Owns the socket until close or parent cancellation; never retries side-effecting requests. */
class RpcClient(
    private val connection: WebSocketConnection,
    parentScope: CoroutineScope,
) : Closeable {
    private val scope = CoroutineScope(SupervisorJob(parentScope.coroutineContext[Job]))
    private val pending = ConcurrentHashMap<JsonElement, CompletableDeferred<JsonElement>>()
    private val sequence = AtomicLong()
    private val closed = AtomicBoolean()
    private val inbox = Channel<RpcEvent>(256)
    val events: Flow<RpcEvent> = inbox.receiveAsFlow()

    init {
        // This sibling releases blocking SSH I/O as soon as the owning scope is canceled.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                terminate(IOException("Connection scope closed"))
            }
        }
        scope.launch(Dispatchers.IO) {
            try {
                while (isActive) dispatch(connection.readText())
            } catch (failure: Exception) {
                terminate(failure)
            }
        }
        scope.launch(Dispatchers.IO) {
            try {
                while (isActive) {
                    delay(10_000.milliseconds)
                    if (System.nanoTime() - connection.lastPongNanos > 60_000_000_000L) {
                        throw IOException("WebSocket heartbeat timed out")
                    }
                    connection.ping()
                }
            } catch (failure: Exception) {
                if (failure !is CancellationException) terminate(failure)
            }
        }
    }

    suspend fun request(
        method: String,
        params: JsonObject = JsonObject(emptyMap()),
        timeoutMillis: Long = 30_000,
    ): JsonElement {
        checkOpen()
        if (pending.size >= 128) throw IOException("Too many pending RPC requests")
        val id = JsonPrimitive("android-${sequence.incrementAndGet()}")
        val deferred = CompletableDeferred<JsonElement>()
        pending[id] = deferred
        try {
            return withTimeoutOrNull(timeoutMillis.milliseconds) {
                send(
                    buildJsonObject {
                        put("id", id)
                        put("method", method)
                        put("params", params)
                    },
                )
                deferred.await()
            } ?: throw IOException("RPC request timed out: $method")
        } finally {
            pending.remove(id)
        }
    }

    suspend fun notify(
        method: String,
        params: JsonObject = JsonObject(emptyMap()),
    ) {
        send(
            buildJsonObject {
                put("method", method)
                put("params", params)
            },
        )
    }

    suspend fun respond(
        id: JsonElement,
        result: JsonElement,
    ) {
        send(
            buildJsonObject {
                put("id", id)
                put("result", result)
            },
        )
    }

    suspend fun respondError(
        id: JsonElement,
        code: Int,
        message: String,
    ) {
        send(
            buildJsonObject {
                put("id", id)
                put(
                    "error",
                    buildJsonObject {
                        put("code", code)
                        put("message", message)
                    },
                )
            },
        )
    }

    private suspend fun send(value: JsonObject) =
        withContext(Dispatchers.IO) {
            checkOpen()
            try {
                connection.sendText(value.toString())
            } catch (failure: IOException) {
                terminate(failure)
                throw failure
            }
        }

    private suspend fun dispatch(text: String) {
        val message =
            Json.parseToJsonElement(text) as? JsonObject
                ?: throw IOException("Expected a JSON-RPC object")
        val method = (message["method"] as? JsonPrimitive)?.contentOrNull
        val id = message["id"]
        if (method != null) {
            val params =
                when (val value = message["params"]) {
                    null, JsonNull -> JsonObject(emptyMap())
                    is JsonObject -> value
                    else -> throw IOException("Expected object RPC parameters")
                }
            if (id != null && id != JsonNull) {
                inbox.send(RpcEvent.ServerRequest(id, method, params))
            } else {
                inbox.send(RpcEvent.Notification(method, params))
            }
            return
        }
        if (id == null) throw IOException("RPC response has no ID")
        val waiter = pending.remove(id) ?: return
        val error = message["error"] as? JsonObject
        when {
            error != null -> {
                val code = (error["code"] as? JsonPrimitive)?.intOrNull ?: -32603
                val reason = (error["message"] as? JsonPrimitive)?.contentOrNull ?: "Remote RPC error"
                waiter.completeExceptionally(IOException("$reason (code $code)"))
            }

            message.containsKey("result") -> {
                waiter.complete(message.getValue("result"))
            }

            else -> {
                waiter.completeExceptionally(IOException("RPC response has no result"))
            }
        }
    }

    private fun checkOpen() {
        if (closed.get()) throw IOException("RPC connection is closed")
    }

    private fun terminate(cause: Throwable) {
        if (!closed.compareAndSet(false, true)) return
        connection.close()
        pending.values.forEach { it.completeExceptionally(cause) }
        pending.clear()
        // Disconnect must remain observable even if a stalled UI filled the bounded queue.
        if (inbox.trySend(RpcEvent.Disconnected(cause)).isFailure) {
            inbox.tryReceive()
            inbox.trySend(RpcEvent.Disconnected(cause))
        }
        inbox.close()
        scope.cancel()
    }

    override fun close() = terminate(IOException("Disconnected"))
}
