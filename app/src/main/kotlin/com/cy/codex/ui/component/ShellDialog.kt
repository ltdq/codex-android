package com.cy.codex.ui.component

import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.cy.codex.ui.styles.shellWindowInsets
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog

@Composable
internal fun ShellDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    backdrop: Backdrop?,
    title: String? = null,
    summary: String? = null,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    GlassDialog(
        show = show,
        onDismissRequest = onDismissRequest,
        backdrop = backdrop,
        modifier =
            Modifier.windowInsetsPadding(
                shellWindowInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
        defaultWindowInsetsPadding = false,
        onDismissFinished = onDismissFinished,
        title = title,
        summary = summary,
        content = content,
    )
}

// GlassDialog still needs its content while the model has already dismissed the request.
@Composable
internal fun <T : Any> DialogTarget(
    target: T?,
    content: @Composable (value: T, show: Boolean, onDismissFinished: () -> Unit) -> Unit,
) {
    var previous by remember { mutableStateOf<T?>(null) }
    if (target != null) SideEffect { previous = target }
    val value = target ?: previous ?: return
    content(value, target != null) { previous = null }
}
