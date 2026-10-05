package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.ui.component.PasswordOutputTransform
import com.cy.codex.ui.component.rememberBoundTextFieldState
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ApprovalPanel(
    state: ClientState,
    actions: ClientActions,
) {
    val approval = state.approvals.first()
    val answers = remember(approval.id) { mutableStateMapOf<String, String>() }
    var submitting by remember(approval.id, state.error) { mutableStateOf(false) }
    val enabled = state.connection == ConnectionStatus.CONNECTED && !submitting
    Card(
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(max = 340.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.approval_title), style = MiuixTheme.textStyles.title4)
            if (state.approvals.size >
                1
            ) {
                Text(stringResource(R.string.approval_pending, state.approvals.size), style = MiuixTheme.textStyles.footnote1)
            }
            if (approval.threadId !=
                state.selectedThreadId
            ) {
                Text(stringResource(R.string.approval_other_thread, approval.threadId), style = MiuixTheme.textStyles.footnote2)
            }
            Text(approval.title, style = MiuixTheme.textStyles.body1)
            if (approval.details.isNotBlank()) SelectionContainer { Text(approval.details, style = MiuixTheme.textStyles.body2) }
            approval.questions.forEach { question ->
                Text(question.question)
                question.options.forEach { option ->
                    Button(onClick = { answers[question.id] = option }, enabled = enabled) { Text(option) }
                }
                key(question.id) {
                    TextField(
                        state =
                            rememberBoundTextFieldState(answers[question.id].orEmpty()) {
                                answers[question.id] = it
                            },
                        label = question.header.ifBlank { stringResource(R.string.approval_answer) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        outputTransformation = if (question.secret) PasswordOutputTransform else null,
                    )
                }
            }
            if (approval.questions.isNotEmpty()) {
                Button(
                    onClick = {
                        submitting = true
                        actions.answer(approval.id, answers.toMap())
                    },
                    enabled = enabled && approval.questions.all { !answers[it.id].isNullOrBlank() },
                ) { Text(stringResource(R.string.approval_submit)) }
            } else {
                // Stack actions to keep every server-offered decision reachable in narrow windows.
                Column {
                    approval.decisions.forEach { decision ->
                        Button(onClick = {
                            submitting = true
                            actions.approval(approval.id, decision)
                        }, enabled = enabled) {
                            Text(
                                when (decision) {
                                    "accept" -> stringResource(R.string.approval_accept)
                                    "acceptForSession" -> stringResource(R.string.approval_accept_session)
                                    "decline" -> stringResource(R.string.approval_decline)
                                    "cancel" -> stringResource(R.string.approval_cancel)
                                    else -> decision
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
