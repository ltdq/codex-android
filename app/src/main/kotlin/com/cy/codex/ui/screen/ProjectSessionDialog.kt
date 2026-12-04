package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ProjectWorkspace
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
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
    visible: Boolean = true,
    createProjectOnly: Boolean = false,
    backdrop: Backdrop? = null,
) {
    var addingProject by rememberSaveable { mutableStateOf(false) }
    var serverId by rememberSaveable { mutableStateOf(state.activeServerId ?: state.servers.firstOrNull()?.id) }
    val name = rememberTextFieldState()
    val cwd = rememberTextFieldState()
    var serverIdsBeforeAdd by rememberSaveable { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(state.servers, visible) {
        val beforeAdd = serverIdsBeforeAdd
        val added = beforeAdd?.let { ids -> state.servers.lastOrNull { it.id !in ids } }
        if (added != null) {
            serverId = added.id
            serverIdsBeforeAdd = null
        } else if (state.servers.none { it.id == serverId }) {
            serverId = state.servers.firstOrNull()?.id
        }
    }
    if (!visible) return
    val chooseProject = !createProjectOnly && !addingProject && state.projects.isNotEmpty()
    val addServer = {
        serverIdsBeforeAdd = state.servers.map { it.id }
        onAddServer()
    }
    GlassDialog(
        show = true,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title = stringResource(if (createProjectOnly || addingProject) R.string.workspace_add else R.string.thread_new),
    ) {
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
            return@GlassDialog
        }
        Column(
            Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.servers.isEmpty()) {
                Text(stringResource(R.string.workspace_need_server))
                Button(onClick = addServer, colors = ButtonDefaults.buttonColorsPrimary(), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.server_add))
                }
            } else {
                Text(stringResource(R.string.project_server), style = MiuixTheme.textStyles.subtitle)
                Card(Modifier.fillMaxWidth()) {
                    state.servers.forEach { server ->
                        RadioButtonPreference(
                            title = server.name,
                            summary =
                                stringResource(
                                    R.string.server_endpoint,
                                    server.profile.username,
                                    server.profile.host,
                                    server.profile.port,
                                ),
                            selected = serverId == server.id,
                            onClick = { serverId = server.id },
                        )
                    }
                    ArrowPreference(title = stringResource(R.string.server_add), onClick = addServer)
                }
                TextField(
                    state = cwd,
                    modifier = Modifier.fillMaxWidth(),
                    label = stringResource(R.string.project_directory),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                val directory = cwd.text.trim().toString()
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
                    TextField(
                        state = name,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.project_name),
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                }
                Button(
                    onClick = {
                        val selected = serverId ?: return@Button
                        actions.createProject(selected, name.text.trim().toString(), directory, startThread = !createProjectOnly)
                        onCreated()
                    },
                    enabled = serverId != null && directory.startsWith('/') && (!createProjectOnly || existing == null) && !state.busy,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            when {
                                createProjectOnly -> R.string.workspace_add
                                existing != null -> R.string.thread_new
                                else -> R.string.workspace_add_and_start
                            },
                        ),
                    )
                }
            }
            TextButton(
                text = stringResource(if (addingProject) R.string.workspace_back_to_projects else R.string.cancel),
                onClick = { if (addingProject) addingProject = false else onDismiss() },
                modifier = Modifier.fillMaxWidth(),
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
        modifier = Modifier.heightIn(max = 560.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text(stringResource(R.string.project_existing), style = MiuixTheme.textStyles.subtitle)
        }
        item {
            TextField(
                state = query,
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.workspace_search_projects),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
        }
        item {
            ArrowPreference(title = stringResource(R.string.workspace_add), onClick = onAdd)
        }
        if (matches.isEmpty()) {
            item { Text(stringResource(R.string.workspace_no_projects_found), color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
        }
        items(matches, key = { it.id }) { project ->
            Card(Modifier.fillMaxWidth()) {
                ArrowPreference(
                    title = project.name,
                    summary = stringResource(R.string.workspace_location, servers.getValue(project.serverId).name, project.cwd),
                    enabled = !state.busy,
                    onClick = { onPick(project) },
                )
            }
        }
        item { TextButton(text = stringResource(R.string.cancel), onClick = onDismiss, modifier = Modifier.fillMaxWidth()) }
    }
}
