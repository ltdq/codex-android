package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ConversationItem
import com.cy.codex.state.ThreadSummary
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.glass.GlassPopupItem

@Composable
internal fun AgentMenuItems(
    items: List<ConversationItem>,
    agents: List<ThreadSummary>,
    selectedAgentId: String?,
    projectName: String,
    branch: String?,
    onChooseAgent: (String?) -> Unit,
    onShowChange: (Int) -> Unit,
    dismiss: () -> Unit,
) {
    GlassPopupItem(
        text = stringResource(R.string.agent_main),
        selected = selectedAgentId == null,
        onClick = {
            dismiss()
            onChooseAgent(null)
        },
    )
    agents.forEach { agent ->
        GlassPopupItem(
            text = agent.displayName(),
            summary = agent.status.takeIf { it.isNotBlank() }?.let { statusLabel(it) },
            selected = agent.id == selectedAgentId,
            onClick = {
                dismiss()
                onChooseAgent(agent.id)
            },
        )
    }
    val latestChange = items.indexOfLast { it.kind == "fileChange" }
    if (latestChange >= 0) {
        val location = listOfNotNull(projectName.takeIf { it.isNotBlank() }, branch).joinToString(" · ")
        AgentMenuDivider()
        GlassPopupItem(
            text = stringResource(R.string.conversation_file_change),
            summary = location.ifBlank { null },
            onClick = {
                dismiss()
                onShowChange(latestChange)
            },
        )
    }
}

internal fun ThreadSummary.displayName() = agentName ?: title.ifBlank { id }

@Composable
internal fun AgentMenuDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
}
