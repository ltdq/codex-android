package com.cy.codex

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.PendingApproval

internal data class AgentActivity(
    val working: Int,
    val waiting: Int,
)

internal fun ClientState.agentActivity(): AgentActivity {
    val waiting = approvals.mapTo(mutableSetOf()) { it.threadId }
    val working = mutableSetOf<String>()
    if (activeTurnId != null) selectedThreadId?.let(working::add)
    for ((id, status) in loadedThreadStatuses) {
        when (status) {
            "waitingOnApproval", "waitingOnUserInput" -> waiting.add(id)
            "active", "inProgress", "running" -> working.add(id)
        }
    }
    return AgentActivity(working.count { it !in waiting }, waiting.size)
}

internal class SessionNotifications(
    private val context: Context,
) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var posted = emptySet<String>()

    init {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CONNECTION_CHANNEL,
                    context.getString(R.string.notification_connection_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ),
                NotificationChannel(
                    REQUEST_CHANNEL,
                    context.getString(R.string.notification_request_channel),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            ),
        )
    }

    fun clearObsoleteRequests() {
        manager.activeNotifications.filter { it.id == REQUEST_ID }.forEach { manager.cancel(it.tag, it.id) }
    }

    fun connection(
        status: ConnectionStatus,
        host: String,
        activity: AgentActivity,
    ): Notification =
        Notification
            .Builder(context, CONNECTION_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                context
                    .getString(
                        if (status == ConnectionStatus.CONNECTED) R.string.notification_connected else R.string.notification_connecting,
                    ),
            ).setSubText(host)
            .setContentText(
                if (status == ConnectionStatus.CONNECTED) {
                    context.getString(R.string.notification_agent_activity, activity.working, activity.waiting)
                } else {
                    host
                },
            ).setContentIntent(openActivity())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                Notification.Action
                    .Builder(null, context.getString(R.string.connection_disconnect), SessionService.disconnectIntent(context))
                    .build(),
            ).build()

    fun syncRequests(
        serverId: String?,
        approvals: List<PendingApproval>,
    ) {
        val current = mutableSetOf<String>()
        if (serverId != null && approvals.isNotEmpty() && manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(REQUEST_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        ) {
            for (request in approvals) {
                val uri = RequestTarget(serverId, request.threadId, request.id).uri(context)
                val tag = uri.toString()
                current += tag
                if (tag in posted) continue
                val title = if (request.questions.isEmpty()) R.string.notification_approval else R.string.notification_input
                manager.notify(
                    tag,
                    REQUEST_ID,
                    Notification
                        .Builder(context, REQUEST_CHANNEL)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setContentTitle(context.getString(title))
                        .setContentText(context.getString(R.string.notification_review))
                        .setContentIntent(openActivity(uri))
                        .setVisibility(Notification.VISIBILITY_PRIVATE)
                        .setOnlyAlertOnce(true)
                        .build(),
                )
            }
        }
        (posted - current).forEach { manager.cancel(it, REQUEST_ID) }
        posted = current
    }

    private fun openActivity(request: Uri? = null): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (request != null) intent.setAction(RequestTarget.ACTION).setData(request)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    companion object {
        const val CONNECTION_ID = 1
        const val REQUEST_CHANNEL = "requests"
        private const val REQUEST_ID = 2
        private const val CONNECTION_CHANNEL = "ssh"
    }
}
