package com.cy.codex.ui.screen

import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.remote.SshProfile
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.HostChallenge
import com.cy.codex.state.RemoteServer
import com.cy.codex.ui.component.DialogAction
import com.cy.codex.ui.component.DigitsInputTransform
import com.cy.codex.ui.component.PasswordOutputTransform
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
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConnectionScreen(
    state: ClientState,
    actions: ClientActions,
    modifier: Modifier = Modifier,
    addServerRequested: Boolean = false,
    onAddServerHandled: () -> Unit,
    onServerSaved: () -> Unit,
    backdrop: Backdrop? = null,
    onAddServerCancelled: () -> Unit,
    section: SettingsSection = SettingsSection.Connections,
) {
    if (section == SettingsSection.System) {
        SystemSettingsScreen(modifier)
        return
    }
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
    val cancelEditor = {
        editing = false
        if (editingId == null) onAddServerCancelled()
    }
    if (editing) {
        key(editingId) {
            ServerEditor(
                server = state.servers.find { it.id == editingId },
                state = state,
                actions = actions,
                onCancel = cancelEditor,
                onRemove = { deletingId = editingId },
                onSaved = {
                    editing = false
                    onServerSaved()
                },
                modifier = modifier,
            )
        }
    } else {
        RemoteConnectionsScreen(
            state = state,
            actions = actions,
            modifier = modifier,
            onEdit = { id ->
                editingId = id
                editing = true
                actions.dismissError()
            },
        )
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
                DialogAction(
                    text = stringResource(R.string.server_remove),
                    onClick = {
                        actions.removeServer(server.id)
                        editing = false
                        deletingId = null
                    },
                    enabled = !state.busy,
                    role = GlassDialogButtonRole.Destructive,
                )
                DialogAction(stringResource(R.string.cancel), onClick = { deletingId = null })
            }
        }
    }
}

private enum class AuthenticationMethod(
    val label: Int,
) {
    Saved(R.string.server_auth_saved),
    Password(R.string.server_auth_password),
    Key(R.string.server_auth_key),
}

@Composable
private fun ServerEditor(
    server: RemoteServer?,
    state: ClientState,
    actions: ClientActions,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val name = rememberTextFieldState(server?.name.orEmpty())
    val host = rememberTextFieldState(server?.profile?.host.orEmpty())
    val username = rememberTextFieldState(server?.profile?.username.orEmpty())
    val port = rememberTextFieldState((server?.profile?.port ?: 22).toString())
    val command = rememberTextFieldState(server?.profile?.codexCommand ?: "codex")
    var advanced by rememberSaveable(server?.id) {
        mutableStateOf((server?.profile?.port ?: 22) != 22 || (server?.profile?.codexCommand ?: "codex") != "codex")
    }
    var chosenMethod by rememberSaveable(server?.id) {
        mutableStateOf(if (server == null) AuthenticationMethod.Password else AuthenticationMethod.Saved)
    }
    var submitted by rememberSaveable(server?.id) { mutableStateOf(false) }
    // Secrets intentionally have no SaveableStateRegistry or disk representation.
    val password = remember(server?.id) { TextFieldState() }
    val passphrase = remember(server?.id) { TextFieldState() }
    var privateKey by remember(server?.id) { mutableStateOf<ByteArray?>(null) }
    var keyName by remember(server?.id) { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    var pendingRevision by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.serverSaveRevision, state.error, pendingRevision) {
        val revision = pendingRevision ?: return@LaunchedEffect
        if (state.serverSaveRevision != revision) {
            password.clearText()
            passphrase.clearText()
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
    val focusManager = LocalFocusManager.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val keyLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    try {
                        val (filename, bytes) =
                            withContext(Dispatchers.IO) {
                                val resolver = context.contentResolver
                                val filename =
                                    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                                        if (it.moveToFirst()) it.getString(0) else null
                                    }
                                val bytes =
                                    resolver.openInputStream(uri)?.use { input ->
                                        val value = input.readNBytes(128 * 1024 + 1)
                                        require(value.size <= 128 * 1024) {
                                            resources.getString(R.string.connection_key_too_large)
                                        }
                                        value
                                    } ?: error(resources.getString(R.string.server_key_unavailable))
                                filename to bytes
                            }
                        privateKey?.fill(0)
                        privateKey = bytes
                        keyName = filename
                        passphrase.clearText()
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
    BackHandler { if (enabled) onCancel() }
    val profile =
        SshProfile(
            host = host.text.trim().toString(),
            port = port.text.toString().toIntOrNull() ?: 0,
            username = username.text.trim().toString(),
            codexCommand = command.text.trim().toString(),
        )
    val sameAccount =
        server?.profile?.let {
            it.host == profile.host && it.port == profile.port && it.username == profile.username
        } == true
    val methods = AuthenticationMethod.entries.filter { it != AuthenticationMethod.Saved || sameAccount }
    val method = chosenMethod.takeIf { it in methods } ?: AuthenticationMethod.Password
    val problem =
        when {
            name.text.isBlank() -> R.string.server_missing_name
            profile.host.isEmpty() || profile.host.any(Char::isWhitespace) -> R.string.server_missing_host
            profile.username.isEmpty() -> R.string.server_missing_user
            profile.port !in 1..65535 -> R.string.server_invalid_port
            profile.codexCommand.isEmpty() -> R.string.server_missing_command
            !profile.isValid -> R.string.client_invalid_profile
            method == AuthenticationMethod.Password && password.text.isEmpty() -> R.string.server_missing_password
            method == AuthenticationMethod.Key && privateKey == null -> R.string.server_missing_key
            else -> null
        }
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(if (server == null) R.string.server_add else R.string.server_edit_title),
                modifier = Modifier.semantics { heading() },
                style = MiuixTheme.textStyles.title2,
            )
            TextField(
                state = name,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                label = stringResource(R.string.server_name),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            TextField(
                state = host,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                label = stringResource(R.string.connection_host),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            TextField(
                state = username,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                label = stringResource(R.string.connection_user),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                lineLimits = TextFieldLineLimits.SingleLine,
            )
            WindowDropdownPreference(
                title = stringResource(R.string.server_auth_method),
                items = methods.map { stringResource(it.label) },
                selectedIndex = methods.indexOf(method),
                insideMargin = PaddingValues(vertical = 8.dp),
                enabled = enabled,
                onSelectedIndexChange = {
                    chosenMethod = methods[it]
                    importError = null
                },
            )
            when (method) {
                AuthenticationMethod.Saved -> {}

                AuthenticationMethod.Password -> {
                    TextField(
                        state = password,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = stringResource(R.string.connection_password),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        lineLimits = TextFieldLineLimits.SingleLine,
                        outputTransformation = PasswordOutputTransform,
                    )
                }

                AuthenticationMethod.Key -> {
                    Button(
                        onClick = { keyLauncher.launch(arrayOf("*/*")) },
                        enabled = enabled,
                    ) { Text(stringResource(if (privateKey == null) R.string.connection_key else R.string.server_replace_key)) }
                    if (privateKey != null) {
                        keyName?.let { Text(it, style = MiuixTheme.textStyles.body2) }
                        TextField(
                            state = passphrase,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = enabled,
                            label = stringResource(R.string.connection_passphrase),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            lineLimits = TextFieldLineLimits.SingleLine,
                            outputTransformation = PasswordOutputTransform,
                        )
                    }
                    importError?.let { Text(it, color = MiuixTheme.colorScheme.error) }
                }
            }
            Text(
                stringResource(R.string.server_credentials_storage),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            TextButton(
                text = stringResource(if (advanced) R.string.server_hide_advanced else R.string.server_show_advanced),
                onClick = { advanced = !advanced },
                enabled = enabled,
            )
            if (advanced) {
                TextField(
                    state = port,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    label = stringResource(R.string.connection_port),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    inputTransformation = DigitsInputTransform(5),
                )
                TextField(
                    state = command,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = enabled,
                    label = stringResource(R.string.connection_command),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
            }
            if (submitted && problem != null) {
                Text(
                    stringResource(problem),
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Button(
                onClick = {
                    focusManager.clearFocus()
                    submitted = true
                    if (problem == null) {
                        pendingRevision = state.serverSaveRevision
                        actions.saveServer(
                            server?.id,
                            name.text.trim().toString(),
                            profile,
                            if (method == AuthenticationMethod.Password) password.text.toString() else "",
                            if (method == AuthenticationMethod.Key) privateKey?.copyOf() else null,
                            if (method == AuthenticationMethod.Key) passphrase.text.toString() else "",
                        )
                    } else if (problem == R.string.server_invalid_port || problem == R.string.server_missing_command) {
                        advanced = true
                    }
                },
                colors = ButtonDefaults.buttonColorsPrimary(),
                enabled = enabled && !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(if (enabled) R.string.server_save else R.string.server_saving)) }
            Button(onClick = onCancel, modifier = Modifier.fillMaxWidth(), enabled = enabled) {
                Text(stringResource(R.string.cancel))
            }
            if (server != null) {
                TextButton(
                    text = stringResource(R.string.server_remove),
                    onClick = onRemove,
                    enabled = enabled && !state.busy,
                )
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
        title = stringResource(if (challenge.changed) R.string.server_host_changed_title else R.string.host_title),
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
            DialogAction(
                text = stringResource(if (challenge.changed) R.string.server_host_replace else R.string.host_trust),
                onClick = actions::trustHost,
                role = GlassDialogButtonRole.Primary,
            )
            DialogAction(stringResource(R.string.cancel), onClick = actions::rejectHost)
        }
    }
}
