package com.cy.codex.ui.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.cy.codex.ui.styles.LocalConversationLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun AgentConversations(
    state: ClientState,
    actions: ClientActions,
    onBack: () -> Unit,
) {
    val root = state.selectedThreadId ?: return
    val agents = remember(state.activeServerId, root, state.threads) { state.descendantsOf(root) }
    key(state.activeServerId, root) {
        Conversation(state, actions, onBack, agents = agents)
    }
}

internal class AgentTimelineState {
    val listState = LazyListState()
    var entries by mutableStateOf(emptyList<ConversationItem>())
        private set
    var olderCursor by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var refresh by mutableIntStateOf(0)

    suspend fun load(
        actions: ClientActions,
        agentId: String,
        cursor: String? = null,
    ) {
        if (loading) return
        loading = true
        try {
            val page = actions.readAgentHistory(agentId, cursor)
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
}

@Composable
internal fun AgentTimeline(
    agent: ThreadSummary,
    timeline: AgentTimelineState,
    connection: ConnectionStatus,
    actions: ClientActions,
    active: Boolean,
    padding: PaddingValues,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val connected = connection == ConnectionStatus.CONNECTED
    LaunchedEffect(agent.id, agent.status, lifecycle, connected, active, timeline.refresh) {
        if (active && connected) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                timeline.load(actions, agent.id)
                while (agent.status in listOf("active", "running", "inProgress") && timeline.error == null) {
                    delay(3_000)
                    timeline.load(actions, agent.id)
                }
            }
        }
    }
    val layout = LocalConversationLayout.current
    val entries = timeline.entries
    Box(Modifier.fillMaxSize().testTag("agent-timeline/${agent.id}")) {
        if (entries.isEmpty() && !timeline.loading && timeline.error == null && connected && timeline.olderCursor == null) {
            Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.agent_empty))
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                state = timeline.listState,
                reverseLayout = true,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(entries.asReversed(), key = { "${it.turnId}/${it.id}" }, contentType = { it.kind }) { item ->
                    Box(
                        Modifier
                            .widthIn(
                                max = layout.readingWidth,
                            ).fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .testTag("conversation-entry/${item.id}"),
                    ) {
                        ConversationEntry(item)
                    }
                }
                timeline.olderCursor?.let { cursor ->
                    item {
                        Button(
                            onClick = { scope.launch { timeline.load(actions, agent.id, cursor) } },
                            enabled =
                                connected && !timeline.loading,
                        ) {
                            Text(stringResource(R.string.conversation_older))
                        }
                    }
                }
            }
        }
    }
}
