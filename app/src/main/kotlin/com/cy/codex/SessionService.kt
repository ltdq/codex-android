package com.cy.codex

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import com.cy.codex.state.ClientState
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
        var lastStatus =
            app.session.state.value
                .serviceStatus()
        startForeground(SessionNotifications.CONNECTION_ID, lastStatus.notification())
        if (intent?.action == DISCONNECT) app.session.disconnectAll()
        observer?.cancel()
        observer =
            scope.launch {
                app.session.state
                    .map { it.serviceStatus() }
                    .distinctUntilChanged()
                    .collect { status ->
                        app.notifications.syncRequests(status.serverId, status.approvals)
                        if (status.connection == ConnectionStatus.DISCONNECTED ||
                            status.connection == ConnectionStatus.VERIFYING_HOST
                        ) {
                            stopSelfResult(startId)
                        } else if (lastStatus != status) {
                            lastStatus = status
                            getSystemService(NotificationManager::class.java)
                                .notify(
                                    SessionNotifications.CONNECTION_ID,
                                    status.notification(),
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
        val connection: ConnectionStatus,
        val host: String,
        val activity: AgentActivity,
        val serverId: String?,
        val approvals: List<PendingApproval>,
    )

    private fun ClientState.serviceStatus(): SessionStatus {
        val background =
            if (connection == ConnectionStatus.CONNECTED || connection == ConnectionStatus.CONNECTING) {
                null
            } else {
                servers.firstOrNull { backgroundConnections[it.id] == ConnectionStatus.CONNECTED }
                    ?: servers.firstOrNull { backgroundConnections[it.id] == ConnectionStatus.CONNECTING }
            }
        return SessionStatus(
            background?.let { connectionFor(it.id) } ?: connection,
            background?.profile?.host ?: profile.host,
            agentActivity(),
            activeServerId,
            approvals,
        )
    }

    private fun SessionStatus.notification() = app.notifications.connection(connection, host, activity)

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
