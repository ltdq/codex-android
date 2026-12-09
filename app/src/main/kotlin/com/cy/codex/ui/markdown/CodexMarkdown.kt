package com.cy.codex.ui.markdown

import android.content.ActivityNotFoundException
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlin.time.Duration.Companion.milliseconds

internal enum class TranscriptFormat { Markdown, PlainText, Diff }

@Composable
internal fun CodexMarkdown(
    text: String,
    modifier: Modifier = Modifier,
    format: TranscriptFormat = TranscriptFormat.Markdown,
    onOpenLink: ((String) -> Unit)? = null,
) {
    val latestText = rememberUpdatedState(text)
    val document by produceState(MarkdownDocument(emptyList()), format) {
        var parsed: String? = null
        snapshotFlow { latestText.value }.conflate().collect {
            if (value.blocks.isNotEmpty()) {
                delay((40 + latestText.value.length / 1000).coerceAtMost(600).milliseconds)
            }
            val source = latestText.value
            if (parsed === source) return@collect
            parsed = source
            value =
                withContext(Dispatchers.Default) {
                    if (format == TranscriptFormat.Markdown) MarkdownParser.parse(source) else plainTextDocument(source)
                }
        }
    }
    val uriHandler = LocalUriHandler.current
    var linkTarget by remember { mutableStateOf<String?>(null) }
    val openLink: (String) -> Unit =
        remember(uriHandler, onOpenLink) {
            { destination ->
                if (onOpenLink != null) {
                    onOpenLink(destination)
                } else if (isExternalMarkdownLink(destination)) {
                    try {
                        uriHandler.openUri(destination)
                    } catch (_: ActivityNotFoundException) {
                        linkTarget = destination
                    } catch (_: IllegalArgumentException) {
                        linkTarget = destination
                    }
                } else {
                    linkTarget = destination
                }
            }
        }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (document.literalFallback) {
            Text(
                stringResource(R.string.markdown_literal_fallback),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        SelectionContainer {
            if (format == TranscriptFormat.Markdown) {
                MarkdownBlocks(document.blocks, openLink)
            } else {
                document.blocks.filterIsInstance<MarkdownBlock.Paragraph>().forEach {
                    CodeText(text = it.runs.joinToString("") { run -> run.text }, diff = format == TranscriptFormat.Diff)
                }
            }
        }
    }
    linkTarget?.let { target ->
        LinkDialog(target) { linkTarget = null }
    }
}

@Composable
private fun MarkdownBlocks(
    blocks: List<MarkdownBlock>,
    onLink: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        blocks.forEachIndexed { index, block ->
            key(index, block::class) {
                when (block) {
                    is MarkdownBlock.Paragraph -> {
                        InlineText(block.runs, onLink)
                    }

                    is MarkdownBlock.Heading -> {
                        InlineText(
                            runs = block.runs,
                            onLink = onLink,
                            modifier = Modifier.semantics { heading() },
                            style =
                                when (block.level) {
                                    1 -> MiuixTheme.textStyles.title2
                                    2 -> MiuixTheme.textStyles.title3
                                    3 -> MiuixTheme.textStyles.title4
                                    else -> MiuixTheme.textStyles.headline1
                                },
                        )
                    }

                    is MarkdownBlock.Code -> {
                        CodeBlock(block)
                    }

                    is MarkdownBlock.Quote -> {
                        val quoteColor = MiuixTheme.colorScheme.dividerLine
                        Box(
                            Modifier
                                .drawBehind {
                                    drawLine(quoteColor, Offset.Zero, Offset(0f, size.height), 3.dp.toPx())
                                }.padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
                        ) {
                            MarkdownBlocks(block.blocks, onLink)
                        }
                    }

                    is MarkdownBlock.ListBlock -> {
                        MarkdownList(block, onLink)
                    }

                    is MarkdownBlock.Table -> {
                        MarkdownTable(block, onLink)
                    }

                    MarkdownBlock.Divider -> {
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownList(
    block: MarkdownBlock.ListBlock,
    onLink: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        block.items.forEachIndexed { index, item ->
            key(index) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text =
                            when (item.checked) {
                                true -> "☑"
                                false -> "☐"
                                null -> item.marker
                            },
                        modifier = Modifier.width(28.dp),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        style = MiuixTheme.textStyles.paragraph,
                        textAlign = TextAlign.End,
                    )
                    Box(Modifier.weight(1f)) { MarkdownBlocks(item.blocks, onLink) }
                }
            }
        }
    }
}

@Composable
private fun InlineText(
    runs: List<MarkdownRun>,
    onLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MiuixTheme.textStyles.paragraph,
    align: TextAlign = TextAlign.Start,
) {
    val linkColor = MiuixTheme.colorScheme.primary
    val codeBackground = MiuixTheme.colorScheme.surfaceContainerHighest
    val annotated =
        remember(runs, linkColor, codeBackground, onLink) {
            buildAnnotatedString {
                runs.forEach { run ->
                    val span =
                        SpanStyle(
                            fontWeight = if (run.bold) FontWeight.Bold else null,
                            fontStyle = if (run.italic) FontStyle.Italic else null,
                            fontFamily = if (run.code) FontFamily.Monospace else null,
                            background = if (run.code) codeBackground else Color.Unspecified,
                            textDecoration = if (run.strike) TextDecoration.LineThrough else null,
                        )
                    if (run.link != null) {
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = run.link,
                                styles =
                                    TextLinkStyles(
                                        style =
                                            SpanStyle(
                                                color = linkColor,
                                                textDecoration = TextDecoration.Underline,
                                            ),
                                    ),
                                linkInteractionListener = { onLink(run.link) },
                            ),
                        ) { withStyle(span) { append(run.text) } }
                    } else {
                        withStyle(span) { append(run.text) }
                    }
                }
            }
        }
    Text(annotated, modifier, style = style, textAlign = align)
}

@Suppress("DEPRECATION")
@Composable
private fun CodeBlock(block: MarkdownBlock.Code) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(block.text) { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors =
            CardDefaults.defaultColors(
                color = MiuixTheme.colorScheme.surfaceContainerHighest,
                contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                block.language.ifBlank { stringResource(R.string.markdown_code) },
                Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (shouldExportText(block.text)) {
                ExportTextButton(block.text, "code.txt")
            } else {
                TextButton(
                    text =
                        stringResource(
                            if (copied) R.string.markdown_copied else R.string.markdown_copy,
                        ),
                    onClick = {
                        clipboard.setText(AnnotatedString(block.text))
                        copied = true
                    },
                    colors =
                        ButtonDefaults.textButtonColors(
                            color = Color.Transparent,
                            textColor = MiuixTheme.colorScheme.primary,
                        ),
                    textStyle = MiuixTheme.textStyles.footnote1,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        HorizontalDivider(color = MiuixTheme.colorScheme.dividerLine)
        CodeText(
            text = block.text.removeSuffix("\n"),
            diff = block.language.equals("diff", true) || block.language.equals("patch", true),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .widthIn(max = 1600.dp)
                    .padding(12.dp),
        )
    }
}

@Composable
private fun CodeText(
    text: String,
    diff: Boolean,
    modifier: Modifier = Modifier,
) {
    val style = MiuixTheme.textStyles.body2.copy(fontFamily = FontFamily.Monospace)
    if (!diff) {
        Text(text, modifier, style = style)
        return
    }
    val added = MiuixTheme.colorScheme.primary
    val removed = MiuixTheme.colorScheme.error
    val metadata = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val annotated =
        remember(text, added, removed, metadata) {
            buildAnnotatedString {
                text.lineSequence().forEachIndexed { index, line ->
                    if (index > 0) append('\n')
                    val color =
                        when {
                            line.startsWith("+++ ") || line.startsWith("--- ") || line.startsWith("@@") -> metadata
                            line.startsWith("+") -> added
                            line.startsWith("-") -> removed
                            else -> Color.Unspecified
                        }
                    withStyle(SpanStyle(color = color)) { append(line) }
                }
            }
        }
    Text(annotated, modifier, style = style)
}

@Composable
private fun MarkdownTable(
    block: MarkdownBlock.Table,
    onLink: (String) -> Unit,
) {
    val widths =
        remember(block) {
            val columns = block.rows.maxOfOrNull { it.size } ?: 0
            List(columns) { column ->
                val longest =
                    block.rows.maxOf { row ->
                        row.getOrNull(column)?.textLength ?: 0
                    }
                (longest * 7 + 24).coerceIn(120, 280).dp
            }
        }
    Card(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        colors =
            CardDefaults.defaultColors(
                color = MiuixTheme.colorScheme.surfaceContainerHighest,
                contentColor = MiuixTheme.colorScheme.onSurfaceContainerHighest,
            ),
    ) {
        val divider = MiuixTheme.colorScheme.dividerLine
        block.rows.forEachIndexed { index, cells ->
            Row(
                Modifier.drawBehind {
                    if (index < block.rows.lastIndex) drawLine(divider, Offset(0f, size.height - .5f), Offset(size.width, size.height - .5f))
                },
            ) {
                cells.forEachIndexed { column, cell ->
                    Box(
                        Modifier
                            .width(widths[column])
                            .background(
                                if (cell.header) {
                                    MiuixTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    Color.Transparent
                                },
                            ).padding(10.dp),
                    ) {
                        InlineText(
                            runs = cell.runs,
                            onLink = onLink,
                            modifier = Modifier.fillMaxWidth(),
                            style =
                                if (cell.header) {
                                    MiuixTheme.textStyles.subtitle
                                } else {
                                    MiuixTheme.textStyles.body2
                                },
                            align =
                                when (cell.alignment) {
                                    CellAlignment.START -> TextAlign.Start
                                    CellAlignment.CENTER -> TextAlign.Center
                                    CellAlignment.END -> TextAlign.End
                                },
                        )
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun LinkDialog(
    target: String,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    WindowDialog(
        show = true,
        onDismissRequest = onDismiss,
        title = stringResource(R.string.markdown_link),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SelectionContainer {
                Text(target, style = MiuixTheme.textStyles.body2)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(
                    text = stringResource(R.string.markdown_close),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.markdown_copy_link),
                    onClick = {
                        clipboard.setText(AnnotatedString(target))
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
