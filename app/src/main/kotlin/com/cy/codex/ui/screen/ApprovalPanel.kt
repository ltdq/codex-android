package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.PendingApproval
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ApprovalPanel(
    state: ClientState,
    actions: ClientActions,
    approval: PendingApproval = state.approvals.first(),
) {
    val answers = remember(approval.id) { mutableStateMapOf<String, String>() }
    var submitting by remember(approval.id, state.error) { mutableStateOf(false) }
    val enabled = state.connection == ConnectionStatus.CONNECTED && !submitting
    var details by remember(approval.id) { mutableStateOf(false) }
    val customAnswers = remember(approval.id) { mutableStateMapOf<String, Boolean>() }
    Column(
        Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val title =
            when (approval.method) {
                "item/tool/requestUserInput" -> R.string.approval_question_title
                "item/commandExecution/requestApproval", "execCommandApproval" -> R.string.approval_command_title
                "item/fileChange/requestApproval", "applyPatchApproval" -> R.string.approval_file_title
                "item/permissions/requestApproval" -> R.string.approval_permission_title
                else -> R.string.approval_title
            }
        Text(stringResource(title), style = MiuixTheme.textStyles.title4)
        if (state.approvals.size > 1) {
            Text(stringResource(R.string.approval_queue, state.approvals.size - 1), style = MiuixTheme.textStyles.footnote1)
        }
        if (approval.threadId.isNotEmpty() && approval.threadId != state.selectedThreadId) {
            val thread = state.threads.firstOrNull { it.id == approval.threadId && it.serverId == state.activeServerId }
            Text(
                stringResource(R.string.approval_other_thread, thread?.title?.takeIf(String::isNotBlank) ?: approval.threadId),
                style = MiuixTheme.textStyles.footnote2,
            )
        }
        val item =
            state.items.firstOrNull {
                state.selectedThreadId == approval.threadId && it.id == approval.itemId && it.turnId == approval.turnId
            }
        if (approval.method == "item/commandExecution/requestApproval" || approval.method == "execCommandApproval") {
            val command = approval.command ?: item?.text?.takeIf(String::isNotBlank)
            SelectionContainer {
                Text(command ?: stringResource(R.string.approval_command_unavailable), style = MiuixTheme.textStyles.body2)
            }
        }
        if (approval.questions.isEmpty() && approval.title.isNotBlank()) {
            SelectionContainer { Text(approval.title, style = MiuixTheme.textStyles.body1) }
        }
        if (approval.method == "item/fileChange/requestApproval") {
            val paths = item?.filePaths.orEmpty()
            SelectionContainer {
                Text(
                    if (paths.isEmpty()) stringResource(R.string.approval_file_list_unavailable) else paths.joinToString("\n"),
                    style = MiuixTheme.textStyles.body2,
                )
            }
        }
        if (approval.details.isNotBlank()) {
            Button(onClick = { details = !details }) {
                Text(stringResource(if (details) R.string.approval_hide_request_details else R.string.approval_request_details))
            }
            if (details) SelectionContainer { Text(approval.details, style = MiuixTheme.textStyles.body2) }
        }
        approval.questions.forEach { question ->
            Text(question.question)
            question.options.forEach { option ->
                RadioButtonPreference(
                    title = option.label,
                    summary = option.description.ifBlank { null },
                    selected = customAnswers[question.id] != true && answers[question.id] == option.label,
                    enabled = enabled,
                    onClick = {
                        customAnswers[question.id] = false
                        answers[question.id] = option.label
                    },
                )
            }
            if (question.options.isNotEmpty() && question.allowsOther) {
                RadioButtonPreference(
                    title = stringResource(R.string.approval_other_answer),
                    selected = customAnswers[question.id] == true,
                    enabled = enabled,
                    onClick = {
                        if (customAnswers[question.id] != true) answers.remove(question.id)
                        customAnswers[question.id] = true
                    },
                )
            }
            if (question.options.isEmpty() || customAnswers[question.id] == true) {
                key(approval.id, question.id) {
                    @Suppress("DEPRECATION")
                    TextField(
                        value = answers[question.id].orEmpty(),
                        onValueChange = { answers[question.id] = it },
                        label = question.header.ifBlank { stringResource(R.string.approval_answer) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        keyboardOptions =
                            if (question.secret) {
                                KeyboardOptions(keyboardType = KeyboardType.Password)
                            } else {
                                KeyboardOptions.Default
                            },
                        visualTransformation = if (question.secret) PasswordVisualTransformation() else VisualTransformation.None,
                    )
                }
            }
        }
        if (approval.questions.isNotEmpty()) {
            Button(
                onClick = {
                    submitting = true
                    actions.answer(approval.id, answers.toMap())
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
                enabled = enabled && approval.questions.all { !answers[it.id].isNullOrBlank() },
            ) { Text(stringResource(R.string.approval_submit)) }
        } else {
            // Stack actions to keep every server-offered decision reachable in narrow windows.
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                approval.decisions.forEach { decision ->
                    Button(onClick = {
                        submitting = true
                        actions.approval(approval.id, decision)
                    }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            when (decision) {
                                "accept" -> stringResource(R.string.approval_accept)
                                "acceptForSession" -> stringResource(R.string.approval_accept_session)
                                "decline" -> stringResource(R.string.approval_decline)
                                "cancel" -> stringResource(R.string.approval_cancel)
                                else -> approval.decisionLabels[decision] ?: decision
                            },
                        )
                    }
                }
            }
        }
    }
}
