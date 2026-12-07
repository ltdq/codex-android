package com.cy.codex.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun DialogAction(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    role: GlassDialogButtonRole = GlassDialogButtonRole.Normal,
) {
    GlassDialogButton(onClick, modifier = Modifier.fillMaxWidth(), enabled = enabled, role = role) {
        Text(text, style = MiuixTheme.textStyles.button, textAlign = TextAlign.Center)
    }
}
