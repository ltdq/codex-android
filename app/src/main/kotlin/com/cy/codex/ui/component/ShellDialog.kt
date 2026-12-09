package com.cy.codex.ui.component

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.cy.codex.ui.styles.CardCornerRadius
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog

@Composable
internal fun ShellDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    backdrop: Backdrop?,
    title: String? = null,
    summary: String? = null,
    content: @Composable () -> Unit,
) {
    GlassDialog(
        show = show,
        onDismissRequest = onDismissRequest,
        backdrop = backdrop,
        modifier =
            Modifier.windowInsetsPadding(
                WindowInsets.systemBarsIgnoringVisibility.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
        defaultWindowInsetsPadding = false,
        cornerRadius = CardCornerRadius,
        title = title,
        summary = summary,
        content = content,
    )
}
