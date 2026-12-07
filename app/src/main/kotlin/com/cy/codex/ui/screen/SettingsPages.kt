package com.cy.codex.ui.screen

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.RemoteServer
import com.cy.codex.state.SshAccount
import com.cy.codex.state.SshAccountDetails
import com.cy.codex.ui.component.DialogAction
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.styles.shellSurfaceTones
import com.cy.codex.ui.styles.shellWindowInsets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal enum class SettingsSection(
    val title: Int,
) {
    Connections(R.string.servers_title),
    System(R.string.server_system_settings),
}

@Composable
internal fun SystemSettingsScreen(modifier: Modifier) {
    val context = LocalContext.current
    SettingsPage(SettingsSection.System, modifier) {
        item {
            SettingsCard {
                ArrowPreference(
                    title = stringResource(R.string.notification_settings),
                    summary = stringResource(R.string.notification_settings_summary),
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                ArrowPreference(
                    title = stringResource(R.string.network_settings),
                    summary = stringResource(R.string.network_settings_summary),
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                )
            }
        }
    }
}

@Composable
internal fun RemoteConnectionsScreen(
    state: ClientState,
    actions: ClientActions,
    modifier: Modifier,
    onEdit: (String?) -> Unit,
    backdrop: Backdrop?,
    onAddAccount: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var opened by remember { mutableStateOf<Pair<SshAccount, SshAccountDetails>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var authenticating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<SshAccount?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { opened = null }

    fun runAccountAction(block: suspend () -> Unit) {
        authenticating = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.localizedMessage
            } finally {
                authenticating = false
            }
        }
    }
    SettingsPage(SettingsSection.Connections, modifier) {
        if (state.servers.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.servers_description),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        item {
            Button(onClick = { onEdit(null) }, colors = ButtonDefaults.buttonColorsPrimary()) {
                Text(stringResource(R.string.server_add))
            }
        }
        items(state.servers, key = { "server-${it.id}" }) { server ->
            ServerCard(server, state, actions, onEdit = { onEdit(server.id) })
        }
        item {
            Text(stringResource(R.string.ssh_accounts), style = MiuixTheme.textStyles.title2)
        }
        items(state.sshAccounts, key = { "account-${it.id}" }) { account ->
            SettingsCard {
                ArrowPreference(
                    title = account.label,
                    enabled = !authenticating && !state.busy,
                    onClick = { runAccountAction { opened = account to actions.viewSshAccount(account.id) } },
                )
                if (state.servers.none { it.accountId == account.id }) {
                    TextButton(
                        text = stringResource(R.string.ssh_remove_account),
                        onClick = { deleting = account },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
        item { Button(onClick = onAddAccount, enabled = !authenticating && !state.busy) { Text(stringResource(R.string.ssh_add_account)) } }
    }
    opened?.let { (account, details) ->
        ShellDialog(show = true, onDismissRequest = { opened = null }, backdrop = backdrop, title = account.label) {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.ssh_login_user, details.username))
                Text(stringResource(if (details.usesKey) R.string.server_auth_key else R.string.server_auth_password))
                details.hosts.forEach { (host, fingerprint) ->
                    Text(host)
                    Text(fingerprint.ifEmpty { stringResource(R.string.ssh_host_unverified) }, style = MiuixTheme.textStyles.body2)
                }
                DialogAction(stringResource(R.string.cancel), onClick = { opened = null })
            }
        }
    }
    deleting?.let { account ->
        ShellDialog(
            show = true,
            onDismissRequest = { deleting = null },
            backdrop = backdrop,
            title = stringResource(R.string.ssh_confirm_remove, account.label),
            summary = stringResource(R.string.ssh_remove_description),
        ) {
            DialogAction(
                stringResource(R.string.ssh_remove_account),
                onClick = {
                    deleting = null
                    runAccountAction { actions.removeSshAccount(account.id) }
                },
                role = GlassDialogButtonRole.Destructive,
            )
            DialogAction(stringResource(R.string.cancel), onClick = { deleting = null })
        }
    }
    error?.let { message ->
        ShellDialog(show = true, onDismissRequest = {
            error = null
        }, backdrop = backdrop, title = stringResource(R.string.ssh_account), summary = message) {
            DialogAction(stringResource(R.string.cancel), onClick = { error = null })
        }
    }
}

@Composable
private fun ServerCard(
    server: RemoteServer,
    state: ClientState,
    actions: ClientActions,
    onEdit: () -> Unit,
) {
    val status = if (server.id == state.activeServerId) state.connection else ConnectionStatus.DISCONNECTED
    SettingsCard {
        ArrowPreference(
            title = server.name,
            summary =
                stringResource(
                    R.string.server_endpoint,
                    state.sshAccounts.firstOrNull { it.id == server.accountId }?.label ?: server.name,
                    server.profile.host,
                    server.profile.port,
                ),
            onClick = onEdit,
        )
        HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(
                    when (status) {
                        ConnectionStatus.DISCONNECTED -> R.string.connection_disconnected
                        ConnectionStatus.CONNECTING -> R.string.connection_connecting
                        ConnectionStatus.VERIFYING_HOST -> R.string.connection_verifying
                        ConnectionStatus.CONNECTED -> R.string.connection_connected
                    },
                ),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (status == ConnectionStatus.CONNECTED) {
                if (state.serverVersion.isNotBlank()) {
                    Text(stringResource(R.string.connection_version, state.serverVersion), style = MiuixTheme.textStyles.body2)
                }
                if (state.account.isNotBlank()) {
                    Text(stringResource(R.string.connection_account, state.account), style = MiuixTheme.textStyles.body2)
                }
            }
            when (status) {
                ConnectionStatus.CONNECTING, ConnectionStatus.VERIFYING_HOST -> {
                    TextButton(text = stringResource(R.string.connection_cancel), onClick = actions::disconnect)
                }

                ConnectionStatus.CONNECTED -> {
                    TextButton(text = stringResource(R.string.connection_disconnect), onClick = actions::disconnect)
                }

                ConnectionStatus.DISCONNECTED -> {
                    Button(onClick = { actions.connectServer(server.id) }, enabled = !state.busy) {
                        Text(stringResource(R.string.connection_connect))
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage(
    section: SettingsSection,
    modifier: Modifier,
    content: LazyListScope.() -> Unit,
) {
    val safe = shellWindowInsets.asPaddingValues()
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 768.dp).fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = safe.calculateTopPadding() + 24.dp,
                    bottom = safe.calculateBottomPadding() + 24.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(
                    stringResource(section.title),
                    modifier = Modifier.semantics { heading() },
                    style = MiuixTheme.textStyles.title2,
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = shellSurfaceTones().card),
        content = content,
    )
}
