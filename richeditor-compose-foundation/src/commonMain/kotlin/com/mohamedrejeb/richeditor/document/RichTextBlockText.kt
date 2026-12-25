package com.mohamedrejeb.richeditor.document

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.paragraph.DividerText

private const val CellSeparator = " | "

/**
 * This block as blocks of plain paragraphs, for a place that has no table, formula or divider:
 * one paragraph for each row of a table and each line of a formula. Any other block is returned
 * as it is. The paragraphs stay in the quote and the list item of the block.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextBlock.toTextBlocks(): List<RichTextBlock> {
    val blocks = when (val type = type) {
        is RichTextBlockType.Table -> (listOf(type.table.header) + type.table.rows).map { rowBlock(it) }
        is RichTextBlockType.Math -> type.latex.lines().map { asParagraph(text = it) }
        is RichTextBlockType.Divider -> listOf(asParagraph(text = DividerText))
        is RichTextBlockType.Unknown -> listOf(asParagraph(text = text.withoutLineBreaks()))
        else -> return listOf(this)
    }
    return blocks.mapIndexed { index, block ->
        if (index == 0) block else block.copy(quote = block.quote?.withStart(false))
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.asParagraph(text: String, spans: List<RichTextSpanMark> = emptyList()): RichTextBlock =
    copy(text = text, type = RichTextBlockType.Paragraph, spans = spans)

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.rowBlock(cells: List<RichTextTableCell>): RichTextBlock {
    val text = StringBuilder()
    val spans = mutableListOf<RichTextSpanMark>()
    // The empty cells at the end of a row say nothing, and a table can be filled up with many.
    cells.dropLastWhile { it.text.isEmpty() }.forEachIndexed { index, cell ->
        if (index > 0) text.append(CellSeparator)
        val offset = text.length
        text.append(cell.text.withoutLineBreaks())
        cell.spans.mapTo(spans) { it.withShiftedRange(offset) }
    }
    return asParagraph(text = text.toString(), spans = spans)
}

@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextSpanMark.withShiftedRange(offset: Int): RichTextSpanMark =
    withRange(range.first + offset..range.last + offset)

/** A paragraph has no line breaks. The length stays the same, so marks still fit. */
private fun String.withoutLineBreaks(): String = replace('\n', ' ').replace('\r', ' ')

@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextQuote.withStart(isQuoteStart: Boolean): RichTextQuote =
    if (this.isQuoteStart == isQuoteStart) this
    else RichTextQuote(depth = depth, alert = alert, isQuoteStart = isQuoteStart)
