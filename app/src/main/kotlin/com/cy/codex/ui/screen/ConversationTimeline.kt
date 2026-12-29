package com.cy.codex.ui.screen

import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ConversationItem
import com.cy.codex.ui.styles.LocalWorkspaceViewport
import kotlinx.coroutines.flow.takeWhile
import top.yukonga.miuix.kmp.basic.TextButton

private const val HISTORY_BUTTON_KEY = "older"
private val ConversationItem.timelineKey get() = "$turnId/$id"

@Stable
internal class TimelinePosition(
    val list: LazyListState = LazyListState(),
    following: Boolean = true,
) {
    var following by mutableStateOf(following)
        private set

    private var historyAnchor: Pair<Any, Int>? = null

    fun requestHistory(load: () -> Unit) {
        val first = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key != HISTORY_BUTTON_KEY }
        historyAnchor = first?.let { it.key to it.offset }
        following = false
        load()
    }

    suspend fun restoreHistory(
        entries: List<ConversationItem>,
        hasOlder: Boolean,
    ) {
        val (key, offset) = historyAnchor ?: return
        historyAnchor = null
        // At the very top LazyColumn tracks the load button, so anchor to the first message instead.
        if (list.firstVisibleItemIndex != 0) return
        val index = entries.indexOfFirst { it.timelineKey == key }
        if (index < 0) return
        val target = index + if (hasOlder) 1 else 0
        list.scrollToItem(target, -offset)
        // Preceding Markdown may finish measuring later. Stop anchoring on the next scroll.
        snapshotFlow {
            if (list.isScrollInProgress || following) {
                null
            } else {
                list.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.key == key }
                    ?.offset
            }
        }.takeWhile { it != null }.collect { current ->
            if (current != null && current != offset) list.scrollBy((current - offset).toFloat())
        }
    }

    suspend fun showChange(index: Int) {
        following = false
        list.scrollToItem(index)
    }

    suspend fun latest() {
        following = true
        val index = list.layoutInfo.totalItemsCount - 1
        if (index < 0) return
        list.scrollToItem(index)
        val last = list.layoutInfo.visibleItemsInfo.lastOrNull { it.index == index } ?: return
        val overflow = last.offset + last.size + list.layoutInfo.afterContentPadding - list.layoutInfo.viewportEndOffset
        if (overflow > 0) list.scrollToItem(index, overflow)
        following = !list.canScrollForward
    }

    suspend fun followUpdates() {
        var wasAtEnd = false
        snapshotFlow {
            val more = list.canScrollForward
            val atStart = !list.canScrollBackward && more
            val jump =
                atStart && list.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index != list.layoutInfo.totalItemsCount - 1
            Triple(list.isScrollInProgress, more, jump)
        }.collect { (scrolling, more, jump) ->
            if (list.layoutInfo.totalItemsCount == 0) return@collect
            if (scrolling || !more || (wasAtEnd && jump)) {
                following = !more
            } else if (following) {
                latest()
            }
            wasAtEnd = list.canScrollBackward && !list.canScrollForward
        }
    }

    companion object {
        val Saver =
            listSaver<TimelinePosition, Any>(
                save = { listOf(it.list.firstVisibleItemIndex, it.list.firstVisibleItemScrollOffset, it.following) },
                restore = { TimelinePosition(LazyListState(it[0] as Int, it[1] as Int), it[2] as Boolean) },
            )
    }
}

@Composable
internal fun ConversationTimeline(
    position: TimelinePosition,
    entries: List<ConversationItem>,
    padding: PaddingValues,
    hasOlder: Boolean,
    canLoad: Boolean,
    loadOlder: () -> Unit,
    streaming: Boolean,
    modifier: Modifier = Modifier,
    empty: @Composable () -> Unit,
) {
    val width = LocalWorkspaceViewport.current.readingWidth
    val list = position.list
    LaunchedEffect(position) { position.followUpdates() }
    LaunchedEffect(position, entries.firstOrNull()?.timelineKey, hasOlder) {
        position.restoreHistory(entries, hasOlder)
    }
    val fetch by rememberUpdatedState(if (hasOlder && canLoad) loadOlder else null)
    val history =
        remember(list) {
            object : NestedScrollConnection {
                private var requested = false

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (source == NestedScrollSource.UserInput && !requested && consumed.y + available.y > 0f &&
                        !list.canScrollBackward && fetch != null
                    ) {
                        requested = true
                        fetch?.let(position::requestHistory)
                    }
                    return Offset.Zero
                }

                override suspend fun onPostFling(
                    consumed: Velocity,
                    available: Velocity,
                ): Velocity {
                    requested = false
                    return Velocity.Zero
                }
            }
        }
    LazyColumn(
        state = list,
        modifier = modifier.fillMaxSize().nestedScroll(history),
        contentPadding = padding,
        verticalArrangement = if (entries.isEmpty()) Arrangement.Center else Arrangement.spacedBy(16.dp, Alignment.Bottom),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (hasOlder) {
            item(key = HISTORY_BUTTON_KEY) {
                TextButton(
                    text = stringResource(R.string.conversation_older),
                    onClick = { position.requestHistory(loadOlder) },
                    enabled = canLoad,
                )
            }
        }
        if (entries.isEmpty()) {
            item(key = "empty") { empty() }
        }
        items(entries, key = { it.timelineKey }, contentType = { it.kind }) { item ->
            Box(
                Modifier
                    .widthIn(max = width)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .testTag("conversation-entry/${item.id}"),
            ) {
                ConversationEntry(item, streaming = streaming && item === entries.lastOrNull())
            }
        }
    }
}
