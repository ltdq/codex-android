package com.cy.codex

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.cy.codex.state.ClientState
import com.cy.codex.state.PendingApproval

internal data class RequestTarget(
    val serverId: String,
    val threadId: String,
    val requestId: String,
) {
    fun resolve(state: ClientState): PendingApproval? =
        if (state.activeServerId == serverId) state.approvals.find { it.id == requestId && it.threadId == threadId } else null

    fun uri(context: Context): Uri =
        Uri
            .Builder()
            .scheme("codex-request")
            .authority(context.packageName)
            .appendPath(serverId)
            .appendPath(requestId)
            .appendQueryParameter("thread", threadId)
            .build()

    companion object {
        const val ACTION = "com.cy.codex.OPEN_REQUEST"

        fun from(intent: Intent): RequestTarget? {
            if (intent.action != ACTION) return null
            val data = intent.data ?: return null
            val path = data.pathSegments
            if (path.size != 2) return null
            return RequestTarget(path[0], data.getQueryParameter("thread") ?: return null, path[1])
        }
    }
}
