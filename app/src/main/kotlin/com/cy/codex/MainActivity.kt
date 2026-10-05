package com.cy.codex

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cy.codex.state.CodexViewModel
import com.cy.codex.ui.screen.MainScreen
import com.cy.codex.ui.theme.CodexTheme
import top.yukonga.miuix.kmp.basic.Scaffold

class MainActivity : ComponentActivity() {
    private val client by viewModels<CodexViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        setContent {
            CodexTheme(dynamicColor = false) {
                val state by client.state.collectAsStateWithLifecycle()
                Scaffold { MainScreen(state = state, actions = client) }
            }
        }
    }
}
