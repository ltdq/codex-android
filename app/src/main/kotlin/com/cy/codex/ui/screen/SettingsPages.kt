package com.cy.codex.ui.screen

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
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
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.DialogAction
import com.cy.codex.ui.component.DialogTarget
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.styles.LocalWorkspaceViewport
import com.cy.codex.ui.styles.glassStyle
import com.cy.codex.ui.styles.shellSurfaceTones
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private fun LazyListScope.systemSettings() {
    item {
        val context = LocalContext.current
        SmallTitle(stringResource(R.string.server_system_settings))
        SettingsGroup {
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

private sealed interface AccountDialog {
    data class Details(
        val label: String,
        val details: SshAccountDetails,
    ) : AccountDialog

    data class Remove(
        val account: SshAccount,
    ) : AccountDialog
}

@Composable
internal fun RemoteConnectionsScreen(
    state: ClientState,
    actions: ClientActions,
    modifier: Modifier,
    pageInsets: WindowInsets,
    onEdit: (String?) -> Unit,
    backdrop: Backdrop?,
    onAddAccount: () -> Unit,
    onBack: (() -> Unit)?,
) {
    val scope = rememberCoroutineScope()
    val notify = rememberErrorToast()
    var dialog by remember { mutableStateOf<AccountDialog?>(null) }
    var authenticating by remember { mutableStateOf(false) }
    val enabled = !authenticating && !state.busy
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (dialog is AccountDialog.Details) dialog = null
    }

    fun runAccountAction(block: suspend () -> Unit) {
        authenticating = true
        scope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                notify(failure.localizedMessage ?: failure.toString())
            } finally {
                authenticating = false
            }
        }
    }
    SettingsPage(modifier, pageInsets, onBack) {
        item { SmallTitle(stringResource(R.string.servers_title)) }
        if (state.servers.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.servers_description),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        item {
            TextButton(
                text = stringResource(R.string.server_add),
                onClick = { onEdit(null) },
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
        items(state.servers, key = { "server-${it.id}" }, contentType = { "server" }) { server ->
            ServerSettings(server, state, actions, onEdit = { onEdit(server.id) })
        }
        item {
            SmallTitle(
                stringResource(R.string.ssh_accounts),
                modifier = Modifier.semantics { heading() },
                insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        items(state.sshAccounts, key = { "account-${it.id}" }, contentType = { "account" }) { account ->
            SettingsGroup {
                ArrowPreference(
                    title = account.label,
                    enabled = enabled,
                    onClick = { runAccountAction { dialog = AccountDialog.Details(account.label, actions.viewSshAccount(account.id)) } },
                )
                if (state.servers.none { it.accountId == account.id }) {
                    TextButton(
                        text = stringResource(R.string.ssh_remove_account),
                        colors = ButtonDefaults.textButtonColors(textColor = MiuixTheme.colorScheme.error),
                        enabled = enabled,
                        onClick = { dialog = AccountDialog.Remove(account) },
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
            }
        }
        item {
            SettingsGroup {
                ArrowPreference(title = stringResource(R.string.ssh_add_account), onClick = onAddAccount, enabled = enabled)
            }
        }
        systemSettings()
    }
    DialogTarget(dialog) { current, show, finish ->
        ShellDialog(
            show = show,
            onDismissRequest = { dialog = null },
            onDismissFinished = finish,
            backdrop = backdrop,
            title =
                when (current) {
                    is AccountDialog.Details -> current.label
                    is AccountDialog.Remove -> stringResource(R.string.ssh_confirm_remove, current.account.label)
                },
            summary =
                when (current) {
                    is AccountDialog.Details -> null
                    is AccountDialog.Remove -> stringResource(R.string.ssh_remove_description)
                },
        ) {
            when (current) {
                is AccountDialog.Details -> {
                    AccountDetails(current.details) { dialog = null }
                }

                is AccountDialog.Remove -> {
                    RemoveActions(
                        label = stringResource(R.string.ssh_remove_account),
                        enabled = enabled && show,
                        onCancel = { dialog = null },
                        onConfirm = {
                            dialog = null
                            runAccountAction { actions.removeSshAccount(current.account.id) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountDetails(
    details: SshAccountDetails,
    onDismiss: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.weight(1f, fill = false).heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.ssh_login_user, details.username))
            Text(stringResource(if (details.usesKey) R.string.server_auth_key else R.string.server_auth_password))
            details.hosts.forEach { (host, fingerprint) ->
                GlassCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                    Text(host)
                    Fingerprint(fingerprint.ifEmpty { stringResource(R.string.ssh_host_unverified) })
                }
            }
        }
        DialogAction(stringResource(R.string.dismiss), onClick = onDismiss)
    }
}

@Composable
internal fun RemoveActions(
    label: String,
    enabled: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassDialogButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.cancel), style = MiuixTheme.textStyles.button)
        }
        GlassDialogButton(
            onClick = onConfirm,
            enabled = enabled,
            modifier = Modifier.weight(1f),
            role = GlassDialogButtonRole.Destructive,
        ) {
            Text(label, style = MiuixTheme.textStyles.button)
        }
    }
}

@Composable
private fun ServerSettings(
    server: RemoteServer,
    state: ClientState,
    actions: ClientActions,
    onEdit: () -> Unit,
) {
    val status = state.connectionFor(server.id)
    SettingsGroup {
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
                stringResource(status.labelResource()),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (status == ConnectionStatus.CONNECTED && server.id == state.activeServerId) {
                if (state.serverVersion.isNotBlank()) {
                    Text(stringResource(R.string.connection_version, state.serverVersion), style = MiuixTheme.textStyles.body2)
                }
                if (state.account.isNotBlank()) {
                    Text(stringResource(R.string.connection_account, state.account), style = MiuixTheme.textStyles.body2)
                }
            }
            val disconnected = status == ConnectionStatus.DISCONNECTED
            TextButton(
                text =
                    stringResource(
                        when (status) {
                            ConnectionStatus.CONNECTING, ConnectionStatus.VERIFYING_HOST -> R.string.connection_cancel
                            ConnectionStatus.CONNECTED -> R.string.connection_disconnect
                            ConnectionStatus.DISCONNECTED -> R.string.connection_connect
                        },
                    ),
                onClick = { if (disconnected) actions.connectServer(server.id) else actions.disconnectServer(server.id) },
                modifier = Modifier.fillMaxWidth(),
                enabled = !disconnected || !state.busy || state.restoring,
            )
        }
    }
}

@Composable
private fun SettingsPage(
    modifier: Modifier,
    pageInsets: WindowInsets,
    onBack: (() -> Unit)?,
    content: LazyListScope.() -> Unit,
) {
    val listState = rememberLazyListState()
    SettingsScaffold(
        title = stringResource(R.string.nav_settings),
        onBack = onBack,
        modifier = modifier,
        pageInsets = pageInsets,
        isScrolled = listState.canScrollBackward,
    ) { scrollModifier, padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 768.dp).then(scrollModifier),
            contentPadding = padding,
            overscrollEffect = null,
            content = content,
        )
    }
}

@Composable
internal fun SettingsScaffold(
    title: String,
    modifier: Modifier,
    pageInsets: WindowInsets,
    isScrolled: Boolean,
    onBack: (() -> Unit)? = null,
    content: @Composable (Modifier, PaddingValues) -> Unit,
) {
    val background = shellSurfaceTones().background
    val backdrop = rememberLayerBackdrop(backgroundColor = background)
    val scrollBehavior = MiuixScrollBehavior()
    val window = LocalWindowInfo.current.containerDpSize
    val expandable = window.width < 840.dp && (window.width < 600.dp || window.height >= window.width * 1.2f)
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = pageInsets,
        topBar = {
            GlassTopAppBar(
                title = title,
                backdrop = backdrop,
                scrollBehavior = scrollBehavior,
                isContentScrolled = isScrolled,
                expandable = expandable,
                progressiveBlur = true,
                contentModifier = Modifier.windowInsetsPadding(pageInsets.only(WindowInsetsSides.Top)),
                navigationIcon = {
                    if (LocalWorkspaceViewport.current.sidebarButton) {
                        Spacer(Modifier.size(GlassTopAppBarDefaults.ButtonSize))
                    }
                    if (onBack != null) {
                        val label = stringResource(R.string.settings_back)
                        GlassIconButton(
                            onClick = onBack,
                            style = glassStyle,
                            shadow = null,
                            modifier = Modifier.semantics { contentDescription = label },
                        ) {
                            ClientIcon(
                                ClientGlyph.BACK,
                                Modifier.size(24.dp),
                                MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                },
            )
        },
    ) { insets ->
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop), contentAlignment = Alignment.TopCenter) {
            content(
                Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(insets)
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                PaddingValues(
                    start = 12.dp,
                    end = 12.dp,
                    top = insets.calculateTopPadding() + 12.dp,
                    bottom = insets.calculateBottomPadding() + 12.dp,
                ),
            )
        }
    }
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        colors = GlassCardDefaults.colors(color = shellSurfaceTones().card),
        content = content,
    )
}
