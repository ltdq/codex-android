package com.cy.codex

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.PendingApproval
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class SessionService : Service() {
    private val app get() = application as CodexApplication
    private val scope = CoroutineScope(Dispatchers.Main.immediate + Job())
    private var observer: Job? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val initial = app.session.state.value
        var lastConnection = initial.connection to initial.profile.host
        startForeground(SessionNotifications.CONNECTION_ID, app.notifications.connection(lastConnection.first, lastConnection.second))
        if (intent?.action == DISCONNECT) app.session.disconnect()
        observer?.cancel()
        observer =
            scope.launch {
                app.session.state
                    .map { SessionStatus(it.connection to it.profile.host, it.activeServerId, it.approvals) }
                    .distinctUntilChanged()
                    .collect { status ->
                        app.notifications.syncRequests(status.serverId, status.approvals)
                        if (status.connection.first == ConnectionStatus.DISCONNECTED ||
                            status.connection.first == ConnectionStatus.VERIFYING_HOST
                        ) {
                            stopSelfResult(startId)
                        } else if (lastConnection != status.connection) {
                            lastConnection = status.connection
                            getSystemService(NotificationManager::class.java)
                                .notify(
                                    SessionNotifications.CONNECTION_ID,
                                    app.notifications.connection(lastConnection.first, lastConnection.second),
                                )
                        }
                    }
            }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        app.notifications.syncRequests(null, emptyList())
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private data class SessionStatus(
        val connection: Pair<ConnectionStatus, String>,
        val serverId: String?,
        val approvals: List<PendingApproval>,
    )

    companion object {
        private const val DISCONNECT = "com.cy.codex.DISCONNECT"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, SessionService::class.java))
        }

        internal fun disconnectIntent(context: Context): PendingIntent =
            PendingIntent.getService(
                context,
                0,
                Intent(context, SessionService::class.java).setAction(DISCONNECT),
                PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
