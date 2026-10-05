package com.cy.codex.ui.markdown

import org.commonmark.ext.gfm.strikethrough.Strikethrough
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser
import java.net.URI
import java.util.LinkedHashMap
import java.util.Locale

/** Call parsing off the UI thread; cached documents are shared across compositions. */
internal object MarkdownParser {
    private const val CACHE_CHARACTERS = 500_000
    private const val CACHE_ENTRIES = 48
    private const val MAX_RICH_CHARACTERS = 500_000
    private val cache = LinkedHashMap<String, MarkdownDocument>(16, 0.75f, true)
    private var cachedCharacters = 0
    private val parser =
        Parser
            .builder()
            .maxOpenBlockParsers(24)
            .maxInlineNesting(32)
            .extensions(
                listOf(
                    TablesExtension.builder().maxCells(4_096).build(),
                    StrikethroughExtension.create(),
                ),
            ).build()

    fun cached(source: String): MarkdownDocument? = synchronized(cache) { cache[source] }

    fun parse(source: String): MarkdownDocument {
        cached(source)?.let { return it }
        val result =
            if (source.length > MAX_RICH_CHARACTERS) {
                literalDocument(source)
            } else {
                try {
                    MarkdownDocument(blocks(parser.parse(source)))
                } catch (_: IllegalArgumentException) {
                    // The table extension rejects pathological cell counts; retain all source text.
                    literalDocument(source)
                }
            }
        if (source.length <= CACHE_CHARACTERS) {
            synchronized(cache) {
                if (!cache.containsKey(source)) {
                    cache[source] = result
                    cachedCharacters += source.length
                }
                while (cachedCharacters > CACHE_CHARACTERS || cache.size > CACHE_ENTRIES) {
                    val oldest = cache.entries.iterator()
                    cachedCharacters -= oldest.next().key.length
                    oldest.remove()
                }
            }
        }
        return result
    }

    private fun literalDocument(source: String) =
        MarkdownDocument(
            source.chunked(16_384).map {
                MarkdownBlock.Paragraph(listOf(MarkdownRun(it, code = true)))
            },
            literalFallback = true,
        )

    private fun blocks(parent: Node): List<MarkdownBlock> =
        parent
            .children()
            .flatMap { node ->
                when (node) {
                    is Paragraph -> {
                        listOf(MarkdownBlock.Paragraph(runs(node)))
                    }

                    is Heading -> {
                        listOf(MarkdownBlock.Heading(node.level, runs(node)))
                    }

                    is FencedCodeBlock -> {
                        listOf(
                            MarkdownBlock.Code(node.literal, node.info.trim().substringBefore(' ')),
                        )
                    }

                    is IndentedCodeBlock -> {
                        listOf(MarkdownBlock.Code(node.literal, ""))
                    }

                    is HtmlBlock -> {
                        listOf(MarkdownBlock.Code(node.literal, "html"))
                    }

                    is BlockQuote -> {
                        listOf(MarkdownBlock.Quote(blocks(node)))
                    }

                    is BulletList -> {
                        listOf(listBlock(node, null))
                    }

                    is OrderedList -> {
                        listOf(listBlock(node, node.markerStartNumber))
                    }

                    is TableBlock -> {
                        listOf(table(node))
                    }

                    is ThematicBreak -> {
                        listOf(MarkdownBlock.Divider)
                    }

                    else -> {
                        blocks(node)
                    }
                }
            }.toList()

    private fun listBlock(
        node: Node,
        start: Int?,
    ): MarkdownBlock.ListBlock {
        val items =
            node
                .children()
                .mapIndexed { index, item ->
                    val children = blocks(item).toMutableList()
                    val paragraph = children.firstOrNull() as? MarkdownBlock.Paragraph
                    val firstRun = paragraph?.runs?.firstOrNull()
                    val task = firstRun?.text?.take(4)?.lowercase(Locale.ROOT)
                    val checked =
                        when (task) {
                            "[x] " -> true
                            "[ ] " -> false
                            else -> null
                        }
                    if (checked != null && paragraph != null && firstRun != null) {
                        children[0] =
                            paragraph.copy(
                                runs =
                                    listOf(firstRun.copy(text = firstRun.text.drop(4))) +
                                        paragraph.runs.drop(1),
                            )
                    }
                    MarkdownListItem(
                        marker = start?.let { "${it + index}." } ?: "•",
                        blocks = children,
                        checked = checked,
                    )
                }.toList()
        return MarkdownBlock.ListBlock(items)
    }

    private fun table(node: TableBlock): MarkdownBlock.Table {
        val rows =
            node
                .children()
                .flatMap { section ->
                    section.children().map { row ->
                        row
                            .children()
                            .filterIsInstance<TableCell>()
                            .map { cell ->
                                MarkdownCell(
                                    runs = runs(cell),
                                    alignment =
                                        when (cell.alignment) {
                                            TableCell.Alignment.CENTER -> CellAlignment.CENTER
                                            TableCell.Alignment.RIGHT -> CellAlignment.END
                                            else -> CellAlignment.START
                                        },
                                    header = cell.isHeader,
                                )
                            }.toList()
                    }
                }.toList()
        return MarkdownBlock.Table(rows)
    }

    private fun runs(
        parent: Node,
        style: MarkdownRun = MarkdownRun(""),
    ): List<MarkdownRun> =
        parent
            .children()
            .flatMap { node ->
                when (node) {
                    is Text -> {
                        listOf(style.copy(text = node.literal))
                    }

                    is Code -> {
                        listOf(style.copy(text = node.literal, code = true))
                    }

                    is Emphasis -> {
                        runs(node, style.copy(italic = true))
                    }

                    is StrongEmphasis -> {
                        runs(node, style.copy(bold = true))
                    }

                    is Strikethrough -> {
                        runs(node, style.copy(strike = true))
                    }

                    is Link -> {
                        runs(node, style.copy(link = node.destination))
                    }

                    is Image -> {
                        val label = runs(node).joinToString("") { it.text }.ifEmpty { node.destination }
                        listOf(style.copy(text = label, link = node.destination))
                    }

                    is HardLineBreak -> {
                        listOf(style.copy(text = "\n"))
                    }

                    is SoftLineBreak -> {
                        listOf(style.copy(text = "\n"))
                    }

                    is HtmlInline -> {
                        listOf(style.copy(text = node.literal, code = true))
                    }

                    else -> {
                        runs(node, style)
                    }
                }
            }.toList()

    private fun Node.children(): Sequence<Node> =
        sequence {
            var child = firstChild
            while (child != null) {
                yield(child)
                child = child.next
            }
        }
}

/** Remote file paths must not be opened as Android file URIs. */
internal fun isExternalMarkdownLink(destination: String): Boolean {
    if (destination.any { it.isISOControl() }) return false
    val uri =
        try {
            URI(destination)
        } catch (_: Exception) {
            return false
        }
    return when (uri.scheme?.lowercase(Locale.ROOT)) {
        "http", "https" -> !uri.host.isNullOrEmpty() && uri.userInfo == null
        "mailto" -> !uri.schemeSpecificPart.isNullOrEmpty()
        else -> false
    }
}
