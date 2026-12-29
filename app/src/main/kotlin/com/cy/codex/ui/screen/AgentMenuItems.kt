package com.cy.codex.ui.screen

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.cy.codex.R
import com.cy.codex.state.ThreadSummary
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem

@Composable
internal fun agentMenuEntries(
    agents: List<ThreadSummary>,
    selectedAgentId: String?,
    projectName: String,
    branch: String?,
    onChooseAgent: (String?) -> Unit,
    onShowChange: (() -> Unit)?,
    onRefresh: (() -> Unit)?,
): List<DropdownEntry> {
    val choices =
        buildList {
            add(
                DropdownItem(
                    text = stringResource(R.string.agent_main),
                    selected = selectedAgentId == null,
                    onClick = { onChooseAgent(null) },
                ),
            )
            agents.mapTo(this) { agent ->
                DropdownItem(
                    text = agent.displayName(),
                    summary = agent.status.takeIf(String::isNotBlank)?.let { statusLabel(it) },
                    selected = agent.id == selectedAgentId,
                    onClick = { onChooseAgent(agent.id) },
                )
            }
        }
    // GlassIconDropdownMenu presents children in a GlassSecondaryPopup over the recorded primary menu.
    val switchAgent = DropdownItem(text = stringResource(R.string.agent_switch), children = choices)
    val actions =
        buildList {
            if (onShowChange != null) {
                val location = listOfNotNull(projectName.takeIf(String::isNotBlank), branch).joinToString(" · ")
                add(
                    DropdownItem(
                        text = stringResource(R.string.conversation_file_change),
                        summary = location.ifBlank { null },
                        onClick = onShowChange,
                    ),
                )
            }
            if (onRefresh != null) {
                add(DropdownItem(text = stringResource(R.string.agent_refresh), onClick = onRefresh))
            }
        }
    return buildList {
        add(DropdownEntry(listOf(switchAgent)))
        if (actions.isNotEmpty()) add(DropdownEntry(actions))
    }
}

internal fun ThreadSummary.displayName() = agentName ?: title.ifBlank { id }
