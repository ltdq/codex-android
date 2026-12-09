package com.cy.codex.state

import com.cy.codex.protocol.RpcClient
import com.cy.codex.protocol.RpcEvent
import com.cy.codex.protocol.string
import com.cy.codex.remote.SshCredentials
import com.cy.codex.remote.SshProfile
import com.cy.codex.remote.WebSocketConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class ServerLink(
    val client: RpcClient,
    val version: String,
    val identity: SshIdentity,
) {
    val pendingRequests = mutableMapOf<String, RpcEvent.ServerRequest>()
}

internal class ServerLinks(
    private val scope: CoroutineScope,
    private val store: ConnectionStore,
    private val connect: suspend (SshProfile, SshCredentials) -> WebSocketConnection,
    private val onEvent: suspend (String, ServerLink, RpcEvent) -> Unit,
) {
    private val links = mutableMapOf<String, ServerLink>()

    operator fun get(id: String): ServerLink? = links[id]

    fun close(id: String) {
        links.remove(id)?.let {
            it.identity.credentials.privateKey
                ?.fill(0)
            it.client.close()
        }
    }

    suspend fun open(
        server: RemoteServer,
        login: SshIdentity,
    ): ServerLink {
        val fingerprint = withContext(Dispatchers.IO) { store.knownHost(server.profile) }
        val profile = server.profile.copy(username = login.username, fingerprint = fingerprint)
        val client = RpcClient(connect(profile, login.credentials), scope)
        try {
            val response =
                client.request(
                    "initialize",
                    buildJsonObject {
                        put(
                            "clientInfo",
                            buildJsonObject {
                                put("name", "codex_android")
                                put("title", "Codex Android")
                                put("version", "1.0")
                            },
                        )
                        put("capabilities", buildJsonObject { put("experimentalApi", true) })
                    },
                ) as JsonObject
            client.notify("initialized")
            val link = ServerLink(client, response.string("userAgent"), login.copyForConnection())
            links[server.id] = link
            scope.launch {
                try {
                    client.events.collect { event ->
                        if (links[server.id] === link) {
                            if (event is RpcEvent.Disconnected) close(server.id)
                            onEvent(server.id, link, event)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (links[server.id] === link) {
                        close(server.id)
                        onEvent(server.id, link, RpcEvent.Disconnected(error))
                    }
                }
            }
            return link
        } catch (error: Exception) {
            client.close()
            throw error
        }
    }
}
