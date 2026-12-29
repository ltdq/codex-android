package com.cy.codex.state

import android.content.Context
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.FixtureApplication
import com.cy.codex.remote.SshCredentials
import com.cy.codex.remote.SshProfile
import com.cy.codex.remote.WebSocketConnection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.PipedInputStream
import java.io.PipedOutputStream

@RunWith(AndroidJUnit4::class)
class StartupConnectionsTest {
    @Test
    fun restoresGraduallyAndReusesTheSelectedServerConnection() =
        runBlocking {
            val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FixtureApplication
            val preferences = app.getSharedPreferences("connection", Context.MODE_PRIVATE)
            val previousCatalog = preferences.getString("catalog", null)
            val account = SshAccount("startup-test", "Fixture")
            val otherAccount = SshAccount("startup-other", "Another fixture")
            val servers =
                listOf("first", "second", "third", "fourth").map { host ->
                    val owner = if (host == "fourth") otherAccount else account
                    RemoteServer(host, host, SshProfile(host, username = ""), owner.id)
                }
            val gates = servers.associate { it.id to CompletableDeferred<Unit>() }
            val opened = mutableListOf<String>()
            val logins = mutableMapOf<String, Pair<String, String>>()
            val edits = java.util.concurrent.ConcurrentLinkedQueue<Pair<String, String>>()
            app.sshAccountVault.seal(account) { SshIdentity("fixture", SshCredentials(password = "test")) }
            app.sshAccountVault.seal(otherAccount) { SshIdentity("other-user", SshCredentials(password = "other-test")) }
            ConnectionStore(
                app,
            ).saveCatalog(ClientState(servers = servers, sshAccounts = listOf(account, otherAccount), activeServerId = "first"))
            val session =
                CodexSession(
                    app,
                    connectTransport = { profile, credentials ->
                        gates.getValue(profile.host).await()
                        opened += profile.host
                        logins[profile.host] = profile.username to credentials.password
                        if (profile.host == "third") throw IOException("Fixture offline")
                        RpcPeer(profile.host) { method ->
                            if (method == "thread/name/set" || method == "thread/archive") edits.add(profile.host to method)
                        }.connection
                    },
                    prepareConnection = {},
                )

            suspend fun awaitState(predicate: (ClientState) -> Boolean): ClientState =
                withTimeout(10_000) { session.state.first(predicate) }
            try {
                withContext(Dispatchers.Main) {
                    session.restoreConnections()
                    session.restoreConnections()
                    assertEquals(ConnectionStatus.CONNECTING, session.state.value.connection)
                    assertFalse(session.state.value.busy)
                    session.createProject("first", "Local edit", "/offline", startThread = false)
                    assertTrue(
                        session.state.value.projects
                            .any { it.cwd == "/offline" },
                    )
                }

                gates.getValue("first").complete(Unit)
                val connecting =
                    awaitState {
                        it.connectionFor("first") == ConnectionStatus.CONNECTED && it.connectionFor("second") == ConnectionStatus.CONNECTING
                    }
                assertEquals(ConnectionStatus.DISCONNECTED, connecting.connectionFor("third"))
                gates.getValue("second").complete(Unit)
                val warmingThird =
                    awaitState {
                        it.connectionFor("third") == ConnectionStatus.CONNECTING && it.threads.size == 2 && !it.busy
                    }
                assertEquals(
                    setOf("first", "second"),
                    warmingThird.threads
                        .filter { it.id == "same-id" }
                        .map { it.serverId }
                        .toSet(),
                )
                assertEquals(ConnectionStatus.DISCONNECTED, warmingThird.connectionFor("fourth"))
                gates.getValue("third").complete(Unit)
                val warmingFourth = awaitState { it.connectionFor("fourth") == ConnectionStatus.CONNECTING }
                assertEquals(ConnectionStatus.DISCONNECTED, warmingFourth.connectionFor("third"))
                gates.getValue("fourth").complete(Unit)
                awaitState {
                    it.connectionFor("fourth") == ConnectionStatus.CONNECTED &&
                        it.threads.any { thread -> thread.serverId == "fourth" }
                }

                val project = warmingThird.projects.single { it.serverId == "second" }
                withContext(Dispatchers.Main) { session.selectProjectThread(project.id, "same-id") }
                val selected = awaitState { it.activeServerId == "second" && it.selectedThreadId == "same-id" && !it.busy }
                assertEquals(ConnectionStatus.CONNECTED, selected.connection)
                assertEquals(ConnectionStatus.CONNECTED, selected.connectionFor("first"))
                assertEquals(listOf("first", "second", "third", "fourth"), opened)
                val expectedLogins =
                    listOf("first", "second", "third").associateWith { "fixture" to "test" } +
                        ("fourth" to ("other-user" to "other-test"))
                assertEquals(expectedLogins, logins)

                withContext(Dispatchers.Main) {
                    session.updateDraft("Keep this draft")
                    session.renameThread("first", "same-id", "Renamed in the sidebar")
                }
                awaitState {
                    !it.busy && it.threads.any { row -> row.serverId == "first" && row.title == "Renamed in the sidebar" }
                }
                withContext(Dispatchers.Main) { session.archiveThread("first", "same-id") }
                val afterArchive = awaitState { !it.busy && it.threads.none { row -> row.serverId == "first" } }
                assertEquals("second", afterArchive.activeServerId)
                assertEquals("same-id", afterArchive.selectedThreadId)
                assertEquals("second", afterArchive.threads.single { it.serverId == "second" }.title)
                assertEquals("Keep this draft", afterArchive.draft)
                assertEquals(listOf("first" to "thread/name/set", "first" to "thread/archive"), edits.toList())

                withContext(Dispatchers.Main) {
                    session.disconnectServer("first")
                    assertEquals(ConnectionStatus.DISCONNECTED, session.state.value.connectionFor("first"))
                    assertEquals(ConnectionStatus.CONNECTED, session.state.value.connectionFor("second"))
                    session.disconnectServer("second")
                    assertEquals(ConnectionStatus.DISCONNECTED, session.state.value.connectionFor("second"))
                }
            } finally {
                withContext(Dispatchers.Main) { session.disconnectAll() }
                servers.forEach { ConnectionStore(app).removeThreadData(it.id) }
                preferences.edit { putString("catalog", previousCatalog) }
                app.sshAccountVault.remove(account.id)
                app.sshAccountVault.remove(otherAccount.id)
            }
        }

    @Test
    fun switchWithinProjectRestoresTheDraftBeforeHistoryArrives() =
        runBlocking {
            withRestoredThread { session, peer, store ->
                withContext(Dispatchers.Main) { session.newThread() }
                withTimeout(10_000) { session.state.first { it.selectedThreadId == "new-id" && !it.busy } }
                val item = JSONObject().put("type", "agentMessage").put("id", "last").put("text", "Previous answer")
                peer.notify("item/completed", JSONObject().put("threadId", "new-id").put("turnId", "turn").put("item", item))
                withTimeout(10_000) { session.state.first { it.items.isNotEmpty() } }
                store.saveDraft("summary-host", "same-id", "Earlier draft")
                val response = CompletableDeferred<JSONObject>()
                peer.holdResume = response
                withContext(Dispatchers.Main) {
                    session.updateDraft("New thread draft")
                    session.selectProjectThread("summary-project", "same-id")
                }
                val held = withTimeout(10_000) { response.await() }
                val switching = session.state.value
                assertTrue(switching.busy)
                assertEquals("same-id", switching.selectedThreadId)
                assertTrue(switching.items.isEmpty())
                assertEquals("Earlier draft", switching.draft)
                assertEquals("Finish the fixture", switching.goal?.objective)
                withContext(Dispatchers.Main) { session.updateDraft("Edited while loading") }
                peer.send(held)
                val loaded = withTimeout(10_000) { session.state.first { !it.busy } }
                assertNull(loaded.error)
                assertEquals("Edited while loading", loaded.draft)
                assertEquals("New thread draft", store.draft("summary-host", "new-id"))
            }
        }

    @Test
    fun failedResumeKeepsTheDraftAndAllowsRetry() =
        runBlocking {
            withRestoredThread { session, peer, _ ->
                withContext(Dispatchers.Main) { session.newThread() }
                withTimeout(10_000) { session.state.first { it.selectedThreadId == "new-id" && !it.busy } }
                val response = CompletableDeferred<JSONObject>()
                peer.holdResume = response
                withContext(Dispatchers.Main) { session.selectProjectThread("summary-project", "same-id") }
                val held = withTimeout(10_000) { response.await() }
                withContext(Dispatchers.Main) { session.updateDraft("Retry draft") }
                peer.send(JSONObject().put("id", held.get("id")).put("error", JSONObject().put("message", "Fixture offline")))
                val failed = withTimeout(10_000) { session.state.first { !it.busy } }
                assertTrue(failed.resumeFailed)
                assertEquals("Retry draft", failed.draft)
                withContext(Dispatchers.Main) {
                    session.sendDraft("summary-host", "same-id")
                    assertFalse(session.state.value.busy)
                    session.selectThread("same-id")
                }
                val loaded = withTimeout(10_000) { session.state.first { !it.busy } }
                assertNull(loaded.error)
                assertFalse(loaded.resumeFailed)
                assertTrue(peer.turns.isEmpty())
                assertEquals("Retry draft", loaded.draft)
            }
        }

    @Test
    fun directoryRequestsUseTheConnectedUsernameAndOnlyReturnDirectories() =
        runBlocking {
            withRestoredThread { session, peer, _ ->
                val root = withContext(Dispatchers.Main) { session.readDirectory("summary-host") }
                assertEquals("/home/fixture", root.path)
                assertEquals(listOf(".settings", "app", "My Files", "Zoo"), root.folders)
                val next = withContext(Dispatchers.Main) { session.readDirectory("summary-host", "/home/fixture/My Files") }
                assertEquals(next.path, peer.directoryRead)
                assertTrue(next.folders.isEmpty())
                assertEquals("same-id", session.state.value.selectedThreadId)
                assertFalse(session.state.value.busy)
            }
        }

    @Test
    fun restoresChecklistAndGoalAndHandlesGoalNotifications() =
        runBlocking {
            withRestoredThread { session, peer, store ->
                val initial = session.state.value
                assertEquals(ThreadGoal("Finish the fixture", "active", 29L, 100L, 8L), initial.goal)

                val params = JSONObject().put("threadId", "same-id").put("turnId", "turn")
                val step = JSONObject().put("step", "Read source").put("status", "inProgress")
                peer.notify("turn/plan/updated", JSONObject(params.toString()).put("plan", JSONArray().put(step)))
                val expectedPlan = TurnPlan("turn", null, listOf(PlanStep("Read source", "inProgress")))
                withTimeout(10_000) { session.state.first { it.plan == expectedPlan } }
                val cached = store.initialState()
                assertEquals(initial.goal, cached.goal)
                assertEquals(expectedPlan, cached.plan)
                val otherHost = store.restoreThread(cached.copy(activeServerId = "other-host"), "same-id")
                assertNull(otherHost.plan)
                assertNull(otherHost.goal)
                peer.notify("thread/goal/updated", JSONObject(params.toString()).put("goal", peer.goal.put("status", "complete")))
                withTimeout(10_000) { session.state.first { it.goal?.status == "complete" } }
                peer.notify("thread/goal/cleared", params)
                withTimeout(10_000) { session.state.first { it.goal == null } }
                val cleared = store.initialState()
                assertNull(cleared.goal)
                assertEquals(expectedPlan, cleared.plan)
                val proposal = JSONObject().put("type", "plan").put("id", "proposal").put("text", "## Next steps")
                peer.notify("item/completed", JSONObject(params.toString()).put("item", proposal))
                withTimeout(10_000) { session.state.first { it.plan?.markdown == "## Next steps" } }
                assertEquals(expectedPlan.copy(markdown = "## Next steps"), store.initialState().plan)
            }
        }

    @Test
    fun completedAgentActivityRefreshesTheActiveThreadDescendants() =
        runBlocking {
            withRestoredThread { session, peer, _ ->
                val activity =
                    JSONObject()
                        .put("id", "started")
                        .put("type", "subAgentActivity")
                        .put("kind", "started")
                        .put("agentThreadId", "child")
                        .put("agentPath", "root/builder")
                peer.agent = JSONObject().put("id", "child").put("parentThreadId", "same-id").put("agentNickname", "Builder")
                peer.notify(
                    "item/completed",
                    JSONObject().put("threadId", "same-id").put("turnId", "turn").put("item", activity),
                )
                val updated =
                    withTimeout(10_000) {
                        session.state.first { it.items.any { item -> item.id == "started" } && it.descendantsOf("same-id").isNotEmpty() }
                    }
                assertEquals("Builder", updated.descendantsOf("same-id").single().agentName)
                assertEquals("root/builder", updated.items.single().text)
            }
        }

    @Test
    fun liveSettingsAndCatalogFollowTheSelectedThreadProvider() =
        runBlocking {
            withRestoredThread { session, peer, _ ->
                val settings =
                    JSONObject()
                        .put("modelProvider", "custom")
                        .put("model", "test-model")
                        .put("effort", "high")
                        .put("collaborationMode", JSONObject().put("mode", "plan"))
                peer.notify("thread/settings/updated", JSONObject().put("threadId", "same-id").put("threadSettings", settings))
                val current = withTimeout(10_000) { session.state.first { it.models.singleOrNull()?.id == "test-model" } }
                assertEquals("test-model", current.selectedModel)
                assertEquals("high", current.selectedEffort)
                assertEquals(true, current.planMode)
                peer.catalogModel = "new-model"
                peer.notify("model/list/changed", JSONObject().put("modelProvider", "custom"))
                withTimeout(10_000) { session.state.first { it.models.singleOrNull()?.id == "new-model" } }
            }
        }

    @Test
    fun planCommandsSelectTheModeOfTheOutgoingTurn() =
        runBlocking {
            withRestoredThread { session, peer, _ ->
                assertFalse(peer.resumeConfig.has("tools.update_plan.enabled"))
                withContext(Dispatchers.Main) {
                    session.updateDraft("/plan")
                    session.sendDraft("summary-host", "same-id")
                    assertEquals(true, session.state.value.planMode)
                    assertEquals("", session.state.value.draft)
                    session.updateDraft("/plan")
                    session.sendDraft("summary-host", "same-id")
                    assertEquals(false, session.state.value.planMode)
                    assertTrue(peer.turns.isEmpty())
                    session.updateDraft("/plan Map the project")
                    session.sendDraft("summary-host", "same-id")
                }
                withTimeout(10_000) { session.state.first { it.activeTurnId == "turn-1" && !it.busy } }
                val first = peer.turns.single()
                assertEquals("plan", first.getJSONObject("collaborationMode").getString("mode"))
                assertEquals("Map the project", first.getJSONArray("input").getJSONObject(0).getString("text"))
                peer.notify(
                    "turn/completed",
                    JSONObject().put("threadId", "same-id").put("turn", JSONObject().put("id", "turn-1").put("status", "completed")),
                )
                withTimeout(10_000) { session.state.first { it.activeTurnId == null } }
                withContext(Dispatchers.Main) {
                    session.updateDraft("/plan")
                    session.sendDraft("summary-host", "same-id")
                    assertEquals(false, session.state.value.planMode)
                    assertEquals(1, peer.turns.size)
                    session.updateDraft("Make the changes")
                    session.sendDraft("summary-host", "same-id")
                }
                withTimeout(10_000) { session.state.first { it.activeTurnId == "turn-2" && !it.busy } }
                assertEquals(
                    "default",
                    peer.turns
                        .last()
                        .getJSONObject("collaborationMode")
                        .getString("mode"),
                )
                assertEquals(
                    "Make the changes",
                    peer.turns
                        .last()
                        .getJSONArray("input")
                        .getJSONObject(0)
                        .getString("text"),
                )
                withContext(Dispatchers.Main) { session.newThread() }
                withTimeout(10_000) { session.state.first { it.selectedThreadId == "new-id" && !it.busy } }
                assertFalse(peer.startConfig.has("tools.update_plan.enabled"))
            }
        }

    private suspend fun withRestoredThread(block: suspend (CodexSession, RpcPeer, ConnectionStore) -> Unit) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FixtureApplication
        val preferences = app.getSharedPreferences("connection", Context.MODE_PRIVATE)
        val previousCatalog = preferences.getString("catalog", null)
        val account = SshAccount("summary-account", "Fixture")
        val server = RemoteServer("summary-host", "Fixture", SshProfile("fixture", username = ""), account.id)
        val project = ProjectWorkspace("summary-project", server.id, "Work", "/work")
        val store = ConnectionStore(app)
        store.saveCatalog(
            ClientState(
                servers = listOf(server),
                sshAccounts = listOf(account),
                projects = listOf(project),
                activeServerId = server.id,
                selectedProjectId = project.id,
                selectedThreadId = "same-id",
            ),
        )
        app.sshAccountVault.seal(account) { SshIdentity("fixture", SshCredentials(password = "test")) }
        val peer = RpcPeer(server.id)
        val session = CodexSession(app, connectTransport = { _, _ -> peer.connection }, prepareConnection = {})
        try {
            withContext(Dispatchers.Main) { session.restoreConnections() }
            withTimeout(10_000) { session.state.first { it.goal != null && !it.busy } }
            block(session, peer, store)
        } finally {
            withContext(Dispatchers.Main) { session.disconnectAll() }
            store.removeThreadData(server.id)
            preferences.edit { putString("catalog", previousCatalog) }
            app.sshAccountVault.remove(account.id)
        }
    }

    private class RpcPeer(
        host: String,
        onRequest: (String) -> Unit = {},
    ) {
        private val input = PipedInputStream(4096)
        private val peer = DataOutputStream(PipedOutputStream(input))
        private val thread = JSONObject().put("id", "same-id").put("name", host).put("cwd", "/work")

        @Volatile var directoryRead = ""

        @Volatile var catalogModel = "test-model"

        @Volatile var agent: JSONObject? = null

        @Volatile var holdResume: CompletableDeferred<JSONObject>? = null
        val turns = mutableListOf<JSONObject>()
        lateinit var resumeConfig: JSONObject
        lateinit var startConfig: JSONObject
        val goal =
            JSONObject()
                .put("threadId", "same-id")
                .put("objective", "Finish the fixture")
                .put("status", "active")
                .put("tokensUsed", 29)
                .put("tokenBudget", 100)
                .put("timeUsedSeconds", 8)
                .put("createdAt", 1)
                .put("updatedAt", 2)
        private val output =
            object : ByteArrayOutputStream() {
                override fun flush() {
                    val frame = DataInputStream(toByteArray().inputStream())
                    reset()
                    val opcode = frame.readUnsignedByte() and 15
                    if (opcode != 1) return
                    val shortLength = frame.readUnsignedByte() and 127
                    val length = if (shortLength == 126) frame.readUnsignedShort() else shortLength
                    val mask = ByteArray(4).also(frame::readFully)
                    val bytes = ByteArray(length).also(frame::readFully)
                    for (i in bytes.indices) bytes[i] = (bytes[i].toInt() xor mask[i % 4].toInt()).toByte()
                    val request = JSONObject(bytes.decodeToString())
                    if (!request.has("id")) return
                    onRequest(request.getString("method"))
                    val result =
                        when (request.getString("method")) {
                            "fs/readDirectory" -> {
                                directoryRead = request.getJSONObject("params").getString("path")
                                val entries = JSONArray()
                                if (directoryRead == "/home/fixture") {
                                    for (name in listOf("Zoo", ".settings", "My Files", "app", "readme.md")) {
                                        entries.put(JSONObject().put("fileName", name).put("isDirectory", name != "readme.md"))
                                    }
                                }
                                JSONObject().put("entries", entries)
                            }

                            "model/list" -> {
                                val data = JSONArray()
                                if (request.getJSONObject("params").optString("modelProvider") == "custom") {
                                    data.put(JSONObject().put("model", catalogModel))
                                }
                                JSONObject().put("data", data)
                            }

                            "thread/list" -> {
                                val data = JSONArray()
                                if (request.getJSONObject("params").optString("ancestorThreadId") == "same-id") {
                                    agent?.let { data.put(it) }
                                } else {
                                    data.put(thread)
                                }
                                JSONObject().put("data", data)
                            }

                            "thread/resume" -> {
                                resumeConfig = request.getJSONObject("params").optJSONObject("config") ?: JSONObject()
                                JSONObject()
                                    .put(
                                        "thread",
                                        thread,
                                    ).put("model", "fixture-model")
                                    .put("initialTurnsPage", JSONObject().put("data", JSONArray()))
                            }

                            "thread/start" -> {
                                startConfig = request.getJSONObject("params").optJSONObject("config") ?: JSONObject()
                                JSONObject().put("thread", JSONObject(thread.toString()).put("id", "new-id")).put("model", "fixture-model")
                            }

                            "turn/start" -> {
                                turns += request.getJSONObject("params")
                                JSONObject().put("turn", JSONObject().put("id", "turn-${turns.size}").put("status", "inProgress"))
                            }

                            "thread/goal/get" -> {
                                JSONObject().put("goal", goal)
                            }

                            else -> {
                                JSONObject()
                            }
                        }
                    val response = JSONObject().put("id", request.get("id")).put("result", result)
                    if (request.getString("method") == "thread/resume" && holdResume?.complete(response) == true) return
                    send(response)
                }
            }
        val connection = WebSocketConnection(input, output, peer::close)

        fun notify(
            method: String,
            params: JSONObject,
        ) = send(JSONObject().put("method", method).put("params", params))

        @Synchronized
        fun send(message: JSONObject) {
            val response = message.toString().encodeToByteArray()
            peer.writeByte(0x81)
            if (response.size < 126) {
                peer.writeByte(response.size)
            } else {
                peer.writeByte(126)
                peer.writeShort(response.size)
            }
            peer.write(response)
            peer.flush()
        }
    }
}
