package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.component.focusedImePadding
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ThreadActionDialog(
    show: Boolean,
    operation: ThreadAction,
    thread: ThreadSummary,
    enabled: Boolean,
    actions: ClientActions,
    backdrop: Backdrop?,
    onDismiss: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    val title = thread.title
    val renameLabel = stringResource(R.string.conversation_rename)
    val archiveLabel = stringResource(R.string.conversation_archive)
    val rename = operation == ThreadAction.Rename
    val name = rememberTextFieldState(title)
    ShellDialog(
        show = show,
        onDismissFinished = onDismissFinished,
        backdrop = backdrop,
        onDismissRequest = onDismiss,
        title = if (rename) renameLabel else archiveLabel,
        summary =
            if (rename) {
                null
            } else {
                stringResource(
                    R.string.conversation_archive_prompt,
                    thread.conversationTitle(),
                )
            },
    ) {
        Column(Modifier.focusedImePadding(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (rename) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(show) {
                    if (show) focus.requestFocus()
                }
                GlassTextField(
                    state = name,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    label = stringResource(R.string.conversation_name),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.cancel), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        onDismiss()
                        if (rename) {
                            actions.renameThread(thread.serverId, thread.id, name.text.toString())
                        } else {
                            actions.archiveThread(thread.serverId, thread.id)
                        }
                    },
                    enabled = enabled && (!rename || name.text.isNotBlank()),
                    modifier = Modifier.weight(1f),
                    role = if (rename) GlassDialogButtonRole.Primary else GlassDialogButtonRole.Destructive,
                ) {
                    Text(
                        if (rename) stringResource(R.string.conversation_save_name) else archiveLabel,
                        style = MiuixTheme.textStyles.button,
                    )
                }
            }
        }
    }
}

internal enum class ThreadAction { Rename, Archive }
