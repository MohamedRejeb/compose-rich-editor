package com.mohamedrejeb.richeditor.document

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.withRange

/** This table with an empty row at [index] of its rows, which the header is not one of. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTable.withRowInserted(index: Int): RichTextTable =
    RichTextTable(header, rows.toMutableList().apply { add(index, List(columnCount) { RichTextTableCell.Empty }) }, columnAlignments)

@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTable.withRowRemoved(index: Int): RichTextTable =
    RichTextTable(header, rows.filterIndexed { row, _ -> row != index }, columnAlignments)

@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTable.withColumnInserted(index: Int): RichTextTable {
    fun <T> List<T>.with(value: T) = toMutableList().apply { add(index, value) }
    return RichTextTable(
        header = header.with(RichTextTableCell.Empty),
        rows = rows.map { it.with(RichTextTableCell.Empty) },
        columnAlignments = columnAlignments.with(TextAlign.Unspecified),
    )
}

@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTable.withColumnRemoved(index: Int): RichTextTable {
    fun <T> List<T>.without() = filterIndexed { column, _ -> column != index }
    return RichTextTable(header.without(), rows.map { it.without() }, columnAlignments.without())
}

/** This table with [text] in the cell at [column] of [row], where the header is row 0. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTable.withCellText(row: Int, column: Int, text: String): RichTextTable {
    fun List<RichTextTableCell>.changed() = mapIndexed { index, cell -> if (index == column) cell.withText(text) else cell }
    return RichTextTable(
        header = if (row == 0) header.changed() else header,
        rows = rows.mapIndexed { index, cells -> if (index == row - 1) cells.changed() else cells },
        columnAlignments = columnAlignments,
    )
}

/** This cell with another [text]. A mark stays on the text it is on, and covers what is typed inside of it. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTableCell.withText(text: String): RichTextTableCell {
    val old = this.text
    // The part from start to oldEnd was replaced by text up to newEnd.
    val start = old.commonPrefixWith(text).length
    val sameEnd = old.commonSuffixWith(text).length.coerceAtMost(minOf(old.length, text.length) - start)
    val oldEnd = old.length - sameEnd
    val newEnd = text.length - sameEnd
    val delta = newEnd - oldEnd
    return RichTextTableCell(
        text = text,
        spans = spans.mapNotNull { mark ->
            val markStart = mark.range.first
            val markEnd = mark.range.last + 1
            val isChanged = markStart < oldEnd && markEnd > start || start == oldEnd && start > markStart && start < markEnd
            // The text of these is one element.
            val isWhole = mark is RichTextSpanMark.Image || mark is RichTextSpanMark.Token || mark is RichTextSpanMark.Math
            if (isWhole && isChanged) return@mapNotNull null
            // Text typed at the end goes on with the formatting, as in an editor, but not with a link.
            val grows = !isWhole && mark !is RichTextSpanMark.Link && start == oldEnd && markEnd == start
            val coversChange = markStart <= start && markEnd >= oldEnd && start < oldEnd
            val newStart = when {
                markStart < start || coversChange -> markStart
                markStart >= oldEnd -> markStart + delta
                else -> newEnd
            }
            val newMarkEnd = when {
                grows || markEnd > start && markEnd >= oldEnd -> markEnd + delta
                else -> minOf(markEnd, start)
            }
            if (newStart < newMarkEnd) mark.withRange(newStart..<newMarkEnd) else null
        },
    )
}
