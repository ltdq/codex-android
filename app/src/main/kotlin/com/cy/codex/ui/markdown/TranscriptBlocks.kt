package com.cy.codex.ui.markdown

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.hrm.codehigh.renderer.CodeColors
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.measure.LatexMeasurerState
import com.hrm.latex.renderer.measure.rememberLatexMeasurer
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.markdown.parser.ast.ContainerNode
import com.hrm.markdown.parser.ast.Document
import com.hrm.markdown.parser.ast.Emphasis
import com.hrm.markdown.parser.ast.FencedCodeBlock
import com.hrm.markdown.parser.ast.HardLineBreak
import com.hrm.markdown.parser.ast.Heading
import com.hrm.markdown.parser.ast.InlineCode
import com.hrm.markdown.parser.ast.InlineMath
import com.hrm.markdown.parser.ast.Link
import com.hrm.markdown.parser.ast.LinkReferenceDefinition
import com.hrm.markdown.parser.ast.ListBlock
import com.hrm.markdown.parser.ast.ListItem
import com.hrm.markdown.parser.ast.MathBlock
import com.hrm.markdown.parser.ast.Node
import com.hrm.markdown.parser.ast.Paragraph
import com.hrm.markdown.parser.ast.SoftLineBreak
import com.hrm.markdown.parser.ast.Strikethrough
import com.hrm.markdown.parser.ast.StrongEmphasis
import com.hrm.markdown.parser.ast.ThematicBreak
import com.hrm.markdown.renderer.MarkdownTypography
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.hrm.markdown.parser.ast.Text as MarkdownText

// Keep tables, footnotes, rich directives and nested lists in the full document renderer.
internal fun Document.supportsTranscriptBlocks(): Boolean =
    children.all { block ->
        when (block) {
            is Paragraph, is Heading -> {
                block.children.all { it.supportedInline() }
            }

            is ListBlock -> {
                block.children.all { item ->
                    item is ListItem && !item.taskListItem &&
                        (item.children.singleOrNull() as? Paragraph)?.children?.all { it.supportedInline() } == true
                }
            }

            is FencedCodeBlock -> {
                block.info.trim() == block.language && block.attributes.isEmpty
            }

            is MathBlock, is ThematicBreak, is LinkReferenceDefinition -> {
                true
            }

            else -> {
                false
            }
        }
    }

private fun Node.supportedInline(): Boolean =
    when (this) {
        is MarkdownText, is SoftLineBreak, is HardLineBreak, is InlineCode, is InlineMath -> true
        is StrongEmphasis, is Emphasis, is Strikethrough, is Link -> children.all { it.supportedInline() }
        else -> false
    }

@Composable
internal fun TranscriptBlocks(
    document: Document,
    modifier: Modifier,
    typography: MarkdownTypography,
    code: CodeColors,
    latex: LatexConfig,
    openLink: (String) -> Unit,
) {
    val measurer = rememberLatexMeasurer(latex)
    val accent = MiuixTheme.colorScheme.primary
    val inline = remember(code, accent, measurer, openLink) { InlineStyles(code.inlineBackground, accent, measurer, openLink) }
    SelectionContainer(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (block in document.children) {
                // The parser appends to an open code fence in place, so pass its current text as a value.
                if (block is FencedCodeBlock) {
                    TranscriptCodeBlock(block.literal, block.language, code)
                } else {
                    TranscriptBlock(block, typography, latex, inline)
                }
            }
        }
    }
}

// Incremental parsing reuses unchanged nodes. Compose can skip those blocks during token updates.
@Composable
private fun TranscriptBlock(
    block: Node,
    type: MarkdownTypography,
    latex: LatexConfig,
    inline: InlineStyles,
) {
    when (block) {
        is Paragraph -> {
            InlineText(block, type.text, inline)
        }

        is Heading -> {
            InlineText(
                block,
                when (block.level) {
                    1 -> type.h1
                    2 -> type.h2
                    3 -> type.h3
                    4 -> type.h4
                    5 -> type.h5
                    else -> type.h6
                },
                inline,
            )
        }

        is MathBlock -> {
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                Latex(block.literal, config = latex)
            }
        }

        is ThematicBreak -> {
            HorizontalDivider()
        }

        is ListBlock -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.children.forEachIndexed { index, item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (block.ordered) "${block.startNumber + index}${block.delimiter}" else "•",
                            style = type.text,
                            color = inline.accent,
                        )
                        InlineText((item as ListItem).children.first() as Paragraph, type.text, inline)
                    }
                }
            }
        }

        else -> {}
    }
}

@Composable
private fun InlineText(
    node: ContainerNode,
    style: TextStyle,
    inline: InlineStyles,
) {
    val (text, content) =
        remember(node, inline) {
            val formulas = mutableMapOf<String, InlineTextContent>()
            val text = buildAnnotatedString { with(inline) { appendChildren(node, formulas) } }
            text to formulas
        }
    Text(text, style = style, inlineContent = content)
}

private class InlineStyles(
    val panel: Color,
    val accent: Color,
    val math: LatexMeasurerState,
    val openLink: (String) -> Unit,
) {
    fun AnnotatedString.Builder.appendChildren(
        parent: ContainerNode,
        formulas: MutableMap<String, InlineTextContent>,
    ) {
        parent.children.forEach { node ->
            when (node) {
                is MarkdownText -> {
                    append(node.literal)
                }

                is SoftLineBreak, is HardLineBreak -> {
                    append('\n')
                }

                is StrongEmphasis -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { appendChildren(node, formulas) }
                }

                is Emphasis -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendChildren(node, formulas) }
                }

                is Strikethrough -> {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendChildren(node, formulas) }
                }

                is InlineCode -> {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = panel)) { append(node.literal) }
                }

                is InlineMath -> {
                    val content = math.inlineContent(node.literal)
                    if (content == null) {
                        append(node.literal)
                    } else {
                        formulas[node.literal] = content
                        appendInlineContent(node.literal, node.literal)
                    }
                }

                is Link -> {
                    withLink(LinkAnnotation.Clickable(node.destination) { openLink(node.destination) }) {
                        withStyle(SpanStyle(color = accent)) { appendChildren(node, formulas) }
                    }
                }

                else -> {}
            }
        }
    }
}
