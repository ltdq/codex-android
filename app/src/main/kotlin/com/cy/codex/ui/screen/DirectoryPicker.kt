package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.RemoteDirectory
import com.cy.codex.state.RemoteServer
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.component.DialogAction
import com.cy.codex.ui.styles.CardCornerRadius
import kotlinx.coroutines.CancellationException
import top.yukonga.miuix.kmp.basic.BreadcrumbBar
import top.yukonga.miuix.kmp.basic.BreadcrumbItem
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal fun directoryTrail(path: String): List<BreadcrumbItem> =
    buildList {
        add(BreadcrumbItem("/"))
        for (name in path.split('/').filter(String::isNotEmpty)) {
            add(BreadcrumbItem(last().path.trimEnd('/') + "/" + name, name))
        }
    }

@Composable
internal fun DirectoryPicker(
    server: RemoteServer,
    status: ConnectionStatus,
    actions: ClientActions,
    initialPath: String?,
    onChoose: (String) -> Unit,
    onBack: () -> Unit,
) {
    var request by rememberSaveable(server.id) { mutableStateOf(initialPath) }
    var current by remember(server.id) { mutableStateOf<RemoteDirectory?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val notify = rememberErrorToast()
    val failure = stringResource(R.string.workspace_directory_error)
    val connected = status == ConnectionStatus.CONNECTED
    LaunchedEffect(server.id, status, request, refresh) {
        if (!connected) return@LaunchedEffect
        loading = true
        try {
            current = actions.readDirectory(server.id, request)
            list.scrollToItem(0)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            notify(failure)
        } finally {
            loading = false
        }
    }
    val folder = current
    val path = folder?.path ?: request

    fun open(target: String) {
        if (target == request) refresh++ else request = target
    }
    Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).testTag("directory-picker"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconAction(ClientGlyph.BACK, stringResource(R.string.settings_back), onClick = onBack)
            Text(
                server.name,
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.headline2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (connected && folder != null) {
                IconAction(ClientGlyph.REFRESH, stringResource(R.string.workspace_directory_retry), !loading) { open(folder.path) }
            }
        }
        if (path != null) {
            val trail = remember(path) { directoryTrail(path) }
            BreadcrumbBar(
                items = trail,
                onItemClick = { open(trail[it].path) },
                enabled = connected,
                modifier = Modifier.fillMaxWidth().testTag("directory-trail"),
                insideMargin = PaddingValues(0.dp),
                indication = null,
            )
        }
        if (loading || status == ConnectionStatus.CONNECTING) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (folder != null && connected) {
            val folders =
                remember(folder, showHidden) {
                    if (showHidden) folder.folders else folder.folders.filterNot { it.startsWith('.') }
                }
            GlassCard(Modifier.fillMaxWidth().weight(1f, fill = false), cornerRadius = CardCornerRadius) {
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxWidth().testTag("directory-entries"),
                    overscrollEffect = null,
                ) {
                    if (folders.isEmpty()) {
                        item {
                            val label =
                                if (folder.folders.isEmpty()) {
                                    R.string.workspace_no_folders
                                } else {
                                    R.string.workspace_no_visible_folders
                                }
                            Text(
                                stringResource(label),
                                modifier = Modifier.padding(16.dp),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    items(folders, key = { it }) { name ->
                        ArrowPreference(
                            title = name,
                            modifier = Modifier.testTag("folder/$name"),
                            startAction = { ClientIcon(ClientGlyph.FILE, Modifier.padding(end = 12.dp).size(22.dp)) },
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            onClick = { open(folder.path.trimEnd('/') + "/" + name) },
                        )
                    }
                }
            }
            if (showHidden || folders.size != folder.folders.size) {
                TextButton(
                    text = stringResource(if (showHidden) R.string.workspace_hide_hidden else R.string.workspace_show_hidden),
                    onClick = { showHidden = !showHidden },
                )
            }
        } else if (status == ConnectionStatus.DISCONNECTED) {
            DialogAction(stringResource(R.string.connection_connect), { actions.connectServer(server.id) })
        } else if (connected && !loading) {
            DialogAction(stringResource(R.string.workspace_directory_retry), { refresh++ })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) {
                DialogAction(stringResource(R.string.workspace_manual_path), onBack)
            }
            Box(Modifier.weight(1f)) {
                DialogAction(
                    stringResource(R.string.workspace_choose_folder),
                    { if (folder != null) onChoose(folder.path) },
                    enabled = connected && folder != null && !loading,
                    role = GlassDialogButtonRole.Primary,
                )
            }
        }
    }
}
