package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.PendingApproval
import com.cy.codex.ui.component.DialogAction
import com.cy.codex.ui.component.PasswordOutputTransform
import com.cy.codex.ui.component.focusedImePadding
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ApprovalPanel(
    state: ClientState,
    actions: ClientActions,
    approval: PendingApproval = state.approvals.first(),
) {
    val choices = remember(approval.id) { mutableStateMapOf<String, String?>() }
    val editors = remember(approval.id) { approval.questions.associate { it.id to TextFieldState() } }

    fun answer(id: String) = choices[id] ?: editors.getValue(id).text.toString()
    var submitting by remember(approval.id, state.error) { mutableStateOf(false) }
    val enabled = state.connection == ConnectionStatus.CONNECTED && !submitting
    var details by remember(approval.id) { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .focusedImePadding()
            .heightIn(max = 560.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val title =
            when (approval.method) {
                "item/tool/requestUserInput" -> R.string.approval_question_title
                "item/commandExecution/requestApproval", "execCommandApproval" -> R.string.approval_command_title
                "item/fileChange/requestApproval", "applyPatchApproval" -> R.string.approval_file_title
                "item/permissions/requestApproval" -> R.string.approval_permission_title
                else -> R.string.approval_title
            }
        Text(stringResource(title), modifier = Modifier.semantics { heading() }, style = MiuixTheme.textStyles.title4)
        if (state.approvals.size > 1) {
            Text(stringResource(R.string.approval_queue, state.approvals.size - 1), style = MiuixTheme.textStyles.footnote1)
        }
        if (approval.threadId.isNotEmpty() && approval.threadId != state.selectedThreadId) {
            val thread = state.threads.firstOrNull { it.id == approval.threadId && it.serverId == state.activeServerId }
            Text(
                stringResource(R.string.approval_other_thread, thread?.title?.takeIf(String::isNotBlank) ?: approval.threadId),
                style = MiuixTheme.textStyles.footnote1,
            )
        }
        val item =
            state.items.firstOrNull {
                state.selectedThreadId == approval.threadId && it.id == approval.itemId && it.turnId == approval.turnId
            }
        if (approval.method == "item/commandExecution/requestApproval" || approval.method == "execCommandApproval") {
            val command = approval.command ?: item?.text?.takeIf(String::isNotBlank)
            ApprovalCode(command ?: stringResource(R.string.approval_command_unavailable))
        }
        if (approval.questions.isEmpty() && approval.title.isNotBlank()) {
            SelectionContainer { Text(approval.title, style = MiuixTheme.textStyles.body1) }
        }
        if (approval.method == "item/fileChange/requestApproval") {
            val paths = item?.filePaths.orEmpty()
            ApprovalCode(if (paths.isEmpty()) stringResource(R.string.approval_file_list_unavailable) else paths.joinToString("\n"))
        }
        if (approval.details.isNotBlank()) {
            DialogAction(
                stringResource(if (details) R.string.approval_hide_request_details else R.string.approval_request_details),
                onClick = { details = !details },
            )
            if (details) ApprovalCode(approval.details)
        }
        approval.questions.forEach { question ->
            val custom = question.id in choices && choices[question.id] == null
            Text(question.question)
            if (question.options.isNotEmpty()) {
                GlassCard(Modifier.fillMaxWidth().selectableGroup()) {
                    question.options.forEach { option ->
                        RadioButtonPreference(
                            title = option.label,
                            summary = option.description.ifBlank { null },
                            selected = choices[question.id] == option.label,
                            enabled = enabled,
                            onClick = { choices[question.id] = option.label },
                        )
                    }
                    if (question.allowsOther) {
                        RadioButtonPreference(
                            title = stringResource(R.string.approval_other_answer),
                            selected = custom,
                            enabled = enabled,
                            onClick = { choices[question.id] = null },
                        )
                    }
                }
            }
            if (question.options.isEmpty() || custom) {
                GlassTextField(
                    state = editors.getValue(question.id),
                    label = question.header.ifBlank { stringResource(R.string.approval_answer) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    keyboardOptions =
                        if (question.secret) {
                            KeyboardOptions(keyboardType = KeyboardType.Password)
                        } else {
                            KeyboardOptions.Default
                        },
                    outputTransformation = if (question.secret) PasswordOutputTransform else null,
                )
            }
        }
        if (approval.questions.isNotEmpty()) {
            DialogAction(
                text = stringResource(R.string.approval_submit),
                onClick = {
                    submitting = true
                    actions.answer(approval.id, approval.questions.associate { it.id to answer(it.id) })
                },
                role = GlassDialogButtonRole.Primary,
                enabled = enabled && approval.questions.all { answer(it.id).isNotBlank() },
            )
        } else {
            // Stack actions to keep every server-offered decision reachable in narrow windows.
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                approval.decisions.forEach { decision ->
                    DialogAction(
                        text =
                            when (decision) {
                                "accept" -> stringResource(R.string.approval_accept)
                                "acceptForSession" -> stringResource(R.string.approval_accept_session)
                                "decline" -> stringResource(R.string.approval_decline)
                                "cancel" -> stringResource(R.string.approval_cancel)
                                else -> approval.decisionLabels[decision] ?: decision
                            },
                        onClick = {
                            submitting = true
                            actions.approval(approval.id, decision)
                        },
                        enabled = enabled,
                        role =
                            when (decision) {
                                "accept" -> GlassDialogButtonRole.Primary
                                "cancel" -> GlassDialogButtonRole.Destructive
                                else -> GlassDialogButtonRole.Normal
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun ApprovalCode(text: String) {
    GlassCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
        SelectionContainer {
            Text(text, style = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace))
        }
    }
}
