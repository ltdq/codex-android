package com.cy.codex.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.cy.codex.ui.styles.LocalWorkspaceMotion
import com.cy.codex.ui.styles.MenuInset
import com.cy.codex.ui.styles.MenuItemRadius
import com.cy.codex.ui.styles.NavigationMenuItem
import com.cy.codex.ui.styles.SidebarScrollFades
import com.cy.codex.ui.styles.WorkspaceElement
import com.cy.codex.ui.styles.rememberSidebarBackdrop
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SearchClearButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.squircle.squircleClip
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
    compact: Boolean,
    settingsSelected: Boolean,
    onSettings: () -> Unit,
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
    val motion = LocalWorkspaceMotion.current
    val row: @Composable (ThreadSummary, ProjectWorkspace, Boolean) -> Unit = { thread, project, inProject ->
        val selected = thread.serverId == state.activeServerId && thread.id == visibleThreadId
        val status =
            thread.status.takeIf {
                state.connectionFor(thread.serverId) == ConnectionStatus.CONNECTED && it.isNotBlank() && it != "idle" && it != "notLoaded"
            }
        val titleKey = if (motion != null) WorkspaceElement.ThreadTitle(thread.serverId, thread.id, recent = !inProject) else null
        val rowKey = "${if (inProject) "project" else "recent"}-chat/${thread.serverId}/${thread.id}"
        var bounds by remember { mutableStateOf(Rect.Zero) }
        NavigationMenuItem(
            title = thread.conversationTitle(),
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
            sharedTitle = titleKey,
            selected = selected,
            enabled = !state.busy || state.restoring,
            modifier =
                Modifier
                    .padding(
                        start = if (inProject) 32.dp else 0.dp,
                    ).onGloballyPositioned { bounds = it.boundsInWindow() }
                    .testTag(rowKey),
            onContextMenu = { onContextMenu(thread, bounds) },
            onClick = {
                motion?.selectedTitle = titleKey
                onSelect(project.id, thread.id)
            },
        )
    }

    fun closeSearch() {
        searching = false
        query.edit { replace(0, length, "") }
    }
    BackHandler(searching, ::closeSearch)
    LaunchedEffect(term) {
        if (term.isNotEmpty()) listState.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize().testTag("workspace-menu").padding(horizontal = MenuInset, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(GlassNavigationRailDefaults.CollapsedHeight), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(GlassNavigationRailDefaults.CollapsedHeight))
            Text(
                stringResource(R.string.app_name),
                style = MiuixTheme.textStyles.title3,
                modifier = Modifier.weight(1f).padding(start = 6.dp).semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (connected) {
                IconAction(ClientGlyph.REFRESH, stringResource(R.string.thread_refresh), !state.busy, actions::refresh)
            }
            IconAction(
                glyph = if (searching) ClientGlyph.CLOSE else ClientGlyph.SEARCH,
                label = if (searching) stringResource(R.string.dismiss) else searchLabel,
            ) { if (searching) closeSearch() else searching = true }
        }
        GlassCard(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("sidebar-new"),
            cornerRadius = MenuItemRadius,
        ) {
            BasicComponent(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).squircleClip(MenuItemRadius),
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                startAction = {
                    ClientIcon(ClientGlyph.NEW_CHAT, Modifier.padding(end = 10.dp).size(22.dp))
                },
                onClick = onNewThread,
                enabled = !state.busy,
                role = Role.Button,
            ) {
                Text(stringResource(R.string.thread_new), style = MiuixTheme.textStyles.headline2)
            }
        }
        if (searching) {
            val focus = remember { FocusRequester() }
            GlassTextField(
                state = query,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).focusRequester(focus),
                cornerRadius = MenuItemRadius,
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
        val listBackdrop = rememberSidebarBackdrop()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 8.dp),
                modifier = Modifier.fillMaxSize().testTag("sidebar-scroll").layerBackdrop(listBackdrop),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                overscrollEffect = null,
            ) {
                item(key = "projects-heading") {
                    SectionHeader(
                        title = stringResource(R.string.workspace_projects),
                        open = projectsOpen || searchingByText,
                        onToggle = if (searchingByText) null else ({ projectsOpen = !projectsOpen }),
                    ) {
                        IconAction(ClientGlyph.NEW_PROJECT, stringResource(R.string.workspace_add), !state.busy, onNewProject)
                    }
                }
                if (projectsOpen || searchingByText) {
                    if (groups.isEmpty()) {
                        item(key = "empty-projects") {
                            MenuNote(
                                stringResource(
                                    when {
                                        searchingByText -> R.string.thread_no_match
                                        compact && state.servers.isEmpty() -> R.string.workspace_need_server
                                        compact -> R.string.workspace_empty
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
                                        .squircleClip(MenuItemRadius)
                                        .clickable(
                                            interactionSource = null,
                                            indication = null,
                                            enabled = !searchingByText,
                                            role = Role.Button,
                                            onClickLabel = toggleLabel,
                                        ) {
                                            collapsed = if (open) collapsed + project.id else collapsed - project.id
                                        }.heightIn(min = 48.dp)
                                        .padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    ClientIcon(ClientGlyph.FILE, Modifier.size(22.dp))
                                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                        Text(
                                            project.name,
                                            style = MiuixTheme.textStyles.headline2,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            ServerStatusDot(state.connectionFor(server.id))
                                            Text(
                                                server.name,
                                                style = MiuixTheme.textStyles.footnote1,
                                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                                val offline = state.connectionFor(server.id) == ConnectionStatus.DISCONNECTED
                                if (offline) {
                                    IconAction(
                                        ClientGlyph.REFRESH,
                                        stringResource(R.string.workspace_reconnect, server.name, project.name),
                                        !state.busy || state.restoring,
                                    ) { actions.openProject(project.id) }
                                } else {
                                    IconAction(
                                        ClientGlyph.NEW_CHAT,
                                        stringResource(R.string.workspace_new_chat_in, project.name),
                                        !state.busy,
                                    ) {
                                        onNewProjectThread(project)
                                    }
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
                                    modifier = Modifier.padding(start = 32.dp),
                                )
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
            SidebarScrollFades(listBackdrop, listState)
        }
        val settings = stringResource(R.string.nav_settings)
        NavigationMenuItem(
            title = settings,
            selected = settingsSelected,
            onClick = onSettings,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("sidebar-settings")
                    .semantics { contentDescription = settings },
            icon = { ClientIcon(ClientGlyph.SETTINGS, Modifier.padding(end = 10.dp).size(22.dp)) },
        )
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
    val toggle =
        if (onToggle == null) {
            Modifier
        } else {
            Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onToggle)
        }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .squircleClip(MenuItemRadius)
                .then(toggle)
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp)
                .semantics { heading() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                title,
                style = MiuixTheme.textStyles.subtitle,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (onToggle != null) {
                val rotation =
                    animateFloatAsState(
                        if (open) 0f else -90f,
                        animationSpec = GlassMotion.springOf(1f, .27f),
                        label = "sectionChevron",
                    )
                ClientIcon(
                    ClientGlyph.EXPAND,
                    Modifier.size(16.dp).graphicsLayer { rotationZ = rotation.value },
                    MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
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
