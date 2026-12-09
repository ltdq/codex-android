package com.cy.codex

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.screen.ApprovalPanel
import com.cy.codex.ui.screen.MainScreen
import com.cy.codex.ui.theme.CodexTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold

class MainActivity : ComponentActivity() {
    private val app get() = application as CodexApplication
    private var requestTarget by mutableStateOf<RequestTarget?>(null)
    private val localNetworkPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            app.localNetworkPermission.answered()
        }
    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            syncRequestNotifications()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        showRequest(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                app.localNetworkPermission.shouldPrompt.collect { prompt ->
                    if (prompt) {
                        app.localNetworkPermission.promptLaunched()
                        localNetworkPermission.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                app.session.state.first { it.connection == ConnectionStatus.CONNECTED }
                val preferences = getSharedPreferences("notification_settings", MODE_PRIVATE)
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                    !preferences.getBoolean("requested", false)
                ) {
                    preferences.edit { putBoolean("requested", true) }
                    requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        setContent {
            CodexTheme(dynamicColor = false) {
                val state by app.session.state.collectAsStateWithLifecycle()
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    app.session.restoreConnections()
                }
                Scaffold {
                    MainScreen(state = state, actions = app.session)
                    requestTarget?.let { target ->
                        val request = target.resolve(state)
                        if (request != null) {
                            ShellDialog(show = true, onDismissRequest = ::closeRequest, backdrop = null) {
                                ApprovalPanel(state, app.session, request)
                            }
                        } else {
                            LaunchedEffect(target) { closeRequest() }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.accountAuthentication.attach(this)
    }

    override fun onStop() {
        app.accountAuthentication.detach(this)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showRequest(intent)
    }

    override fun onResume() {
        super.onResume()
        syncRequestNotifications()
    }

    private fun syncRequestNotifications() {
        val state = app.session.state.value
        app.notifications.syncRequests(state.activeServerId, state.approvals)
    }

    private fun showRequest(intent: Intent) {
        val target = RequestTarget.from(intent) ?: return
        if (target.resolve(app.session.state.value) != null) {
            requestTarget = target
        } else {
            closeRequest()
            Toast.makeText(this, R.string.notification_expired, Toast.LENGTH_SHORT).show()
        }
    }

    private fun closeRequest() {
        requestTarget = null
        intent.action = null
        intent.data = null
    }
}
