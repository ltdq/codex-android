package com.cy.codex

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.state.ClientState
import com.cy.codex.state.InputQuestion
import com.cy.codex.state.PendingApproval
import com.cy.codex.state.ThreadSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionNotificationsTest {
    @Test
    fun connectionSummaryCountsEachAgentOnceOnTheConnectedServer() {
        fun thread(
            id: String,
            status: String,
            server: String = "here",
        ) = ThreadSummary(id, "", "", "", status, server)
        val request = PendingApproval("1", "pending", "", "", "")
        val state =
            ClientState(
                activeServerId = "here",
                selectedThreadId = "main",
                activeTurnId = "turn",
                loadedThreadStatuses =
                    mapOf(
                        "main" to "active",
                        "worker" to "active",
                        "pending" to "active",
                        "question" to "waitingOnUserInput",
                        "outside-list" to "active",
                    ),
                threads =
                    listOf(
                        thread("main", "active"),
                        thread("worker", "active"),
                        thread("pending", "active"),
                        thread("question", "waitingOnUserInput"),
                        thread("idle", "idle"),
                        thread("elsewhere", "active", "other"),
                    ),
                approvals = listOf(request, request.copy(id = "2")),
            )
        assertEquals(AgentActivity(3, 2), state.agentActivity())
    }

    @Test
    fun concurrentRequestsHavePrivateAlertsWithSeparateDestinationsAndLifetimes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val manager = context.getSystemService(NotificationManager::class.java)
        val notifications = SessionNotifications(context)
        val approval = PendingApproval("1", "thread-A", "item/commandExecution/requestApproval", "private command", "private path")
        val question =
            PendingApproval(
                "\"request/2\"",
                "thread-B",
                "item/tool/requestUserInput",
                "private prompt",
                "private details",
                listOf(InputQuestion("q", "header", "private question")),
            )
        val state = ClientState(activeServerId = "notification-test", approvals = listOf(approval, question))

        fun active() = manager.activeNotifications.associateBy { it.tag }

        fun await(condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 5000
            while (!condition() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(25)
            assertTrue(condition())
        }
        try {
            notifications.syncRequests(state.activeServerId, state.approvals)
            val targets = state.approvals.map { RequestTarget("notification-test", it.threadId, it.id).uri(context).toString() }
            await { active().keys.containsAll(targets) }
            val entries = targets.map { active().getValue(it).notification }
            assertNotEquals(entries[0].contentIntent, entries[1].contentIntent)
            for ((index, notification) in entries.withIndex()) {
                assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
                assertEquals(context.getString(R.string.notification_review), notification.extras.getCharSequence(Notification.EXTRA_TEXT))
                val intent = Intent(context, MainActivity::class.java).setAction(RequestTarget.ACTION).setData(Uri.parse(targets[index]))
                val pending = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)
                assertEquals(pending, notification.contentIntent)
                val target = requireNotNull(RequestTarget.from(intent))
                assertEquals(state.approvals[index], target.resolve(state))
                assertNull(target.resolve(state.copy(activeServerId = "another-server")))
            }
            notifications.syncRequests(state.activeServerId, listOf(question))
            await { targets[0] !in active() && targets[1] in active() }
        } finally {
            notifications.syncRequests(null, emptyList())
        }
        await { manager.activeNotifications.none { it.tag?.contains("notification-test") == true } }
    }
}
