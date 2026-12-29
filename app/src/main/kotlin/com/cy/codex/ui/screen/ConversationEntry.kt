package com.cy.codex.ui.screen

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.state.ConversationItem
import com.cy.codex.ui.component.ClientGlyph
import com.cy.codex.ui.component.ClientIcon
import com.cy.codex.ui.markdown.CodexMarkdown
import com.cy.codex.ui.markdown.ExportTextButton
import com.cy.codex.ui.markdown.TranscriptFormat
import com.cy.codex.ui.markdown.shouldExportText
import com.cy.codex.ui.styles.shellSurfaceTones
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConversationEntry(
    item: ConversationItem,
    streaming: Boolean = false,
) {
    when (item.kind) {
        "agentMessage" -> {
            if (item.text.isBlank()) return
            Column(Modifier.fillMaxWidth()) {
                CodexMarkdown(item.text, modifier = Modifier.fillMaxWidth(), streaming = streaming)
                if (!streaming) CopyMessage(item.text, stringResource(R.string.conversation_agent))
            }
        }

        "userMessage" -> {
            if (item.text.isBlank()) return
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                GlassCard(
                    modifier = Modifier.widthIn(max = 620.dp),
                    colors = GlassCardDefaults.colors(color = shellSurfaceTones().card),
                ) {
                    Row(
                        Modifier.heightIn(min = 48.dp).padding(start = 16.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CodexMarkdown(item.text, modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp))
                        CopyMessage(item.text, stringResource(R.string.conversation_user))
                    }
                }
            }
        }

        else -> {
            ActivityEntry(item)
        }
    }
}

@Composable
private fun ActivityEntry(item: ConversationItem) {
    var details by rememberSaveable(item.id, item.turnId) { mutableStateOf(false) }
    val label =
        when (item.kind) {
            "reasoning" -> stringResource(R.string.conversation_reasoning)
            "commandExecution" -> stringResource(R.string.conversation_command)
            "fileChange" -> stringResource(R.string.conversation_file_change)
            "plan" -> stringResource(R.string.conversation_plan)
            "error" -> stringResource(R.string.conversation_error)
            "functionCallOutput", "mcpToolCall", "dynamicToolCall" -> stringResource(R.string.conversation_tool_call)
            "subAgentActivity", "collabAgentToolCall" -> stringResource(R.string.conversation_subagent)
            "webSearch" -> stringResource(R.string.conversation_search)
            "imageView" -> stringResource(R.string.conversation_image_view)
            "imageGeneration" -> stringResource(R.string.conversation_image_generation)
            else -> stringResource(R.string.conversation_activity)
        }
    val expandLabel = stringResource(if (details) R.string.conversation_hide_details else R.string.conversation_details)
    val expansion = stringResource(if (details) R.string.progress_expanded else R.string.progress_collapsed)
    val expandable = item.text.isNotBlank() || item.details.isNotBlank()
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val failed = item.kind == "error" || item.status == "failed" || item.status == "systemError"
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        colors = GlassCardDefaults.colors(color = shellSurfaceTones().card),
    ) {
        BasicComponent(
            modifier = if (expandable) Modifier.semantics { stateDescription = expansion } else Modifier,
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            onClick =
                if (expandable) {
                    { details = !details }
                } else {
                    null
                },
            onClickLabel = expandLabel.takeIf { expandable },
            role = if (expandable) Role.Button else null,
            endActions = {
                if (item.status.isNotBlank()) {
                    Text(
                        statusLabel(item.status),
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (failed) MiuixTheme.colorScheme.error else muted,
                    )
                }
                if (expandable) {
                    ClientIcon(
                        ClientGlyph.EXPAND,
                        Modifier.padding(start = 8.dp).size(16.dp).rotate(if (details) 180f else 0f),
                        color = muted,
                    )
                }
            },
        ) {
            Text(label, style = MiuixTheme.textStyles.headline2)
            if (!details && item.text.isNotBlank() && !item.text.startsWith("{")) {
                Text(
                    item.text
                        .take(500)
                        .lineSequence()
                        .firstOrNull { it.isNotBlank() }
                        .orEmpty(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (details) {
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (item.text.isNotEmpty()) {
                    CodexMarkdown(
                        item.text,
                        format =
                            when (item.kind) {
                                "plan", "reasoning" -> TranscriptFormat.Markdown
                                "fileChange" -> TranscriptFormat.Diff
                                else -> TranscriptFormat.PlainText
                            },
                    )
                }
                if (item.details.isNotBlank() && item.details != item.text) {
                    CodexMarkdown(item.details, format = TranscriptFormat.PlainText)
                }
            }
        }
    }
}

@Composable
private fun CopyMessage(
    text: String,
    author: String,
) {
    if (shouldExportText(text)) {
        ExportTextButton(text, "message.md")
        return
    }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.conversation_copy, author)
    IconButton(
        onClick = {
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, text))) }
        },
        modifier = Modifier.size(48.dp).semantics { contentDescription = label },
    ) {
        ClientIcon(
            ClientGlyph.COPY,
            Modifier.size(18.dp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
