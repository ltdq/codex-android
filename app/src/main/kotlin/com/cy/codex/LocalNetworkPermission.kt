package com.cy.codex

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class LocalNetworkPermission(
    private val context: Context,
) {
    private val preferences = context.getSharedPreferences("network_access", Context.MODE_PRIVATE)
    private val prompt = MutableStateFlow(false)
    val shouldPrompt = prompt.asStateFlow()
    private var result: CompletableDeferred<Unit>? = null

    suspend fun beforeFirstConnection() {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED ||
            preferences.getBoolean("requested", false)
        ) {
            return
        }
        val pending =
            result ?: CompletableDeferred<Unit>().also {
                result = it
                prompt.value = true
            }
        // Public SSH hosts remain reachable when the user declines local network access.
        pending.await()
    }

    fun promptLaunched() {
        prompt.value = false
    }

    fun answered() {
        preferences.edit { putBoolean("requested", true) }
        result?.complete(Unit)
        result = null
    }
}
