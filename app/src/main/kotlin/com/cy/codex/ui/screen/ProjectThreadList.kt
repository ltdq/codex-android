package com.cy.codex.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ProjectWorkspace
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProjectThreadList(
    state: ClientState,
    actions: ClientActions,
    query: TextFieldState,
    listState: LazyListState,
    onNewThread: () -> Unit,
    onNewProject: () -> Unit,
    onNewProjectThread: (ProjectWorkspace) -> Unit,
    onSelect: (String, String) -> Unit,
) {
    var collapsed by rememberSaveable { mutableStateOf(listOf<String>()) }
    var flat by rememberSaveable { mutableStateOf(false) }
    val connected = state.connection == ConnectionStatus.CONNECTED
    val term = query.text.trim().toString()
    val groups =
        remember(state.servers, state.projects, state.threads, term) {
            val servers = state.servers.associateBy { it.id }
            val byDirectory = state.threads.groupBy { it.serverId to it.cwd }
            state.projects.mapNotNull { project ->
                val server =
                    servers[project.serverId]
                        ?: return@mapNotNull null
                val matchesProject =
                    term.isBlank() || project.name.contains(term, true) ||
                        project.cwd.contains(term, true) || server.name.contains(term, true)
                val threads =
                    byDirectory[project.serverId to project.cwd].orEmpty().filter { thread ->
                        matchesProject || thread.title.contains(term, true) || thread.preview.contains(term, true)
                    }
                if (matchesProject || threads.isNotEmpty()) Triple(project, server, threads) else null
            }
        }
    val row: @Composable (ThreadSummary, String, String?) -> Unit = { thread, projectId, location ->
        ProjectThreadRow(
            thread = thread,
            selected = thread.serverId == state.activeServerId && thread.id == state.selectedThreadId,
            enabled = !state.busy,
            live = connected && thread.serverId == state.activeServerId,
            location = location,
            onClick = { onSelect(projectId, thread.id) },
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.nav_threads), style = MiuixTheme.textStyles.title3, modifier = Modifier.weight(1f))
                if (connected) {
                    IconAction(ClientGlyph.REFRESH, stringResource(R.string.thread_refresh), !state.busy, actions::refresh)
                }
            }
        }
        if (state.projects.isEmpty()) {
            item(key = "get-started") {
                val needsServer = state.servers.isEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(if (needsServer) R.string.workspace_need_server else R.string.workspace_empty),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Button(
                        onClick = if (needsServer) onNewThread else onNewProject,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(if (needsServer) R.string.server_add else R.string.workspace_add))
                    }
                }
            }
            return@LazyColumn
        }
        item(key = "new-chat") {
            Button(
                onClick = onNewThread,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                ClientIcon(ClientGlyph.PLUS, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.thread_new))
            }
        }
        item(key = "search") {
            TextField(
                state = query,
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.thread_search),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        }
        item(key = "grouping") {
            TabRow(
                tabs = listOf(stringResource(R.string.workspace_projects), stringResource(R.string.workspace_all_chats)),
                selectedTabIndex = if (flat) 1 else 0,
                onTabSelected = { flat = it == 1 },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!flat) {
            item(key = "add-project") {
                TextButton(text = stringResource(R.string.workspace_add), onClick = onNewProject, modifier = Modifier.fillMaxWidth())
            }
            if (groups.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.thread_no_match),
                        modifier = Modifier.padding(8.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            groups.forEach { [project, server, threads] ->
                val expanded = project.id !in collapsed || term.isNotBlank()
                item(key = "project:${project.id}") {
                    Card(modifier = Modifier.fillMaxWidth(), cornerRadius = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val toggleLabel =
                                stringResource(if (expanded) R.string.workspace_collapse else R.string.workspace_expand, project.name)
                            Row(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .clickable(
                                            enabled = term.isBlank(),
                                            onClickLabel = toggleLabel,
                                        ) { collapsed = if (expanded) collapsed + project.id else collapsed - project.id }
                                        .padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (term.isBlank()) {
                                    ClientIcon(ClientGlyph.DOWN, Modifier.size(18.dp).rotate(if (expanded) 0f else -90f))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Column {
                                    Text(project.name, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        stringResource(R.string.workspace_location, server.name, project.cwd),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                            IconAction(ClientGlyph.PLUS, stringResource(R.string.workspace_new_chat_in, project.name), !state.busy) {
                                onNewProjectThread(project)
                            }
                        }
                    }
                }
                if (expanded) {
                    if (!connected || state.activeServerId != server.id) {
                        item(key = "connect:${project.id}") {
                            TextButton(
                                text = stringResource(R.string.workspace_connect_load, server.name),
                                enabled = !state.busy,
                                onClick = { actions.openProject(project.id) },
                            )
                        }
                    } else if (threads.isEmpty()) {
                        item(key = "empty:${project.id}") {
                            Text(
                                stringResource(R.string.thread_empty),
                                Modifier.padding(start = 16.dp, bottom = 4.dp),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    items(threads, key = { "thread:${it.serverId}:${it.id}" }) { thread ->
                        row(thread, project.id, null)
                    }
                }
            }
        } else {
            val locations = groups.associateBy { [project, _, _] -> project.serverId to project.cwd }
            val matching = groups.flatMap { it.third }.toHashSet()
            val threads = state.threads.filter { it in matching }
            if (threads.isEmpty()) {
                item {
                    Text(
                        stringResource(if (term.isBlank()) R.string.workspace_empty_chats else R.string.thread_no_match),
                        modifier = Modifier.padding(8.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            items(threads, key = { "thread:${it.serverId}:${it.id}" }) { thread ->
                val [project, server] = locations.getValue(thread.serverId to thread.cwd)
                row(thread, project.id, stringResource(R.string.workspace_identity, project.name, server.name))
            }
        }
        if (connected && state.hasMore) {
            item(key = "load-more") {
                TextButton(
                    text = stringResource(R.string.thread_more),
                    onClick = actions::loadMore,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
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
    location: String?,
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
        modifier = Modifier.fillMaxWidth().padding(start = if (location == null) 12.dp else 0.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                thread.title.ifBlank { stringResource(R.string.thread_untitled) },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
            )
            if (location != null) {
                Text(location, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            if (thread.preview.isNotBlank() && thread.preview != thread.title) {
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
