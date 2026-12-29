package com.cy.codex.ui.markdown

import android.content.ActivityNotFoundException
import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.cy.codex.R
import com.cy.codex.ui.component.ShellDialog
import com.cy.codex.ui.styles.LocalNavigationScene
import com.hrm.codehigh.renderer.CodeDefaults
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme
import com.hrm.markdown.parser.ast.Document
import com.hrm.markdown.parser.ast.Paragraph
import com.hrm.markdown.renderer.Markdown
import com.hrm.markdown.renderer.MarkdownAdmonitionColors
import com.hrm.markdown.renderer.MarkdownColors
import com.hrm.markdown.renderer.MarkdownInteractions
import com.hrm.markdown.renderer.MarkdownLayout
import com.hrm.markdown.renderer.MarkdownSoftBreakPolicy
import com.hrm.markdown.renderer.MarkdownTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.hrm.markdown.parser.ast.Text as MarkdownText

private fun String.isPlainParagraph(): Boolean =
    length in 1..1024 && first() != ' ' && last() != ' ' &&
        all {
            it.isLetterOrDigit() || it in " ，。！？；：、（）「」“”‘’…—,!"
        }

internal enum class TranscriptFormat { Markdown, PlainText, Diff }

@Composable
internal fun CodexMarkdown(
    text: String,
    modifier: Modifier = Modifier,
    format: TranscriptFormat = TranscriptFormat.Markdown,
    onOpenLink: ((String) -> Unit)? = null,
    streaming: Boolean = false,
) {
    if (format != TranscriptFormat.Markdown) {
        SelectionContainer(modifier) { CodeText(text, diff = format == TranscriptFormat.Diff) }
        return
    }
    val body = MiuixTheme.textStyles.paragraph
    if (!streaming && remember(text) { text.isPlainParagraph() }) {
        SelectionContainer(modifier) { Text(text, style = body) }
        return
    }
    val latestText = rememberUpdatedState(text)
    val latestStreaming = rememberUpdatedState(streaming)
    val parsed by produceState<Result<Document>?>(null) {
        var stream: TranscriptStream? = null
        snapshotFlow { latestText.value to latestStreaming.value }.conflate().collect { (source, active) ->
            value =
                try {
                    val current = stream
                    val document =
                        when {
                            // Append invalidates the displayed publication. Commit it and publish its replacement on the same frame.
                            current != null -> {
                                current.update(source, finished = !active)
                            }

                            active -> {
                                val session = TranscriptStream()
                                stream = session
                                withContext(Dispatchers.Default) { session.update(source) }
                            }

                            else -> {
                                withContext(Dispatchers.Default) { TranscriptMarkdown.parse(source) }
                            }
                        }
                    if (!active) stream = null
                    Result.success(document)
                } catch (failure: IllegalArgumentException) {
                    stream = null
                    Result.failure(failure)
                }
        }
    }
    val result = parsed ?: return
    val document = result.getOrNull()
    if (document == null) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.markdown_literal_fallback),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            SelectionContainer { Text(text, style = MiuixTheme.textStyles.paragraph) }
        }
        return
    }

    val paragraph = document.children.singleOrNull() as? Paragraph
    val plain = paragraph?.children?.singleOrNull() as? MarkdownText
    if (plain != null) {
        SelectionContainer(modifier) { Text(plain.literal, style = body) }
        return
    }
    val uriHandler = LocalUriHandler.current
    var linkTarget by remember { mutableStateOf("") }
    var showTarget by remember { mutableStateOf(false) }
    val openLink: (String) -> Unit =
        remember(uriHandler, onOpenLink) {
            { destination ->
                if (onOpenLink != null) {
                    onOpenLink(destination)
                } else {
                    val opened =
                        isExternalMarkdownLink(destination) &&
                            try {
                                uriHandler.openUri(destination)
                                true
                            } catch (_: ActivityNotFoundException) {
                                false
                            } catch (_: IllegalArgumentException) {
                                false
                            }
                    if (!opened) {
                        linkTarget = destination
                        showTarget = true
                    }
                }
            }
        }
    RichMessage(document, modifier, body, openLink)
    LinkDialog(showTarget, linkTarget) { showTarget = false }
}

@Composable
private fun RichMessage(
    document: Document,
    modifier: Modifier,
    body: TextStyle,
    openLink: (String) -> Unit,
) {
    val palette = MiuixTheme.colorScheme
    val text = palette.onSurface
    val accent = palette.primary
    val muted = palette.onSurfaceVariantSummary
    val error = palette.error
    val divider = palette.dividerLine
    val panel = palette.surfaceContainerHighest
    val dark = palette.background.luminance() < 0.5f
    val colors =
        remember(text, accent, muted, error, divider, panel) {
            MarkdownColors(
                text = text,
                link = accent,
                blockQuoteBorder = accent,
                blockQuoteText = muted,
                divider = divider,
                listBullet = accent,
                tableBorder = divider,
                tableHeaderBackground = panel,
                highlight = accent.copy(alpha = .18f),
                taskChecked = accent,
                taskUnchecked = muted,
                kbdBackground = panel,
                spoiler = muted,
                containerBackground = panel,
                containerHeaderBackground = panel,
                admonitions =
                    listOf("NOTE", "TIP", "IMPORTANT", "WARNING", "CAUTION").associateWith {
                        val tint = if (it == "WARNING" || it == "CAUTION") error else accent
                        MarkdownAdmonitionColors(tint, tint.copy(alpha = .08f), tint)
                    },
            )
        }
    val styles = MiuixTheme.textStyles
    val typography =
        remember(styles, body) {
            MarkdownTypography(
                text = body,
                h1 = styles.title2,
                h2 = styles.title3,
                h3 = styles.title4,
                h4 = body.copy(fontWeight = FontWeight.SemiBold),
                h5 = body.copy(fontWeight = FontWeight.Medium),
                h6 = body.copy(fontWeight = FontWeight.Medium),
            )
        }
    val code =
        remember(dark, panel, divider, muted, text) {
            val defaults = if (dark) CodeDefaults.darkColors() else CodeDefaults.lightColors()
            defaults.copy(
                background = panel,
                inlineBackground = panel,
                inlineBorder = Color.Transparent,
                inlineText = text,
                language = muted,
                lineNumber = muted,
                lineNumberDivider = divider,
            )
        }
    val latex =
        remember(body, dark, text) {
            LatexConfig(
                fontSize = body.fontSize,
                theme = if (dark) LatexTheme.dark(text) else LatexTheme.light(text),
                accessibilityEnabled = true,
            )
        }
    if (remember(document) { document.supportsTranscriptBlocks() }) {
        TranscriptBlocks(document, modifier, typography, code, latex, openLink)
        return
    }
    val measurer = rememberTextMeasurer()
    val label = stringResource(R.string.markdown_code)
    val plugins = remember(code, measurer, label) { listOf(TranscriptCode(code, measurer, label)) }
    // Inline formulas cache their paint with layout. Recreate it when the theme changes.
    key(text, dark) {
        Markdown(
            document = document,
            modifier = modifier,
            typography = typography,
            colors = colors,
            layout =
                MarkdownLayout(
                    blockSpacing = 12.dp,
                    blockCornerRadius = 16.dp,
                    blockQuoteBorderWidth = 3.dp,
                    blockQuotePadding = 10.dp,
                    blockPadding = 4.dp,
                ),
            codeColors = code,
            codeLayout = codeLayout,
            directivePlugins = plugins,
            latexConfig = latex,
            softBreakPolicy = MarkdownSoftBreakPolicy.LineBreak,
            enableScroll = false,
            enableSelection = true,
            interactions = MarkdownInteractions(onLinkClick = openLink, onImageClick = { openLink(it.image.url) }),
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
private fun LinkDialog(
    show: Boolean,
    target: String,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.markdown_link)
    ShellDialog(
        show = show,
        backdrop = LocalNavigationScene.current,
        onDismissRequest = onDismiss,
        title = label,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                SelectionContainer { Text(target, style = MiuixTheme.textStyles.body2) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.markdown_close), style = MiuixTheme.textStyles.button)
                }
                GlassDialogButton(
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, target)))
                            onDismiss()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                ) {
                    Text(stringResource(R.string.markdown_copy_link), style = MiuixTheme.textStyles.button)
                }
            }
        }
    }
}
