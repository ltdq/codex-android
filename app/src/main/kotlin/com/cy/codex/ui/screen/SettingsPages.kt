package com.cy.codex.ui.screen

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.RemoteServer
import com.cy.codex.ui.styles.shellSurfaceTones
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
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
) {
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
        items(state.servers, key = { it.id }) { server ->
            ServerCard(server, state, actions, onEdit = { onEdit(server.id) })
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
            summary = stringResource(R.string.server_endpoint, server.profile.username, server.profile.host, server.profile.port),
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
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 768.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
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
