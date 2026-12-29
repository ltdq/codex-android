package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ProjectWorkspace
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.DialogAction
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.component.focusedImePadding
import com.cy.codex.ui.styles.CardCornerRadius
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ProjectSessionDialog(
    state: ClientState,
    actions: ClientActions,
    onDismiss: () -> Unit,
    onCreated: () -> Unit,
    onAddServer: () -> Unit,
    visible: Boolean,
    createProjectOnly: Boolean,
    backdrop: Backdrop,
) {
    var addingProject by rememberSaveable { mutableStateOf(false) }
    var serverId by rememberSaveable { mutableStateOf(state.activeServerId ?: state.servers.firstOrNull()?.id) }
    val name = rememberTextFieldState()
    val cwd = key(serverId) { rememberTextFieldState() }
    var browsing by rememberSaveable(serverId) { mutableStateOf(false) }
    val server = state.servers.find { it.id == serverId }
    val status = server?.let { state.connectionFor(it.id) }
    val close = {
        if (browsing) browsing = false else onDismiss()
    }
    var serverIdsBeforeAdd by rememberSaveable { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(state.servers, visible) {
        if (!visible) return@LaunchedEffect
        val beforeAdd = serverIdsBeforeAdd
        val added = beforeAdd?.let { ids -> state.servers.lastOrNull { it.id !in ids } }
        if (added != null) {
            serverId = added.id
        } else if (state.servers.none { it.id == serverId }) {
            serverId = state.servers.firstOrNull()?.id
        }
        serverIdsBeforeAdd = null
    }
    val chooseProject = !createProjectOnly && !addingProject && state.projects.isNotEmpty()
    val addServer = {
        serverIdsBeforeAdd = state.servers.map { it.id }
        onAddServer()
    }
    ShellDialog(
        show = visible,
        onDismissRequest = close,
        backdrop = backdrop,
        title =
            stringResource(
                when {
                    browsing -> R.string.project_directory
                    createProjectOnly || addingProject -> R.string.workspace_add
                    else -> R.string.thread_new
                },
            ),
    ) {
        if (browsing && server != null) {
            DirectoryPicker(
                server = server,
                status = state.connectionFor(server.id),
                actions = actions,
                initialPath = cwd.text.toString().takeIf { it.startsWith('/') },
                onChoose = { path ->
                    cwd.setTextAndPlaceCursorAtEnd(path)
                    browsing = false
                },
                onBack = { browsing = false },
            )
            return@ShellDialog
        }
        if (chooseProject) {
            ProjectPicker(
                state = state,
                onPick = { project ->
                    actions.createProject(project.serverId, project.name, project.cwd, startThread = true)
                    onCreated()
                },
                onAdd = { addingProject = true },
                onDismiss = onDismiss,
            )
            return@ShellDialog
        }
        Column(
            Modifier.focusedImePadding().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.servers.isEmpty()) {
                Text(stringResource(R.string.workspace_need_server))
                DialogAction(stringResource(R.string.server_add), addServer, role = GlassDialogButtonRole.Primary)
            } else {
                Text(stringResource(R.string.project_server), style = MiuixTheme.textStyles.subtitle)
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = CardCornerRadius) {
                    state.servers.forEach { server ->
                        RadioButtonPreference(
                            title = server.name,
                            summary =
                                stringResource(
                                    R.string.server_endpoint,
                                    state.sshAccounts.firstOrNull { it.id == server.accountId }?.label ?: server.name,
                                    server.profile.host,
                                    server.profile.port,
                                ),
                            selected = serverId == server.id,
                            onClick = { serverId = server.id },
                        )
                    }
                    ArrowPreference(title = stringResource(R.string.server_add), onClick = addServer)
                }
                val browse = {
                    if (server != null) {
                        browsing = true
                        if (status == ConnectionStatus.DISCONNECTED) actions.connectServer(server.id)
                    }
                }
                val browseLabel =
                    stringResource(
                        if (status == ConnectionStatus.DISCONNECTED) R.string.workspace_connect_browse else R.string.workspace_browse,
                    )
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = CardCornerRadius) {
                    ArrowPreference(
                        title = browseLabel,
                        modifier = Modifier.testTag("directory-browse"),
                        startAction = { ClientIcon(ClientGlyph.FILE, Modifier.padding(end = 12.dp).size(22.dp)) },
                        onClick = browse,
                        enabled = server != null && (status == ConnectionStatus.CONNECTED || !state.busy),
                    )
                }
                GlassTextField(
                    state = cwd,
                    modifier = Modifier.fillMaxWidth().testTag("directory-path"),
                    label = stringResource(R.string.project_directory),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                val directory = cwd.text.toString()
                val existing =
                    state.projects
                        .find {
                            it.serverId == serverId && it.cwd == directory.trimEnd('/').ifEmpty { "/" }
                        }.takeIf { directory.startsWith('/') }
                Text(
                    stringResource(if (existing != null) R.string.workspace_directory_added else R.string.workspace_directory_hint),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (existing == null) {
                    GlassTextField(
                        state = name,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.project_name),
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                }
                DialogAction(
                    text =
                        stringResource(
                            when {
                                createProjectOnly -> R.string.workspace_add
                                existing != null -> R.string.thread_new
                                else -> R.string.workspace_add_and_start
                            },
                        ),
                    onClick = {
                        val selected = serverId ?: return@DialogAction
                        actions.createProject(selected, name.text.trim().toString(), directory, startThread = !createProjectOnly)
                        onCreated()
                    },
                    enabled = serverId != null && directory.startsWith('/') && (!createProjectOnly || existing == null) && !state.busy,
                    role = GlassDialogButtonRole.Primary,
                )
            }
            DialogAction(
                text = stringResource(if (addingProject) R.string.workspace_back_to_projects else R.string.cancel),
                onClick = { if (addingProject) addingProject = false else onDismiss() },
            )
        }
    }
}

@Composable
private fun ProjectPicker(
    state: ClientState,
    onPick: (ProjectWorkspace) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    val query = rememberTextFieldState()
    val term = query.text.trim().toString()
    val servers = state.servers.associateBy { it.id }
    val matches =
        state.projects
            .filter {
                it.name.contains(term, true) || it.cwd.contains(term, true) || servers[it.serverId]?.name?.contains(term, true) == true
            }.sortedByDescending { it.id == state.selectedProjectId }
    LazyColumn(
        modifier = Modifier.focusedImePadding().heightIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.project_existing), style = MiuixTheme.textStyles.subtitle)
        }
        item {
            GlassTextField(
                state = query,
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.workspace_search_projects),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                ArrowPreference(title = stringResource(R.string.workspace_add), onClick = onAdd)
            }
        }
        if (matches.isEmpty()) {
            item { Text(stringResource(R.string.workspace_no_projects_found), color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
        }
        items(matches, key = { it.id }) { project ->
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = CardCornerRadius) {
                ArrowPreference(
                    title = project.name,
                    summary = stringResource(R.string.workspace_location, servers.getValue(project.serverId).name, project.cwd),
                    enabled = !state.busy,
                    onClick = { onPick(project) },
                )
            }
        }
        item { DialogAction(stringResource(R.string.cancel), onDismiss) }
    }
}
