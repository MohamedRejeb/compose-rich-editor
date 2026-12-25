package com.mohamedrejeb.richeditor.document

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/** Keeps a short piece of untrusted input with one wide row from taking a lot of memory. */
private const val MaxFilledUpCells = 10_000L
private const val MaxWrittenEmptyCells = 1_000

/**
 * A table: one [header] row and the [rows] below it. Every row has the same number of cells. A
 * row given with fewer cells than the widest one is filled up with empty cells, at most 10,000 of
 * them in one table.
 *
 * [columnAlignments] holds one alignment for each column, [TextAlign.Unspecified] where the
 * column has none. Columns it is not given for are unspecified.
 */
@ExperimentalRichTextApi
@Immutable
public class RichTextTable(
    header: List<RichTextTableCell>,
    rows: List<List<RichTextTableCell>>,
    columnAlignments: List<TextAlign> = emptyList(),
) {
    /** The number of columns, at least 1. */
    public val columnCount: Int = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0)

    init {
        require(columnCount > 0) { "A table must have at least one column" }
        require(columnAlignments.size <= columnCount) {
            "columnAlignments has ${columnAlignments.size} entries for $columnCount columns"
        }
        val filledUpCells = (columnCount - header.size).toLong() + rows.sumOf { (columnCount - it.size).toLong() }
        require(filledUpCells <= MaxFilledUpCells) {
            "A table can be filled up with at most $MaxFilledUpCells empty cells, this one needs $filledUpCells"
        }
    }

    public val header: List<RichTextTableCell> = header.filledUp(columnCount, RichTextTableCell.Empty)
    public val rows: List<List<RichTextTableCell>> = rows.map { it.filledUp(columnCount, RichTextTableCell.Empty) }
    public val columnAlignments: List<TextAlign> = columnAlignments.filledUp(columnCount, TextAlign.Unspecified)

    override fun equals(other: Any?): Boolean =
        this === other || (
            other is RichTextTable && header == other.header && rows == other.rows &&
                columnAlignments == other.columnAlignments
            )

    override fun hashCode(): Int = 31 * (31 * header.hashCode() + rows.hashCode()) + columnAlignments.hashCode()

    override fun toString(): String =
        "RichTextTable(header=$header, rows=$rows, columnAlignments=$columnAlignments)"
}

/**
 * One cell of a [RichTextTable]: a piece of inline content. [text] and [spans] mean the same as
 * in a [RichTextBlock].
 */
@ExperimentalRichTextApi
@Immutable
public class RichTextTableCell(
    public val text: String,
    spans: List<RichTextSpanMark> = emptyList(),
) {
    public val spans: List<RichTextSpanMark> = spans.toList()

    init {
        requireMarksInside(text, this.spans)
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is RichTextTableCell && text == other.text && spans == other.spans)

    override fun hashCode(): Int = 31 * text.hashCode() + spans.hashCode()

    override fun toString(): String = "RichTextTableCell(text=$text, spans=$spans)"

    internal companion object {
        val Empty: RichTextTableCell = RichTextTableCell(text = "")
    }
}

private fun <T> List<T>.filledUp(size: Int, value: T): List<T> = List(size) { getOrElse(it) { value } }

/**
 * The rows as they are written. Rows can be filled up with thousands of cells from a few characters, so when there are many
 * empty ones at their ends, those are left out, as many as a reader can fill up again:
 * [maxLeftOut] at most.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTable.writtenRows(maxLeftOut: Int = MaxFilledUpCells.toInt()): List<List<RichTextTableCell>> {
    val trimmed = rows.map { row -> maxOf(row.indexOfLast { it.text.isNotEmpty() } + 1, 1) }
    if (trimmed.sumOf { columnCount - it } <= MaxWrittenEmptyCells) return rows
    var left = maxLeftOut
    return rows.mapIndexed { index, row ->
        val dropped = minOf(columnCount - trimmed[index], left)
        left -= dropped
        row.take(columnCount - dropped)
    }
}

/** Whether a table of [columnCount] columns can fill up [rows] with empty cells. */
@OptIn(ExperimentalRichTextApi::class)
internal fun fitsRichTextTable(columnCount: Int, rows: List<List<*>>): Boolean =
    rows.sumOf { (columnCount - it.size).toLong() } <= MaxFilledUpCells
