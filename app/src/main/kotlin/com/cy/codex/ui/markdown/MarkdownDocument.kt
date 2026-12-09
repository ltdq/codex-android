package com.cy.codex.ui.markdown

import androidx.compose.runtime.Immutable

@Immutable
internal data class MarkdownDocument(
    val blocks: List<MarkdownBlock>,
    val literalFallback: Boolean = false,
)

internal fun plainTextDocument(source: String): MarkdownDocument = MarkdownDocument(listOf(MarkdownBlock.Paragraph(listOf(MarkdownRun(source)))))

@Immutable
internal sealed interface MarkdownBlock {
    data class Paragraph(
        val runs: List<MarkdownRun>,
    ) : MarkdownBlock

    data class Heading(
        val level: Int,
        val runs: List<MarkdownRun>,
    ) : MarkdownBlock

    data class Code(
        val text: String,
        val language: String,
    ) : MarkdownBlock

    data class Quote(
        val blocks: List<MarkdownBlock>,
    ) : MarkdownBlock

    data class ListBlock(
        val items: List<MarkdownListItem>,
    ) : MarkdownBlock

    data class Table(
        val rows: List<List<MarkdownCell>>,
    ) : MarkdownBlock

    data object Divider : MarkdownBlock
}

@Immutable
internal data class MarkdownListItem(
    val marker: String,
    val blocks: List<MarkdownBlock>,
    val checked: Boolean? = null,
)

@Immutable
internal data class MarkdownCell(
    val runs: List<MarkdownRun>,
    val textLength: Int,
    val alignment: CellAlignment,
    val header: Boolean,
)

internal enum class CellAlignment { START, CENTER, END }

@Immutable
internal data class MarkdownRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strike: Boolean = false,
    val code: Boolean = false,
    val link: String? = null,
)
