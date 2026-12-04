package com.cy.codex

import android.Manifest
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class RemoteSessionTest {
    @Test
    fun sendResumeRenameAndArchiveOnFixture() {
        val args = InstrumentationRegistry.getArguments()
        val host = args.getString("fixtureHost")
        assumeNotNull(host)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as CodexApplication
        val session = app.session
        val profile = SshProfile(requireNotNull(host), args.getString("fixturePort")!!.toInt(), args.getString("fixtureUser")!!)
        val expected = args.getString("fixtureReply")!!
        val cwd = args.getString("fixtureDirectory")!!
        val key = File(app.cacheDir, "fixture-ssh-key").readBytes()
        for (permission in listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_LOCAL_NETWORK)) {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, permission)
        }

        fun awaitState(predicate: (ClientState) -> Boolean): ClientState =
            runBlocking {
                try {
                    withTimeout(60000) { session.state.first(predicate) }
                } catch (failure: Exception) {
                    val state = session.state.value
                    throw AssertionError(
                        "connection=${state.connection}, busy=${state.busy}, turn=${state.executionStatus}, error=${state.error}",
                        failure,
                    )
                }
            }

        fun act(block: () -> Unit) = instrumentation.runOnMainSync { block() }
        val previous =
            session.state.value.servers
                .map { it.id }
                .toSet()
        var fixtureServer: String? = null
        // HyperOS blocks background Activity starts by the instrumentation UID.
        val launch = instrumentation.uiAutomation.executeShellCommand("am start -W -n ${app.packageName}/${MainActivity::class.java.name}")
        ParcelFileDescriptor.AutoCloseInputStream(launch).bufferedReader().use { reader ->
            val result = reader.readText()
            assertTrue(result, "Status: ok" in result)
        }
        run {
            try {
                act { session.saveServer(null, "Integration fixture", profile, "", key, args.getString("fixturePassphrase").orEmpty()) }
                val server = awaitState { !it.busy && it.servers.any { s -> s.id !in previous } }.servers.single { it.id !in previous }
                fixtureServer = server.id
                act { session.connectServer(server.id) }
                val challenge = awaitState { it.hostChallenge != null }.hostChallenge!!
                assertEquals(args.getString("fixtureFingerprint"), challenge.fingerprint)
                act { session.trustHost() }
                awaitState { it.connection == ConnectionStatus.CONNECTED && !it.busy }
                act { session.createProject(server.id, "Fixture", cwd, true) }
                val thread = awaitState { !it.busy && it.selectedThreadId != null }.selectedThreadId!!
                val turns = args.getString("fixtureTurns")?.toInt() ?: 1
                repeat(turns) { index ->
                    val prompt = "Fixture round ${index + 1}"
                    act {
                        session.updateDraft(prompt)
                        session.send(prompt)
                    }
                    awaitState { state ->
                        state.executionStatus == "completed" && !state.busy && state.activeTurnId == null &&
                            state.items.count { item -> item.kind == "agentMessage" && expected in item.text } == index + 1
                    }
                }
                act { session.renameThread("Fixture history") }
                awaitState { !it.busy && it.threads.any { t -> t.id == thread && t.title == "Fixture history" } }
                act {
                    session.updateDraft("unsent fixture draft")
                    session.disconnect()
                    session.connectServer(server.id)
                }
                awaitState {
                    it.connection == ConnectionStatus.CONNECTED && it.selectedThreadId == thread && !it.busy && it.items.isNotEmpty()
                }
                assertEquals("unsent fixture draft", session.state.value.draft)
                if (turns > 20) {
                    assertTrue(session.state.value.hasOlder)
                    act { session.loadOlder() }
                    awaitState { !it.busy && !it.hasOlder }
                }
                assertEquals(
                    turns,
                    session.state.value.items
                        .count { it.kind == "agentMessage" && expected in it.text },
                )
                assertTrue(
                    session.state.value.items
                        .any { it.kind == "userMessage" && it.text == "Fixture round 1" },
                )
                act { session.archiveThread() }
                awaitState { !it.busy && it.selectedThreadId == null && it.threads.none { t -> t.id == thread } }
            } finally {
                act {
                    session.disconnect()
                    fixtureServer?.let { session.removeServer(it) }
                }
            }
        }
    }
}
