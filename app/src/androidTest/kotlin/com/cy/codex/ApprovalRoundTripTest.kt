package com.cy.codex

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.ui.startForegroundActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ApprovalRoundTripTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun await(
        reason: String,
        predicate: () -> Boolean,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 30000
        while (!predicate() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100)
        assertTrue(reason, predicate())
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).use { descriptor ->
            android.os.ParcelFileDescriptor
                .AutoCloseInputStream(descriptor)
                .copyTo(java.io.OutputStream.nullOutputStream())
        }
    }

    private fun openFromShade(
        context: Context,
        title: Int,
    ) {
        val automation = instrumentation.uiAutomation
        automation.serviceInfo =
            automation.serviceInfo.apply {
                flags =
                    flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            }
        shell("am start -W -a android.intent.action.MAIN -c android.intent.category.HOME")
        automation.waitForIdle(200, 5000)
        var lastExpansion = 0L

        fun findLabel(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.text?.toString() == context.getString(title) && node.isVisibleToUser) return node
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { child -> findLabel(child)?.let { return it } }
            }
            return null
        }
        await("open the request from the system notification shade") {
            if (automation.rootInActiveWindow?.packageName == context.packageName) return@await true
            val now = SystemClock.elapsedRealtime()
            if (now - lastExpansion < 1200) return@await false
            lastExpansion = now
            val label =
                automation.windows
                    .asSequence()
                    .mapNotNull { it.root }
                    .filter { it.packageName?.toString() == "com.android.systemui" }
                    .firstNotNullOfOrNull(::findLabel)
            if (label == null) {
                shell("cmd statusbar expand-notifications")
            } else {
                // On grouped notifications the first tap can expand the group in place.
                val bounds = Rect().also(label::getBoundsInScreen)
                shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
            }
            false
        }
    }

    @Test
    fun openingSystemAlertsRoutesAnswersToOriginalRequests() {
        val args = InstrumentationRegistry.getArguments()
        val port = args.getString("approvalFixturePort")?.toInt()
        assumeNotNull(port)
        val app = instrumentation.targetContext.applicationContext as CodexApplication
        val session = app.session
        val manager = app.getSystemService(NotificationManager::class.java)

        fun pendingAlerts() =
            manager.activeNotifications.count {
                it.notification.channelId == SessionNotifications.REQUEST_CHANNEL && it.tag?.startsWith("codex-request://") == true
            }
        val profile =
            SshProfile(
                "127.0.0.1",
                requireNotNull(port),
                args.getString("approvalFixtureUser")!!,
                codexCommand = args.getString("approvalFixtureCommand")!!,
            )
        val key = File(app.cacheDir, "notification-fixture-key-$port").readBytes()
        for (permission in listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.ACCESS_LOCAL_NETWORK)) {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, permission)
        }

        fun act(block: () -> Unit) = instrumentation.runOnMainSync { block() }

        fun click(label: String) {
            val button = hasText(label) and hasClickAction()
            compose.waitUntil(10000) { compose.onAllNodes(button).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty() }
            compose.onNode(button).performSemanticsAction(SemanticsActions.OnClick)
        }
        val activity = startForegroundActivity(MainActivity::class.java)
        try {
            act { session.connect(profile, "/fixture", "", key, "") }
            await("fingerprint challenge") { session.state.value.hostChallenge != null }
            assertEquals(
                args.getString("approvalFixtureFingerprint"),
                session.state.value.hostChallenge
                    ?.fingerprint,
            )
            act { session.trustHost() }
            await("two pending requests on connected SSH") {
                session.state.value.connection == ConnectionStatus.CONNECTED && session.state.value.approvals.size == 2 &&
                    session.state.value.agentActivity() == AgentActivity(2, 3) && pendingAlerts() == 2
            }
            openFromShade(app, R.string.notification_approval)
            click(app.getString(R.string.approval_decline))
            await("only the question remains") { session.state.value.approvals.size == 1 && pendingAlerts() == 1 }
            openFromShade(app, R.string.notification_input)
            click("Preview")
            click(app.getString(R.string.approval_submit))
            await("fixture verified both exact JSON replies and alerts cleared") {
                session.state.value.threads
                    .any { it.id == "round-trip-ok" } &&
                    session.state.value.approvals
                        .isEmpty() &&
                    session.state.value.agentActivity() == AgentActivity(1, 0) && pendingAlerts() == 0
            }
        } finally {
            act {
                activity.finish()
                session.disconnect()
                assertTrue(
                    session.state.value.loadedThreadStatuses
                        .isEmpty(),
                )
                session.state.value.servers
                    .find { it.profile.host == profile.host && it.profile.port == port }
                    ?.let { session.removeServer(it.id) }
            }
        }
    }
}
