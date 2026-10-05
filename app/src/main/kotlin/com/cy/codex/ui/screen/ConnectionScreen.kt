package com.cy.codex.ui.screen

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.HostChallenge
import com.cy.codex.state.RemoteServer
import com.cy.codex.ui.component.DigitsInputTransform
import com.cy.codex.ui.component.PasswordOutputTransform
import com.cy.codex.ui.component.rememberBoundTextFieldState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConnectionScreen(
    state: ClientState,
    actions: ClientActions,
    modifier: Modifier = Modifier,
    addServerRequested: Boolean = false,
    onAddServerHandled: () -> Unit = {},
    onServerSaved: () -> Unit = {},
    backdrop: Backdrop? = null,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(addServerRequested) {
        if (addServerRequested) {
            editingId = null
            editing = true
            actions.dismissError()
            onAddServerHandled()
        }
    }
    BackHandler(editing) { editing = false }
    if (editing) {
        ServerEditor(
            server = state.servers.find { it.id == editingId },
            state = state,
            actions = actions,
            onCancel = { editing = false },
            onSaved = {
                editing = false
                onServerSaved()
            },
            modifier = modifier,
        )
        return
    }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.servers_title), style = MiuixTheme.textStyles.title1)
        Text(
            stringResource(R.string.servers_description),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Button(
            onClick = {
                editingId = null
                editing = true
                actions.dismissError()
            },
            colors = ButtonDefaults.buttonColorsPrimary(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.server_add)) }
        if (state.servers.isEmpty()) {
            Text(
                stringResource(R.string.servers_empty),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        state.servers.forEach { server ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(server.name, style = MiuixTheme.textStyles.title4)
                Text(
                    stringResource(
                        R.string.server_endpoint,
                        server.profile.username,
                        server.profile.host,
                        server.profile.port,
                    ),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (state.activeServerId == server.id) {
                    Text(
                        connectionLabel(state.connection),
                        color = MiuixTheme.colorScheme.primary,
                    )
                    if (state.connection == ConnectionStatus.CONNECTED) {
                        if (state.serverVersion.isNotBlank()) {
                            Text(stringResource(R.string.connection_version, state.serverVersion))
                        }
                        if (state.account.isNotBlank()) {
                            Text(stringResource(R.string.connection_account, state.account))
                        }
                        Text(
                            stringResource(R.string.connection_turn_survives),
                            style = MiuixTheme.textStyles.body2,
                        )
                    }
                    if (state.connection != ConnectionStatus.DISCONNECTED) {
                        Button(onClick = actions::disconnect) {
                            Text(stringResource(R.string.connection_disconnect))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        editingId = server.id
                        editing = true
                        actions.dismissError()
                    }) { Text(stringResource(R.string.server_edit)) }
                    TextButton(
                        text = stringResource(R.string.server_remove),
                        onClick = { deletingId = server.id },
                        enabled = !state.busy,
                    )
                }
            }
        }
    }
    state.servers.find { it.id == deletingId }?.let { server ->
        GlassDialog(
            show = true,
            onDismissRequest = { deletingId = null },
            backdrop = backdrop,
            title = stringResource(R.string.server_remove_title, server.name),
            summary = stringResource(R.string.server_remove_description),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        actions.removeServer(server.id)
                        deletingId = null
                    },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.server_remove)) }
                Button(
                    onClick = { deletingId = null },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

@Composable
private fun ServerEditor(
    server: RemoteServer?,
    state: ClientState,
    actions: ClientActions,
    onCancel: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var name by rememberSaveable(server?.id) { mutableStateOf(server?.name.orEmpty()) }
    var host by rememberSaveable(server?.id) { mutableStateOf(server?.profile?.host.orEmpty()) }
    var username by rememberSaveable(server?.id) {
        mutableStateOf(server?.profile?.username.orEmpty())
    }
    var port by rememberSaveable(server?.id) {
        mutableStateOf((server?.profile?.port ?: 22).toString())
    }
    var command by rememberSaveable(server?.id) {
        mutableStateOf(server?.profile?.codexCommand ?: "codex")
    }
    // Secrets intentionally have no SaveableStateRegistry or disk representation.
    var password by remember(server?.id) { mutableStateOf("") }
    var passphrase by remember(server?.id) { mutableStateOf("") }
    var privateKey by remember(server?.id) { mutableStateOf<ByteArray?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var pendingRevision by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.serverSaveRevision, state.error, pendingRevision) {
        val revision = pendingRevision ?: return@LaunchedEffect
        if (state.serverSaveRevision != revision) {
            password = ""
            passphrase = ""
            privateKey?.fill(0)
            privateKey = null
            pendingRevision = null
            onSaved()
        } else if (state.error != null) {
            pendingRevision = null
        }
    }
    DisposableEffect(privateKey) {
        val key = privateKey
        onDispose { key?.fill(0) }
    }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val keyLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    try {
                        val bytes =
                            withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)?.use { input ->
                                    val value = input.readNBytes(128 * 1024 + 1)
                                    require(value.size <= 128 * 1024) {
                                        resources.getString(R.string.connection_key_too_large)
                                    }
                                    value
                                } ?: error(resources.getString(R.string.connection_key))
                            }
                        privateKey?.fill(0)
                        privateKey = bytes
                        password = ""
                        importError = null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        importError =
                            resources.getString(
                                R.string.connection_import_failed,
                                error.message.orEmpty(),
                            )
                    }
                }
            }
        }
    val enabled = pendingRevision == null
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(if (server == null) R.string.server_add else R.string.server_edit_title),
            style = MiuixTheme.textStyles.title1,
        )
        Column(
            Modifier.widthIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextField(
                state = rememberBoundTextFieldState(name) { name = it },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                label = stringResource(R.string.server_name),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            TextField(
                state = rememberBoundTextFieldState(host) { host = it },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                label = stringResource(R.string.connection_host),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    state = rememberBoundTextFieldState(username) { username = it },
                    modifier = Modifier.weight(1f),
                    enabled = enabled,
                    label = stringResource(R.string.connection_user),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                TextField(
                    state = rememberBoundTextFieldState(port) { port = it },
                    modifier = Modifier.weight(0.55f),
                    enabled = enabled,
                    label = stringResource(R.string.connection_port),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    inputTransformation = DigitsInputTransform(5),
                )
            }
            TextField(
                state = rememberBoundTextFieldState(command) { command = it },
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                label = stringResource(R.string.connection_command),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            if (privateKey == null) {
                TextField(
                    state = rememberBoundTextFieldState(password) { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    label = stringResource(R.string.connection_password),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    outputTransformation = PasswordOutputTransform,
                )
                Button(
                    onClick = { keyLauncher.launch(arrayOf("*/*")) },
                    enabled = enabled,
                ) { Text(stringResource(R.string.connection_key)) }
            } else {
                Text(
                    stringResource(R.string.connection_key_loaded),
                    color = MiuixTheme.colorScheme.primary,
                )
                TextField(
                    state = rememberBoundTextFieldState(passphrase) { passphrase = it },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    label = stringResource(R.string.connection_passphrase),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    outputTransformation = PasswordOutputTransform,
                )
                Button(
                    onClick = {
                        privateKey?.fill(0)
                        privateKey = null
                        passphrase = ""
                    },
                    enabled = enabled,
                ) { Text(stringResource(R.string.connection_key_remove)) }
            }
            Text(
                stringResource(R.string.server_credentials),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            importError?.let { Text(it, color = MiuixTheme.colorScheme.primary) }
            val profile =
                SshProfile(
                    host = host.trim(),
                    port = port.toIntOrNull() ?: 0,
                    username = username.trim(),
                    codexCommand = command.trim(),
                )
            val sameAccount =
                server?.profile?.let {
                    it.host == profile.host && it.port == profile.port &&
                        it.username == profile.username
                } == true
            Button(
                onClick = {
                    pendingRevision = state.serverSaveRevision
                    actions.saveServer(
                        server?.id,
                        name.trim(),
                        profile,
                        password,
                        privateKey?.copyOf(),
                        passphrase,
                    )
                },
                colors = ButtonDefaults.buttonColorsPrimary(),
                enabled =
                    enabled && !state.busy && name.isNotBlank() && profile.isValid &&
                        (sameAccount || password.isNotEmpty() || privateKey != null),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.server_save)) }
            Button(onClick = onCancel, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

@Composable
internal fun HostKeyDialog(
    challenge: HostChallenge,
    actions: ClientActions,
    backdrop: Backdrop? = null,
) {
    GlassDialog(
        show = true,
        onDismissRequest = actions::rejectHost,
        backdrop = backdrop,
        title = stringResource(R.string.host_title),
        summary = stringResource(if (challenge.changed) R.string.host_changed else R.string.host_unknown),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(challenge.host)
            SelectionContainer {
                Text(
                    challenge.fingerprint,
                    fontFamily = FontFamily.Monospace,
                    style = MiuixTheme.textStyles.body2,
                )
            }
            Button(
                onClick = actions::trustHost,
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.host_trust)) }
            Button(onClick = actions::rejectHost, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

@Composable
private fun connectionLabel(status: ConnectionStatus): String =
    stringResource(
        when (status) {
            ConnectionStatus.DISCONNECTED -> R.string.connection_disconnected
            ConnectionStatus.CONNECTING -> R.string.connection_connecting
            ConnectionStatus.VERIFYING_HOST -> R.string.connection_verifying
            ConnectionStatus.CONNECTED -> R.string.connection_connected
        },
    )
