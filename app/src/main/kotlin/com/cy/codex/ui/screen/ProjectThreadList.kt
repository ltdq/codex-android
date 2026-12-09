package com.cy.codex.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ProjectWorkspace
import com.cy.codex.state.ThreadSummary
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.styles.NavigationMenuItem
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SearchClearButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProjectThreadList(
    state: ClientState,
    visibleThreadId: String?,
    actions: ClientActions,
    query: TextFieldState,
    listState: LazyListState,
    onNewThread: () -> Unit,
    onNewProject: () -> Unit,
    onNewProjectThread: (ProjectWorkspace) -> Unit,
    onSelect: (String, String) -> Unit,
    showSetupAction: Boolean = true,
    onContextMenu: (ThreadSummary, Rect) -> Unit,
) {
    var collapsed by rememberSaveable { mutableStateOf(listOf<String>()) }
    var searching by rememberSaveable { mutableStateOf(query.text.isNotEmpty()) }
    var projectsOpen by rememberSaveable { mutableStateOf(true) }
    var recentOpen by rememberSaveable { mutableStateOf(true) }
    var showAll by rememberSaveable { mutableStateOf(listOf<String>()) }
    val connected = state.connection == ConnectionStatus.CONNECTED
    val term = query.text.trim().toString()
    val groups =
        remember(state.servers, state.projects, state.threads, term) {
            val servers = state.servers.associateBy { it.id }
            val byDirectory = state.threads.filter { it.parentThreadId == null }.groupBy { it.serverId to it.cwd }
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
    val locations = remember(groups) { groups.associateBy { it.first.serverId to it.first.cwd } }
    val recent =
        remember(state.threads, locations) {
            state.threads
                .filter { it.parentThreadId == null && (it.serverId to it.cwd) in locations }
                .sortedByDescending { it.updatedAt }
        }
    val searchingByText = term.isNotEmpty()
    val searchLabel = stringResource(R.string.thread_search)
    val row: @Composable (ThreadSummary, ProjectWorkspace, Boolean) -> Unit = { thread, project, inProject ->
        val selected = thread.serverId == state.activeServerId && thread.id == visibleThreadId
        val status =
            thread.status.takeIf {
                connected && thread.serverId == state.activeServerId && it.isNotBlank() && it != "idle" &&
                    it != "notLoaded"
            }
        val rowKey = "${if (inProject) "project" else "recent"}-chat/${thread.serverId}/${thread.id}"
        var bounds by remember { mutableStateOf(Rect.Zero) }
        NavigationMenuItem(
            title = thread.title.ifBlank { thread.preview.ifBlank { stringResource(R.string.thread_untitled) } },
            summary =
                when {
                    !inProject -> {
                        stringResource(
                            R.string.workspace_location,
                            status?.let { statusLabel(it) } ?: project.name,
                            locations.getValue(thread.serverId to thread.cwd).second.name,
                        )
                    }

                    status != null -> {
                        statusLabel(status)
                    }

                    searchingByText && thread.preview.contains(term, ignoreCase = true) -> {
                        thread.preview
                    }

                    else -> {
                        null
                    }
                },
            icon =
                if (inProject) {
                    null
                } else {
                    { Box(Modifier.padding(end = 8.dp)) { ServerStatusDot(state.connectionFor(thread.serverId)) } }
                },
            selected = selected,
            enabled = !state.busy || state.restoring,
            modifier =
                Modifier
                    .padding(
                        start = if (inProject) 20.dp else 0.dp,
                    ).onGloballyPositioned { bounds = it.boundsInWindow() }
                    .testTag(rowKey),
            onContextMenu = { onContextMenu(thread, bounds) },
            onClick = { onSelect(project.id, thread.id) },
        )
    }
    Column(Modifier.fillMaxSize().padding(start = 10.dp, top = 4.dp, end = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.app_name),
                style = MiuixTheme.textStyles.title4,
                modifier = Modifier.weight(1f).padding(start = 8.dp).semantics { heading() },
            )
            if (connected) IconAction(ClientGlyph.REFRESH, stringResource(R.string.thread_refresh), !state.busy, actions::refresh)
            IconButton(
                onClick = {
                    searching = !searching
                    if (!searching) query.edit { replace(0, length, "") }
                },
                modifier = Modifier.size(48.dp).semantics { contentDescription = searchLabel },
            ) {
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.Search), contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        BasicComponent(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            insideMargin = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            startAction = {
                Icon(
                    rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                    contentDescription = null,
                    modifier = Modifier.padding(end = 8.dp).size(20.dp),
                )
            },
            onClick = onNewThread,
            enabled = !state.busy,
            role = Role.Button,
        ) {
            Text(stringResource(R.string.thread_new), style = MiuixTheme.textStyles.body2)
        }
        if (searching) {
            val focus = remember { FocusRequester() }
            GlassTextField(
                state = query,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                insideMargin = DpSize(12.dp, 8.dp),
                label = searchLabel,
                useLabelAsPlaceholder = true,
                trailingIcon =
                    if (query.text.isNotEmpty()) {
                        {
                            SearchClearButton(
                                onClick = { query.edit { replace(0, length, "") } },
                                modifier = Modifier.size(48.dp),
                                contentDescription = stringResource(R.string.workspace_clear_search),
                            )
                        }
                    } else {
                        null
                    },
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            item(key = "projects-heading") {
                SectionHeader(
                    title = stringResource(R.string.workspace_projects),
                    open = projectsOpen || searchingByText,
                    onToggle = if (searchingByText) null else ({ projectsOpen = !projectsOpen }),
                ) {
                    IconAction(ClientGlyph.PLUS, stringResource(R.string.workspace_add), !state.busy, onNewProject)
                }
            }
            if (projectsOpen || searchingByText) {
                if (groups.isEmpty()) {
                    item(key = "empty-projects") {
                        MenuNote(
                            stringResource(
                                when {
                                    searchingByText -> R.string.thread_no_match
                                    showSetupAction && state.servers.isEmpty() -> R.string.workspace_need_server
                                    showSetupAction -> R.string.workspace_empty
                                    else -> R.string.workspace_no_projects
                                },
                            ),
                        )
                    }
                }
                groups.forEach { group ->
                    val project = group.first
                    val server = group.second
                    val threads = group.third
                    val open = project.id !in collapsed || searchingByText
                    item(key = "project:${project.id}") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val toggleLabel =
                                stringResource(if (open) R.string.workspace_collapse else R.string.workspace_expand, project.name)
                            Row(
                                Modifier
                                    .weight(1f)
                                    .squircleClip(12.dp)
                                    .clickable(enabled = !searchingByText, role = Role.Button, onClickLabel = toggleLabel) {
                                        collapsed = if (open) collapsed + project.id else collapsed - project.id
                                    }.heightIn(min = 48.dp)
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    rememberSymbolPainter(MiuixIcons.Symbol.Folder),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                BoxWithConstraints(Modifier.weight(1f)) {
                                    val serverWidth = maxWidth * 0.48f
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            project.name,
                                            modifier = Modifier.weight(1f),
                                            style = MiuixTheme.textStyles.body2,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            server.name,
                                            modifier = Modifier.widthIn(max = serverWidth),
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        ServerStatusDot(state.connectionFor(server.id))
                                    }
                                }
                            }
                            IconAction(ClientGlyph.PLUS, stringResource(R.string.workspace_new_chat_in, project.name), !state.busy) {
                                onNewProjectThread(project)
                            }
                        }
                    }
                    if (!open) return@forEach
                    val online = state.connectionFor(server.id) == ConnectionStatus.CONNECTED
                    if (online && threads.isEmpty()) {
                        item(key = "empty:${project.id}") { MenuNote(stringResource(R.string.thread_empty)) }
                    }
                    val allVisible = searchingByText || project.id in showAll
                    items(if (allVisible) threads else threads.take(5), key = { "project:${project.id}/${it.id}" }) {
                        row(it, project, true)
                    }
                    if (threads.size > 5 && !searchingByText) {
                        item(key = "more:${project.id}") {
                            TextButton(
                                text = stringResource(if (allVisible) R.string.workspace_show_less else R.string.workspace_show_more),
                                onClick = { showAll = if (allVisible) showAll - project.id else showAll + project.id },
                                modifier = Modifier.padding(start = 20.dp),
                            )
                        }
                    }
                    if (state.connectionFor(server.id) == ConnectionStatus.DISCONNECTED) {
                        item(key = "connect:${project.id}") {
                            BasicComponent(
                                modifier = Modifier.padding(start = 20.dp),
                                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                onClick = { actions.openProject(project.id) },
                                role = Role.Button,
                                enabled = !state.busy || state.restoring,
                            ) {
                                Text(
                                    stringResource(R.string.workspace_connect_load, server.name),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
            if (!searchingByText) {
                item(key = "recent-heading") {
                    SectionHeader(stringResource(R.string.workspace_recent), recentOpen, { recentOpen = !recentOpen })
                }
                if (recentOpen) {
                    if (recent.isEmpty()) {
                        item(key = "empty-recent") { MenuNote(stringResource(R.string.workspace_empty_chats)) }
                    }
                    items(recent, key = { "recent:${it.serverId}/${it.id}" }) { thread ->
                        row(thread, locations.getValue(thread.serverId to thread.cwd).first, false)
                    }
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
}

@Composable
private fun ServerStatusDot(status: ConnectionStatus) {
    val color =
        when (status) {
            ConnectionStatus.CONNECTED -> Color(0xFF00AC55)
            ConnectionStatus.CONNECTING, ConnectionStatus.VERIFYING_HOST -> Color(0xFFE5A600)
            ConnectionStatus.DISCONNECTED -> Color(0xFFE34D59)
        }
    val label = stringResource(status.labelResource())
    Box(Modifier.size(8.dp).background(color, CircleShape).semantics { contentDescription = label })
}

internal fun ConnectionStatus.labelResource(): Int =
    when (this) {
        ConnectionStatus.DISCONNECTED -> R.string.connection_disconnected
        ConnectionStatus.CONNECTING -> R.string.connection_connecting
        ConnectionStatus.VERIFYING_HOST -> R.string.connection_verifying
        ConnectionStatus.CONNECTED -> R.string.connection_connected
    }

@Composable
private fun SectionHeader(
    title: String,
    open: Boolean,
    onToggle: (() -> Unit)?,
    action: @Composable () -> Unit = {},
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .then(if (onToggle == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onToggle))
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp)
                .semantics { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            if (onToggle != null) ClientIcon(ClientGlyph.DOWN, Modifier.size(14.dp).rotate(if (open) 0f else -90f))
        }
        action()
    }
}

@Composable
private fun MenuNote(text: String) {
    Text(
        text,
        modifier = Modifier.padding(start = 12.dp, end = 8.dp, bottom = 8.dp),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}
