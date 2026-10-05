package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.ui.component.rememberBoundTextFieldState
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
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
    var serverId by rememberSaveable { mutableStateOf(state.activeServerId) }
    var name by rememberSaveable { mutableStateOf("") }
    var cwd by rememberSaveable { mutableStateOf("") }
    var serverIdsBeforeAdd by rememberSaveable { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(state.servers, visible) {
        val beforeAdd = serverIdsBeforeAdd
        val added =
            beforeAdd?.let { previous ->
                state.servers.lastOrNull { it.id !in previous }
            }
        if (added != null) {
            serverId = added.id
            serverIdsBeforeAdd = null
        } else if (state.servers.none { it.id == serverId }) {
            serverId = state.servers.firstOrNull()?.id
        }
    }
    if (!visible) return
    GlassDialog(
        show = true,
        onDismissRequest = onDismiss,
        backdrop = backdrop,
        title =
            stringResource(
                if (createProjectOnly) R.string.project_create else R.string.thread_new,
            ),
        summary =
            stringResource(
                if (createProjectOnly) {
                    R.string.project_new_description
                } else {
                    R.string.session_new_description
                },
            ),
    ) {
        Column(
            Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!createProjectOnly && state.projects.isNotEmpty()) {
                Text(
                    stringResource(R.string.project_existing),
                    style = MiuixTheme.textStyles.subtitle,
                )
                state.projects.forEach { project ->
                    val server = state.servers.find { it.id == project.serverId }
                    if (server != null) {
                        val selected = project.serverId == serverId && project.cwd == cwd
                        ChoiceButton(
                            text =
                                stringResource(
                                    R.string.project_server_pair,
                                    project.name,
                                    server.name,
                                ),
                            selected = selected,
                            onClick = {
                                serverId = project.serverId
                                name = project.name
                                cwd = project.cwd
                            },
                        )
                    }
                }
            }
            TextField(
                state = rememberBoundTextFieldState(name) { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.project_name),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            TextField(
                state = rememberBoundTextFieldState(cwd) { cwd = it },
                modifier = Modifier.fillMaxWidth(),
                label = stringResource(R.string.project_directory),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            Text(
                stringResource(R.string.project_server),
                style = MiuixTheme.textStyles.subtitle,
            )
            if (state.servers.isEmpty()) {
                Text(
                    stringResource(R.string.servers_empty),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            state.servers.forEach { server ->
                ChoiceButton(
                    text = server.name,
                    selected = serverId == server.id,
                    onClick = { serverId = server.id },
                )
            }
            Button(
                onClick = {
                    serverIdsBeforeAdd = state.servers.map { it.id }
                    onAddServer()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.server_add)) }
            Button(
                onClick = {
                    val selected = serverId ?: return@Button
                    actions.createProject(
                        serverId = selected,
                        name = name.trim(),
                        cwd = cwd.trim(),
                        startThread = !createProjectOnly,
                    )
                    onCreated()
                },
                enabled =
                    state.servers.any { it.id == serverId } &&
                        cwd.trim().startsWith('/') && !state.busy,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        if (createProjectOnly) R.string.project_create else R.string.session_create,
                    ),
                )
            }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

@Composable
private fun ChoiceButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        colors =
            if (selected) {
                ButtonDefaults.buttonColorsPrimary()
            } else {
                ButtonDefaults.buttonColors()
            },
        modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
    ) { Text(text) }
}
