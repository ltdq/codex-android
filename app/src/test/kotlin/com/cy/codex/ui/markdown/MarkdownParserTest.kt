package com.cy.codex.ui.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun largeFencedCodeAndDocumentWideReferencesSurvivePaging() {
        val code = "🌍" + "a".repeat(3965) + "🌍\n"
        val body = code.repeat(150)
        val document = MarkdownParser.parse("# Hello\n\n[docs][ref]\n\n```kotlin\n" + body + "```\n\n[ref]: https://example.org")
        val blocks = document.pages.flatten()
        assertFalse(document.literalFallback)
        assertTrue(document.pages.size > 10)
        assertEquals("Hello", (blocks.first() as MarkdownBlock.Heading).runs.single().text)
        assertEquals("https://example.org", (blocks[1] as MarkdownBlock.Paragraph).runs.single().link)
        val segments = blocks.filterIsInstance<MarkdownBlock.Code>()
        assertEquals(body, segments.joinToString("") { it.text })
        assertTrue(segments.all { it.language == "kotlin" && it.fullText === segments.first().fullText })
        assertFalse(segments.any { it.text.first().isLowSurrogate() || it.text.last().isHighSurrogate() })
    }

    @Test
    fun splitStyledParagraphKeepsEveryCharacterAndStyle() {
        val source = "文".repeat(3967) + "🎯".repeat(3000)
        val paragraphs =
            MarkdownParser
                .parse("**$source**")
                .pages
                .flatten()
                .filterIsInstance<MarkdownBlock.Paragraph>()
        val runs = paragraphs.flatMap { it.runs }
        assertTrue(runs.all { it.bold })
        assertEquals(source, runs.joinToString("") { it.text })
        assertFalse(runs.any { it.text.startsWithLowSurrogate() || it.text.last().isHighSurrogate() })
    }

    @Test
    fun numberedItemsAndTaskMarkersRemainInOrderAcrossPages() {
        val source = (23..202).joinToString("\n") { "$it. [x] **item $it**" }
        val document = MarkdownParser.parse(source)
        assertTrue(document.pages.size > 1)
        val items =
            document.pages
                .flatten()
                .filterIsInstance<MarkdownBlock.ListBlock>()
                .flatMap { it.items }
        assertEquals((23..202).map { "$it." }, items.map { it.marker })
        assertTrue(items.all { it.checked == true })
    }

    @Test
    fun longTableRepeatsHeaderWithoutLosingBodyRowsOrAlignment() {
        val source = "| left | right |\n|:---|---:|\n" + (1..2500).joinToString("\n") { "| row | $it |" }
        val tables =
            MarkdownParser
                .parse(source)
                .pages
                .flatten()
                .filterIsInstance<MarkdownBlock.Table>()
        assertTrue(tables.size > 1)
        assertTrue(tables.all { it.rows.first().all { cell -> cell.header } })
        val cells = tables.flatMap { table -> table.rows.drop(1).map { it[1] } }
        assertTrue(cells.all { it.alignment == CellAlignment.END })
        assertEquals(
            (1..2500).map(Int::toString),
            cells.map {
                it.pages
                    .flatten()
                    .single()
                    .text
            },
        )
    }

    private fun String.startsWithLowSurrogate(): Boolean = isNotEmpty() && first().isLowSurrogate()
}
