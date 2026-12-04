package com.cy.codex

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ConnectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket

@RunWith(AndroidJUnit4::class)
class SessionServiceTest {
    @Test
    fun sshSurvivesActivityDestructionAndNotificationCanDisconnect() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as CodexApplication
        val manager = app.getSystemService(NotificationManager::class.java)
        for (permission in listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_LOCAL_NETWORK)) {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, permission)
        }

        fun notification() = manager.activeNotifications.firstOrNull { it.id == SessionNotifications.CONNECTION_ID }?.notification

        fun await(condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 10000
            while (!condition() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
            assertTrue(condition())
        }
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 20000
            val profile = SshProfile("127.0.0.1", server.localPort, "background-test")
            try {
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    lateinit var activity: MainActivity
                    scenario.onActivity { activity = it }
                    activity.runOnUiThread { app.session.connect(profile, "/", "fixture", null, "") }
                    server.accept().use { peer ->
                        await { notification() != null }
                        activity.runOnUiThread { activity.finish() }
                        await { activity.isDestroyed }
                        // The fixture holds SSH key exchange open while the activity is destroyed.
                        assertEquals(ConnectionStatus.CONNECTING, app.session.state.value.connection)
                        val sessionNotice = requireNotNull(notification())
                        assertTrue(sessionNotice.flags and Notification.FLAG_FOREGROUND_SERVICE != 0)
                        sessionNotice.actions
                            .single()
                            .actionIntent
                            .send()
                        await { app.session.state.value.connection == ConnectionStatus.DISCONNECTED && notification() == null }
                        peer.soTimeout = 5000
                        peer.getInputStream().readBytes()
                    }
                }
            } finally {
                instrumentation.runOnMainSync {
                    app.session.disconnect()
                    app.session.state.value.servers
                        .find { it.profile == profile }
                        ?.let { app.session.removeServer(it.id) }
                }
            }
        }
    }
}
