package com.cy.codex

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import com.cy.codex.state.CodexSession
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first

class CodexApplication : Application() {
    val session by lazy { CodexSession(this) }
    internal val localNetworkPermission by lazy { LocalNetworkPermission(this) }
    internal val notifications by lazy { SessionNotifications(this) }

    internal suspend fun awaitNetwork() {
        val networks = getSystemService(ConnectivityManager::class.java)
        if (networks.activeNetwork != null) return
        callbackFlow {
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        trySend(Unit)
                    }
                }
            networks.registerDefaultNetworkCallback(callback)
            awaitClose { networks.unregisterNetworkCallback(callback) }
        }.first()
    }

    override fun onCreate() {
        super.onCreate()
        notifications.clearObsoleteRequests()
    }
}
