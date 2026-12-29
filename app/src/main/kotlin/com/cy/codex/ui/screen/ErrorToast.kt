package com.cy.codex.ui.screen

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun rememberErrorToast(): (String) -> Unit {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        { message -> Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }
}
