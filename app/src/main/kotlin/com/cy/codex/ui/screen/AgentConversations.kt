package com.cy.codex.ui.screen

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.cy.codex.R
import com.cy.codex.state.ClientActions
import com.cy.codex.state.ClientState
import com.cy.codex.state.ConnectionStatus
import com.cy.codex.state.ConversationItem
import com.cy.codex.state.ThreadSummary
import com.cy.codex.state.descendantsOf
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.styles.NavigationPager
import com.cy.codex.ui.styles.shellSurfaceTones
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AgentConversations(
    state: ClientState,
    actions: ClientActions,
    onBack: () -> Unit,
) {
    val root = state.selectedThreadId ?: return
    val agents = remember(state.activeServerId, root, state.threads) { state.descendantsOf(root) }
    val pages = remember(root, agents) { listOf(root) + agents.map { it.id } }
    key(state.activeServerId, root) {
        NavigationPager(pages) { page, active, navigate ->
            val pageBackdrop = rememberLayerBackdrop(backgroundColor = shellSurfaceTones().background)
            var choosing by rememberSaveable { mutableStateOf(false) }
            if (page == root) {
                Conversation(
                    state,
                    actions,
                    onBack,
                    pageBackdrop = pageBackdrop,
                    onChooseAgent =
                        if (agents.isEmpty()) {
                            null
                        } else {
                            (
                                {
                                    choosing =
                                        true
                                }
                            )
                        },
                )
            } else {
                val agent = agents.first { it.id == page }
                AgentTimeline(agent, state.connection, actions, active, modifier = Modifier.layerBackdrop(pageBackdrop), onBack = {
                    navigate(root)
                }, onChoose = {
                    choosing =
                        true
                })
                BackHandler(active && !choosing) { navigate(root) }
            }
            if (choosing) {
                ShellDialog(
                    show = true,
                    onDismissRequest = { choosing = false },
                    title = stringResource(R.string.agent_conversations),
                    backdrop = pageBackdrop,
                ) {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(pages, key = { it }) { id ->
                            val agent = agents.firstOrNull { it.id == id }
                            RadioButtonPreference(
                                title = agent?.displayName() ?: stringResource(R.string.agent_main),
                                summary = agent?.status?.takeIf { it.isNotBlank() }?.let { statusLabel(it) },
                                selected = page == id,
                                onClick = {
                                    choosing = false
                                    navigate(id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun ThreadSummary.displayName() = agentName ?: title.ifBlank { id }

@Composable
private fun AgentTimeline(
    agent: ThreadSummary,
    connection: ConnectionStatus,
    actions: ClientActions,
    active: Boolean,
    modifier: Modifier,
    onBack: () -> Unit,
    onChoose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var entries by remember { mutableStateOf(emptyList<ConversationItem>()) }
    var olderCursor by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun load(cursor: String? = null) {
        if (loading) return
        loading = true
        try {
            val page = actions.readAgentHistory(agent.id, cursor)
            if (cursor != null) {
                entries = (page.items + entries).distinctBy { it.turnId to it.id }
                olderCursor = page.olderCursor
            } else {
                val first = page.items.firstOrNull()
                val overlap = entries.indexOfFirst { it.id == first?.id && it.turnId == first.turnId }
                entries = entries.take(overlap.coerceAtLeast(0)) + page.items
                if (overlap <= 0) olderCursor = page.olderCursor
            }
            error = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.localizedMessage ?: failure.javaClass.simpleName
        } finally {
            loading = false
        }
    }
    val connected = connection == ConnectionStatus.CONNECTED
    LaunchedEffect(agent.id, agent.status, lifecycle, connected, active, refresh) {
        if (active && connected) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                load()
                while (agent.status in listOf("active", "running", "inProgress") && error == null) {
                    delay(3_000)
                    load()
                }
            }
        }
    }
    ConversationFrame(
        modifier = modifier.testTag("agent-timeline/${agent.id}"),
        header = { backdrop ->
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                HeaderButton(ClientGlyph.BACK, stringResource(R.string.agent_return_main), backdrop, onClick = onBack)
                ConversationTitle(agent.displayName(), statusLabel(agent.status), backdrop, Modifier.weight(1f))
                if (connected) HeaderButton(ClientGlyph.REFRESH, stringResource(R.string.thread_refresh), backdrop) { refresh++ }
                HeaderButton(ClientGlyph.AGENTS, stringResource(R.string.agent_conversations), backdrop, onClick = onChoose)
            }
        },
        notices = {
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!connected || error != null) {
                Text(error ?: stringResource(R.string.client_disconnected), modifier = Modifier.padding(12.dp))
            }
        },
    ) { padding ->
        if (entries.isEmpty() && !loading && error == null && connected && olderCursor == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text(stringResource(R.string.agent_empty)) }
        } else {
            LazyColumn(
                Modifier.widthIn(max = 800.dp).fillMaxSize(),
                reverseLayout = true,
                contentPadding =
                    PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = padding.calculateTopPadding(),
                        bottom = padding.calculateBottomPadding(),
                    ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(entries.asReversed(), key = { "${it.turnId}/${it.id}" }, contentType = { it.kind }) { item ->
                    ConversationEntry(item, followTail = false, onBrowsePage = {})
                }
                olderCursor?.let { cursor ->
                    item {
                        Button(onClick = { scope.launch { load(cursor) } }, enabled = connected && !loading) {
                            Text(stringResource(R.string.conversation_older))
                        }
                    }
                }
            }
        }
    }
}
