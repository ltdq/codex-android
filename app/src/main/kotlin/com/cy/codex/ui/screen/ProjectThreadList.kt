package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.rememberBoundTextFieldState
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProjectThreadList(
    state: ClientState,
    actions: ClientActions,
    query: String,
    onQueryChange: (String) -> Unit,
    listState: LazyListState,
    onNewThread: () -> Unit,
    onNewProject: () -> Unit,
    onSelect: (String, String) -> Unit,
) {
    var collapsed by rememberSaveable { mutableStateOf(listOf<String>()) }
    val connected = state.connection == ConnectionStatus.CONNECTED
    val groups =
        state.projects.mapNotNull { project ->
            val server =
                state.servers.firstOrNull { it.id == project.serverId }
                    ?: return@mapNotNull null
            val matchesProject =
                query.isBlank() || project.name.contains(query, true) ||
                    project.cwd.contains(query, true) || server.name.contains(query, true)
            val threads =
                state.threads.filter { thread ->
                    thread.serverId == project.serverId && thread.cwd == project.cwd &&
                        (
                            matchesProject || thread.title.contains(query, true) ||
                                thread.preview.contains(query, true)
                        )
                }
            if (matchesProject || threads.isNotEmpty()) Triple(project, server, threads) else null
        }
    Column(
        Modifier.fillMaxSize().padding(start = 12.dp, top = 12.dp, end = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.nav_threads),
                style = MiuixTheme.textStyles.title3,
                modifier = Modifier.weight(1f),
            )
            IconAction(
                ClientGlyph.REFRESH,
                stringResource(R.string.thread_refresh),
                connected && !state.busy,
                actions::refresh,
            )
        }
        Button(
            onClick = onNewThread,
            colors = ButtonDefaults.buttonColorsPrimary(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            ClientIcon(ClientGlyph.PLUS, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.thread_new))
        }
        Spacer(Modifier.height(8.dp))
        TextField(
            state = rememberBoundTextFieldState(query, onQueryChange),
            modifier = Modifier.fillMaxWidth(),
            label = stringResource(R.string.thread_search),
            lineLimits = TextFieldLineLimits.SingleLine,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.workspace_projects),
                Modifier.weight(1f),
                style = MiuixTheme.textStyles.subtitle,
            )
            IconAction(
                ClientGlyph.PLUS,
                stringResource(R.string.workspace_add),
                onClick = onNewProject,
            )
        }
        LazyColumn(
            Modifier.weight(1f),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (groups.isEmpty()) {
                item {
                    Text(
                        stringResource(
                            if (query.isBlank()) R.string.workspace_empty else R.string.thread_no_match,
                        ),
                        Modifier.padding(12.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            groups.forEach { [project, server, threads] ->
                item(key = "project:${project.id}") {
                    Card(
                        onClick =
                            if (!state.busy) {
                                (
                                    {
                                        collapsed = collapsed - project.id
                                        actions.openProject(project.id)
                                    }
                                )
                            } else {
                                null
                            },
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 12.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(12.dp)) {
                                Text(
                                    stringResource(
                                        R.string.workspace_identity,
                                        project.name,
                                        server.name,
                                    ),
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    project.cwd,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            IconAction(
                                if (project.id in collapsed) ClientGlyph.PLUS else ClientGlyph.DOWN,
                                stringResource(
                                    if (project.id in collapsed) {
                                        R.string.workspace_expand
                                    } else {
                                        R.string.workspace_collapse
                                    },
                                    project.name,
                                ),
                            ) {
                                collapsed =
                                    if (project.id in collapsed) {
                                        collapsed - project.id
                                    } else {
                                        collapsed + project.id
                                    }
                            }
                        }
                    }
                }
                if (project.id !in collapsed || query.isNotBlank()) {
                    items(threads, key = { "thread:${it.serverId}:${it.id}" }) { thread ->
                        ProjectThreadRow(
                            thread = thread,
                            selected =
                                thread.serverId == state.activeServerId &&
                                    thread.id == state.selectedThreadId,
                            enabled = !state.busy,
                            live = connected && thread.serverId == state.activeServerId,
                            onClick = { onSelect(project.id, thread.id) },
                        )
                    }
                    if (threads.isEmpty()) {
                        item(key = "empty:${project.id}") {
                            Text(
                                stringResource(
                                    if (connected && state.activeServerId == project.serverId) {
                                        R.string.thread_empty
                                    } else {
                                        R.string.workspace_open_hint
                                    },
                                ),
                                Modifier.padding(start = 20.dp, top = 4.dp, bottom = 12.dp),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
            if (state.hasMore) {
                item {
                    Button(
                        onClick = actions::loadMore,
                        enabled = connected && !state.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.thread_more)) }
                }
            }
        }
    }
}

@Composable
private fun ProjectThreadRow(
    thread: ThreadSummary,
    selected: Boolean,
    enabled: Boolean,
    live: Boolean,
    onClick: () -> Unit,
) {
    Card(
        onClick = if (enabled) onClick else null,
        colors =
            CardDefaults.defaultColors(
                color =
                    if (selected) {
                        MiuixTheme.colorScheme.secondaryContainer
                    } else {
                        MiuixTheme.colorScheme.surfaceContainer
                    },
            ),
        cornerRadius = 12.dp,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                thread.title.ifBlank { stringResource(R.string.thread_untitled) },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
            )
            if (thread.preview.isNotBlank()) {
                Text(
                    thread.preview,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (live && thread.status.isNotBlank() && thread.status != "idle") {
                Text(
                    statusLabel(thread.status),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }
    }
}
