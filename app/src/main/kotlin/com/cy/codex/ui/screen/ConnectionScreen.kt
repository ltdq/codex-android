package com.cy.codex.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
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
import com.cy.codex.ui.component.DialogTarget
import com.cy.codex.ui.component.DigitsInputTransform
import com.cy.codex.ui.component.PasswordOutputTransform
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.component.focusedImePadding
import com.cy.codex.ui.styles.shellSurfaceTones
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConnectionScreen(
    state: ClientState,
    actions: ClientActions,
    pageInsets: WindowInsets,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    onBack: (() -> Unit)? = null,
) {
    var accountOnly by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    if (editing) {
        key(editingId, accountOnly) {
            ServerEditor(
                accountOnly = accountOnly,
                backdrop = backdrop,
                pageInsets = pageInsets,
                server = state.servers.find { it.id == editingId },
                state = state,
                actions = actions,
                onCancel = { editing = false },
                onRemove = { deletingId = editingId },
                onSaved = { editing = false },
                modifier = modifier,
            )
        }
    } else {
        RemoteConnectionsScreen(
            state = state,
            actions = actions,
            pageInsets = pageInsets,
            modifier = modifier,
            backdrop = backdrop,
            onBack = onBack,
            onAddAccount = {
                accountOnly = true
                editingId = null
                editing = true
                actions.dismissError()
            },
            onEdit = { id ->
                accountOnly = false
                editingId = id
                editing = true
                actions.dismissError()
            },
        )
    }
    DialogTarget(state.servers.find { it.id == deletingId }) { server, show, finish ->
        ShellDialog(
            show = show,
            onDismissFinished = finish,
            onDismissRequest = { deletingId = null },
            backdrop = backdrop,
            title = stringResource(R.string.server_remove_title, server.name),
            summary = stringResource(R.string.server_remove_description),
        ) {
            RemoveActions(
                label = stringResource(R.string.server_remove),
                enabled = show && !state.busy,
                onCancel = { deletingId = null },
                onConfirm = {
                    deletingId = null
                    editing = false
                    actions.removeServer(server.id)
                },
            )
        }
    }
}

private enum class AuthenticationMethod(
    val label: Int,
) {
    Password(R.string.server_auth_password),
    Key(R.string.server_auth_key),
}

@Composable
internal fun ServerEditor(
    accountOnly: Boolean,
    backdrop: Backdrop?,
    pageInsets: WindowInsets,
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
    var selectedAccountId by rememberSaveable(server?.id, accountOnly) {
        mutableStateOf(if (accountOnly) null else server?.accountId ?: state.sshAccounts.firstOrNull()?.id)
    }
    val selectedAccount = state.sshAccounts.find { it.id == selectedAccountId }
    val label = rememberTextFieldState()
    val username = remember { TextFieldState() }
    val port = rememberTextFieldState((server?.profile?.port ?: 22).toString())
    val command = rememberTextFieldState(server?.profile?.codexCommand ?: "codex")
    var advanced by rememberSaveable(server?.id) {
        mutableStateOf((server?.profile?.port ?: 22) != 22 || (server?.profile?.codexCommand ?: "codex") != "codex")
    }
    var chosenMethod by rememberSaveable(server?.id) {
        mutableStateOf(AuthenticationMethod.Password)
    }
    val notify = rememberErrorToast()
    val resources = LocalResources.current
    // Secrets intentionally have no SaveableStateRegistry or disk representation.
    val password = remember(server?.id) { TextFieldState() }
    val keyInput = remember(server?.id) { PrivateKeyInputState() }
    var pendingRevision by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(state.serverSaveRevision, state.error, pendingRevision) {
        val revision = pendingRevision ?: return@LaunchedEffect
        if (state.serverSaveRevision != revision) {
            password.clearText()
            keyInput.clear()
            pendingRevision = null
            onSaved()
        } else if (state.error != null) {
            pendingRevision = null
        }
    }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var savingAccount by remember { mutableStateOf(false) }
    val enabled = pendingRevision == null && !savingAccount
    BackHandler { if (enabled) onCancel() }
    val profile =
        SshProfile(
            host = host.text.trim().toString(),
            port = port.text.toString().toIntOrNull() ?: 0,
            username = username.text.trim().toString(),
            codexCommand = command.text.trim().toString(),
        )
    val methods = AuthenticationMethod.entries
    val method = chosenMethod
    val problem =
        when {
            !accountOnly && name.text.isBlank() -> R.string.server_missing_name
            !accountOnly && (profile.host.isEmpty() || profile.host.any(Char::isWhitespace)) -> R.string.server_missing_host
            !accountOnly && profile.port !in 1..65535 -> R.string.server_invalid_port
            !accountOnly && profile.codexCommand.isEmpty() -> R.string.server_missing_command
            selectedAccount != null -> null
            label.text.isBlank() -> R.string.ssh_missing_label
            profile.username.isEmpty() -> R.string.server_missing_user
            method == AuthenticationMethod.Password && password.text.isEmpty() -> R.string.server_missing_password
            method == AuthenticationMethod.Key && !keyInput.hasKey -> R.string.server_missing_key
            else -> null
        }
    val scrollState = rememberScrollState()
    SettingsScaffold(
        title =
            stringResource(
                when {
                    accountOnly -> R.string.ssh_add_account
                    server == null -> R.string.server_add
                    else -> R.string.server_edit_title
                },
            ),
        modifier = modifier.focusedImePadding(),
        pageInsets = pageInsets,
        isScrolled = scrollState.canScrollBackward,
        onBack = onCancel.takeIf { enabled },
    ) { scrollModifier, padding ->
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .then(scrollModifier)
                .verticalScroll(scrollState, overscrollEffect = null)
                .padding(padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!accountOnly) {
                EditorFields {
                    GlassTextField(
                        state = name,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = stringResource(R.string.server_name),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                    GlassTextField(
                        state = host,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = stringResource(R.string.connection_host),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                    GlassDropdownPreference(
                        backdrop = backdrop,
                        title = stringResource(R.string.ssh_account),
                        items = state.sshAccounts.map { it.label } + stringResource(R.string.ssh_add_account),
                        selectedIndex = state.sshAccounts.indexOf(selectedAccount).takeIf { it >= 0 } ?: state.sshAccounts.size,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        enabled = enabled,
                        onSelectedIndexChange = { selectedAccountId = state.sshAccounts.getOrNull(it)?.id },
                    )
                }
            }
            if (selectedAccount == null) {
                EditorFields {
                    GlassTextField(
                        state = label,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = stringResource(R.string.ssh_account_label),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                    GlassTextField(
                        state = username,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = stringResource(R.string.connection_user),
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                    GlassDropdownPreference(
                        backdrop = backdrop,
                        title = stringResource(R.string.server_auth_method),
                        items = methods.map { stringResource(it.label) },
                        selectedIndex = methods.indexOf(method),
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        enabled = enabled,
                        onSelectedIndexChange = {
                            chosenMethod = methods[it]
                        },
                    )
                    when (method) {
                        AuthenticationMethod.Password -> {
                            DisposableEffect(password) { onDispose { password.clearText() } }
                            GlassTextField(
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
                            PrivateKeyInput(keyInput, enabled)
                        }
                    }
                }
            }
            Text(
                stringResource(R.string.server_credentials_storage),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (!accountOnly) {
                TextButton(
                    text = stringResource(if (advanced) R.string.server_hide_advanced else R.string.server_show_advanced),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { advanced = !advanced },
                    enabled = enabled,
                )
                if (advanced) {
                    EditorFields {
                        GlassTextField(
                            state = port,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = enabled,
                            label = stringResource(R.string.connection_port),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                            lineLimits = TextFieldLineLimits.SingleLine,
                            inputTransformation = DigitsInputTransform(5),
                        )
                        GlassTextField(
                            state = command,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = enabled,
                            label = stringResource(R.string.connection_command),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                            lineLimits = TextFieldLineLimits.SingleLine,
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onCancel, modifier = Modifier.weight(1f), enabled = enabled) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        focusManager.clearFocus()
                        if (problem == null) {
                            val newPassword =
                                if (selectedAccount == null &&
                                    method == AuthenticationMethod.Password
                                ) {
                                    password.text.toString()
                                } else {
                                    ""
                                }
                            val newKey = if (selectedAccount == null && method == AuthenticationMethod.Key) keyInput.copyKey() else null
                            val newPassphrase = if (newKey != null) keyInput.passphrase.text.toString() else ""
                            if (accountOnly) {
                                savingAccount = true
                                scope.launch {
                                    try {
                                        actions
                                            .createSshAccount(label.text.toString(), profile.username, newPassword, newKey, newPassphrase)
                                        onSaved()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        notify(error.localizedMessage ?: resources.getString(R.string.ssh_key_unavailable))
                                    } finally {
                                        savingAccount = false
                                    }
                                }
                            } else {
                                pendingRevision = state.serverSaveRevision
                                actions.saveServer(
                                    server?.id,
                                    name.text.trim().toString(),
                                    profile,
                                    newPassword,
                                    newKey,
                                    newPassphrase,
                                    selectedAccount?.id,
                                    label.text.toString(),
                                )
                            }
                        } else {
                            if (problem == R.string.server_invalid_port || problem == R.string.server_missing_command) advanced = true
                            notify(resources.getString(problem))
                        }
                    },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    enabled = enabled && !state.busy,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(if (enabled) R.string.server_save else R.string.server_saving)) }
            }
            if (server != null) {
                TextButton(
                    text = stringResource(R.string.server_remove),
                    colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onRemove,
                    enabled = enabled && !state.busy,
                )
            }
        }
    }
}

@Composable
private fun EditorFields(content: @Composable ColumnScope.() -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 26.dp,
        colors = GlassCardDefaults.colors(color = shellSurfaceTones().card),
        insideMargin = PaddingValues(10.dp),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
internal fun HostKeyDialog(
    challenge: HostChallenge,
    actions: ClientActions,
    backdrop: Backdrop? = null,
    show: Boolean = true,
    onDismissFinished: (() -> Unit)? = null,
) {
    ShellDialog(
        show = show,
        onDismissRequest = actions::rejectHost,
        onDismissFinished = onDismissFinished,
        backdrop = backdrop,
        title = stringResource(if (challenge.changed) R.string.server_host_changed_title else R.string.host_title),
        summary = stringResource(if (challenge.changed) R.string.host_changed else R.string.host_unknown),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                GlassCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Text(challenge.host)
                    if (challenge.changed) {
                        Text(stringResource(R.string.ssh_previous_pin), modifier = Modifier.padding(top = 12.dp))
                        Fingerprint(challenge.previousFingerprint)
                        Text(stringResource(R.string.ssh_presented_pin), modifier = Modifier.padding(top = 12.dp))
                    }
                    Fingerprint(challenge.fingerprint)
                }
            }
            DialogAction(
                text = stringResource(if (challenge.changed) R.string.server_host_replace else R.string.host_trust),
                onClick = actions::trustHost,
                enabled = show,
                role = GlassDialogButtonRole.Primary,
            )
            DialogAction(stringResource(R.string.cancel), onClick = actions::rejectHost, enabled = show)
        }
    }
}

@Composable
internal fun Fingerprint(value: String) {
    SelectionContainer {
        Text(
            value,
            fontFamily = FontFamily.Monospace,
            style = MiuixTheme.textStyles.body2,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
