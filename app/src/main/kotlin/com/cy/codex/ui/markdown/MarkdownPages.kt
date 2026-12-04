package com.cy.codex.ui.markdown

// Charge short nodes as well as text: hundreds of tiny spans, cells or bullets also cost layout.
private const val PAGE_UNITS = 8_192
private const val NODE_UNITS = 128
private const val LINE_UNITS = 100
private const val TEXT_UNITS = 4_096

private data class Piece(
    val block: MarkdownBlock,
    val units: Int,
)

internal fun plainTextDocument(source: String): MarkdownDocument =
    paginateMarkdown(listOf(MarkdownBlock.Paragraph(listOf(MarkdownRun(source)))))

internal fun paginateMarkdown(blocks: List<MarkdownBlock>): MarkdownDocument =
    MarkdownDocument(
        pieces(blocks).groups(PAGE_UNITS) { it.units }.map { page -> page.map { it.block } }.toList(),
    )

private fun pieces(blocks: List<MarkdownBlock>): Sequence<Piece> =
    blocks.asSequence().flatMap { block ->
        when (block) {
            is MarkdownBlock.Paragraph -> {
                runPages(block.runs).map { Piece(block.copy(runs = it), it.units()) }
            }

            is MarkdownBlock.Heading -> {
                runPages(block.runs).map { Piece(block.copy(runs = it), it.units()) }
            }

            is MarkdownBlock.Code -> {
                textChunks(block.text).map { Piece(block.copy(text = it), textUnits(it)) }
            }

            MarkdownBlock.Divider -> {
                sequenceOf(Piece(block, NODE_UNITS))
            }

            is MarkdownBlock.Quote -> {
                pieces(block.blocks).groups(PAGE_UNITS) { it.units }.map { group ->
                    Piece(MarkdownBlock.Quote(group.map { it.block }), NODE_UNITS + group.sumOf { it.units })
                }
            }

            is MarkdownBlock.ListBlock -> {
                block.items
                    .asSequence()
                    .flatMap { item ->
                        pieces(item.blocks)
                            .ifEmpty { sequenceOf(Piece(MarkdownBlock.Paragraph(emptyList()), NODE_UNITS)) }
                            .groups(PAGE_UNITS) { it.units }
                            .mapIndexed { index, group ->
                                val continuation =
                                    item.copy(
                                        blocks = group.map { it.block },
                                        marker = if (index == 0) item.marker else "",
                                        checked = item.checked.takeIf { index == 0 },
                                    )
                                continuation to (NODE_UNITS + group.sumOf { it.units })
                            }
                    }.groups(PAGE_UNITS) { it.second }
                    .map { group ->
                        Piece(MarkdownBlock.ListBlock(group.map { it.first }), group.sumOf { it.second })
                    }
            }

            is MarkdownBlock.Table -> {
                tablePieces(block)
            }
        }
    }

private fun tablePieces(table: MarkdownBlock.Table): Sequence<Piece> =
    sequence {
        val header = table.rows.firstOrNull() ?: return@sequence
        // Keep even a table with thousands of columns inside Compose's layout dimension limits.
        for (start in header.indices step 16) {
            val end = minOf(start + 16, header.size)
            val headings = header.subList(start, end)
            val headingUnits = headings.visibleUnits()
            val body =
                table.rows
                    .asSequence()
                    .drop(1)
                    .map { it.subList(start, end) }
            val groups =
                body
                    .groups((PAGE_UNITS - headingUnits).coerceAtLeast(1)) { row ->
                        row.visibleUnits()
                    }.ifEmpty { sequenceOf(emptyList()) }
            for (rows in groups) {
                yield(
                    Piece(
                        MarkdownBlock.Table(listOf(headings) + rows),
                        headingUnits + rows.sumOf { row -> row.visibleUnits() },
                    ),
                )
            }
        }
    }

private fun List<MarkdownCell>.visibleUnits(): Int = sumOf { it.pages.firstOrNull()?.units() ?: NODE_UNITS }

internal fun runPages(runs: List<MarkdownRun>): Sequence<List<MarkdownRun>> =
    runs
        .asSequence()
        .flatMap { run ->
            textChunks(run.text).map { if (it === run.text) run else run.copy(text = it) }
        }.groups(TEXT_UNITS) { textUnits(it.text) }

private fun List<MarkdownRun>.units(): Int = sumOf { textUnits(it.text) } + NODE_UNITS

private fun textUnits(value: String): Int = NODE_UNITS + value.length + value.count { it == '\n' } * LINE_UNITS

private fun textChunks(value: String): Sequence<String> =
    sequence {
        if (textUnits(value) <= TEXT_UNITS) {
            yield(value)
            return@sequence
        }
        var start = 0
        while (start < value.length) {
            var end = start
            var lastBreak = start
            var units = NODE_UNITS
            while (end < value.length && units < TEXT_UNITS) {
                val ch = value[end++]
                units += if (ch == '\n') LINE_UNITS + 1 else 1
                if (ch == '\n') lastBreak = end
            }
            if (end < value.length) {
                if (lastBreak > start) end = lastBreak
                if (value[end - 1].isHighSurrogate() && value[end].isLowSurrogate()) end--
            }
            yield(value.substring(start, end))
            start = end
        }
    }

private fun <T> Sequence<T>.groups(
    limit: Int,
    units: (T) -> Int,
): Sequence<List<T>> =
    sequence {
        var group = mutableListOf<T>()
        var used = 0
        for (value in this@groups) {
            val cost = units(value)
            if (group.isNotEmpty() && used + cost > limit) {
                yield(group)
                group = mutableListOf()
                used = 0
            }
            group.add(value)
            used += cost
        }
        if (group.isNotEmpty()) yield(group)
    }
