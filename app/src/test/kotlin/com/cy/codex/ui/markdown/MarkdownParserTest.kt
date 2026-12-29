package com.cy.codex.ui.markdown

import com.hrm.latex.parser.LatexParser
import com.hrm.markdown.parser.ast.FencedCodeBlock
import com.hrm.markdown.parser.ast.Heading
import com.hrm.markdown.parser.ast.InlineCode
import com.hrm.markdown.parser.ast.InlineMath
import com.hrm.markdown.parser.ast.Link
import com.hrm.markdown.parser.ast.ListBlock
import com.hrm.markdown.parser.ast.ListItem
import com.hrm.markdown.parser.ast.MathBlock
import com.hrm.markdown.parser.ast.Paragraph
import com.hrm.markdown.parser.ast.StrongEmphasis
import com.hrm.markdown.parser.ast.Table
import com.hrm.markdown.parser.ast.TableBody
import com.hrm.markdown.parser.ast.TableCell
import com.hrm.markdown.parser.ast.TableHead
import com.hrm.markdown.parser.ast.TableRow
import com.hrm.markdown.parser.ast.Text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {
    @Test
    fun largeFencedCodeAndDocumentWideReferencesStayIntact() {
        val code = "🌍" + "a".repeat(3965) + "🌍\n"
        val body = code.repeat(150)
        val blocks = TranscriptMarkdown.parse("# Hello\n\n[docs][ref]\n\n```kotlin\n" + body + "```\n\n[ref]: https://example.org").children
        assertEquals("Hello", ((blocks.first() as Heading).children.single() as Text).literal)
        assertEquals("https://example.org", ((blocks[1] as Paragraph).children.single() as Link).destination)
        val codeBlock = blocks.filterIsInstance<FencedCodeBlock>().single()
        assertEquals(body, codeBlock.literal)
        assertEquals("kotlin", codeBlock.language)
        assertTrue(shouldExportText(codeBlock.literal))
    }

    @Test
    fun longStyledParagraphKeepsEveryCharacterAndStyle() {
        val source = "文".repeat(3967) + "🎯".repeat(3000)
        val paragraph = TranscriptMarkdown.parse("**$source**").children.single() as Paragraph
        val bold = paragraph.children.single() as StrongEmphasis
        val runs = bold.children.map { (it as Text).literal }
        assertEquals(source, runs.joinToString(""))
        assertFalse(runs.any { it.first().isLowSurrogate() || it.last().isHighSurrogate() })
    }

    @Test
    fun numberedItemsAndTaskMarkersRemainInOrder() {
        val source = (23..202).joinToString("\n") { "$it. [x] **item $it**" }
        val list = TranscriptMarkdown.parse(source).children.single() as ListBlock
        assertTrue(list.ordered)
        assertEquals(23, list.startNumber)
        val items = list.children.map { it as ListItem }
        assertTrue(items.all { it.taskListItem && it.checked })
        val texts =
            items.map {
                val paragraph = it.children.single() as Paragraph
                val bold = paragraph.children.single() as StrongEmphasis
                (bold.children.single() as Text).literal
            }
        assertEquals((23..202).map { "item $it" }, texts)
    }

    @Test
    fun longTableHasOneHeaderAndKeepsEveryRowAndAlignment() {
        val source = "| left | right |\n|:---|---:|\n" + (1..2500).joinToString("\n") { "| row | $it |" }
        val table = TranscriptMarkdown.parse(source).children.single() as Table
        val head =
            table.children
                .filterIsInstance<TableHead>()
                .single()
                .children
                .single() as TableRow
        assertTrue(head.children.all { (it as TableCell).isHeader })
        val rows =
            table.children
                .filterIsInstance<TableBody>()
                .single()
                .children
        val cells = rows.map { (it as TableRow).children[1] as TableCell }
        assertTrue(cells.all { it.alignment == Table.Alignment.RIGHT })
        assertEquals((1..2500).map(Int::toString), cells.map { (it.children.single() as Text).literal })
    }

    @Test
    fun nativeLatexParsesInlineAndDisplayMathWithoutChangingCode() {
        val inline = "x^2+y^2=z^2"
        val display = "\\frac{1}{2} + \\sqrt{2}"
        val blocks =
            TranscriptMarkdown.parse("勾股定理 \$$inline\$\n\n\$\$\n$display\n\$\$\n\n`\$literal\$`\n\n```sh\necho \$PATH\n```").children
        val formula = (blocks.first() as Paragraph).children.filterIsInstance<InlineMath>().single()
        val equation = blocks.filterIsInstance<MathBlock>().single()
        assertEquals(inline, formula.literal)
        assertEquals(display, equation.literal)
        val parser = LatexParser()
        assertTrue(parser.parseWithDiagnostics(formula.literal).diagnostics.isEmpty())
        assertTrue(parser.parseWithDiagnostics(equation.literal).diagnostics.isEmpty())
        assertEquals("\$literal\$", ((blocks[2] as Paragraph).children.single() as InlineCode).literal)
        assertEquals("echo \$PATH\n", (blocks[3] as FencedCodeBlock).literal)
    }

    @Test
    fun streamingCompletionKeepsPreviousMessageIndependent() {
        val source = "结果为 \$x^2"
        val initial = TranscriptMarkdown.parse(source).children.single() as Paragraph
        val completed = TranscriptMarkdown.parse("$source\$").children.single() as Paragraph
        assertEquals(
            "x^2",
            completed.children
                .filterIsInstance<InlineMath>()
                .single()
                .literal,
        )
        assertEquals(source, initial.children.joinToString("") { (it as Text).literal })
    }

    @Test
    fun incrementalUpdatesPreserveCompletedBlocksAndFinishOnTheFinalSource() {
        val stream = TranscriptStream()
        val start = "## Results\n\n**Ready**\n\n```kotlin\nval sum = 1\n"
        val heading = stream.update(start).children.first()
        val more = start + "println(sum)\n"
        val updated = stream.update(more)
        assertTrue(heading === updated.children.first())
        assertTrue((updated.children.last() as FencedCodeBlock).literal.contains("println(sum)"))
        val final = "Corrected **answer**"
        assertTrue(stream.update(final, finished = true) === TranscriptMarkdown.parse(final))
        assertTrue(TranscriptMarkdown.parse(final).supportsTranscriptBlocks())
        assertFalse(TranscriptMarkdown.parse("| Name | Title |\n|---|---|\n| A | B |").supportsTranscriptBlocks())
    }

    @Test
    fun onlyExternalTargetsArePassedToThePlatform() {
        assertTrue(isExternalMarkdownLink("https://example.org/README.md"))
        assertTrue(isExternalMarkdownLink("mailto:test@example.org"))
        assertFalse(isExternalMarkdownLink("file:///src/App.kt"))
        assertFalse(isExternalMarkdownLink("/src/App.kt:42"))
        assertFalse(isExternalMarkdownLink("https://me@example.org/"))
    }
}
