package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.document.fitsRichTextTable
import com.mohamedrejeb.richeditor.parser.markdown.columnAlignmentOf
import com.mohamedrejeb.richeditor.parser.markdown.columnMarkdown

/**
 * Reads the changed lines of a table again. The [original] table was shown as [originalLines], and a cell that still has
 * its Markdown is taken from it with all that Markdown cannot say.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class TableSource(
    private val original: RichTextTable,
    private val originalLines: List<String>,
    private val lines: List<String>,
    private val readTable: (markdown: String) -> RichTextTable?,
) {
    private val sameAbove = lines.zip(originalLines).takeWhile { (line, original) -> line == original }.size
    private val sameBelow =
        lines.asReversed().zip(originalLines.asReversed())
            .take(minOf(lines.size, originalLines.size) - sameAbove)
            .takeWhile { (line, original) -> line == original }.size

    /** The tables in the lines, and each line around them as it was typed. */
    fun read(): List<RichTextBlock> {
        val blocks = mutableListOf<RichTextBlock>()
        var index = 0
        while (index < lines.size) {
            val end = if (startsTable(index)) (index + 2 until lines.size).firstOrNull { '|' !in lines[it] } ?: lines.size else index
            val table = if (end > index) tableAt(index, end) else null
            val next = maxOf(end, index + 1)
            if (table != null) blocks += RichTextBlock(type = RichTextBlockType.Table(table))
            else lines.subList(index, next).mapTo(blocks) { RichTextBlock(text = it) }
            index = next
        }
        return blocks
    }

    private fun startsTable(index: Int): Boolean =
        '|' in lines[index] && index + 1 < lines.size && lines[index + 1].let { line ->
            '|' in line && '-' in line && line.all { it in "|:- \t" }
        }

    /** The table from the line at [start] up to [end]. A row can have more or fewer cells than the others while it is typed. */
    private fun tableAt(start: Int, end: Int): RichTextTable? {
        val rows = (start until end).filter { it != start + 1 }.map { index -> index to cellsOf(lines[index]) }
        val columns = rows.maxOf { (_, cells) -> cells.size }
        // A few short rows below a very wide one would be a very large table.
        if (!fitsRichTextTable(columns, rows.map { (_, cells) -> cells })) return null
        val alignments = cellsOf(lines[start + 1]).take(columns).map(::columnAlignmentOf)
        val markdown = buildString {
            rows.forEachIndexed { row, (_, cells) ->
                appendRow(List(columns) { cells.getOrElse(it) { "" } })
                if (row == 0) appendRow(List(columns) { columnMarkdown(TextAlign.Unspecified) })
            }
        }
        val table = readTable(markdown.trimEnd('\n'))?.takeIf { it.columnCount == columns && it.rows.size == rows.size - 1 } ?: return null
        val read = (listOf(table.header) + table.rows).mapIndexed { row, cells ->
            val (index, sources) = rows[row]
            val originalRow = originalRowOf(index)
            cells.mapIndexed { column, cell ->
                val source = sources.getOrNull(column)
                if (source != null && source == originalRow?.first?.getOrNull(column)) originalRow.second.getOrElse(column) { cell }
                else cell
            }
        }
        return RichTextTable(header = read.first(), rows = read.drop(1), columnAlignments = alignments)
    }

    private fun StringBuilder.appendRow(cells: List<String>) {
        cells.joinTo(this, separator = " | ", prefix = "| ", postfix = " |\n")
    }

    /** The Markdown and the cells of the row of the original table that the line at [index] was, or null for a new row. */
    private fun originalRowOf(index: Int): Pair<List<String>, List<RichTextTableCell>>? {
        val originalIndex = when {
            index < sameAbove -> index
            index >= lines.size - sameBelow -> index - lines.size + originalLines.size
            lines.size == originalLines.size -> index
            else -> return null
        }
        // Below the header is the line with the dashes.
        val cells = when (originalIndex) {
            0 -> original.header
            1 -> return null
            else -> original.rows[originalIndex - 2]
        }
        return cellsOf(originalLines[originalIndex]) to cells
    }

    /** What is between the bars of [line]. One behind a backslash is a character of its cell. */
    private fun cellsOf(line: String): List<String> {
        val cells = mutableListOf<String>()
        val trimmed = line.trim()
        var start = if (trimmed.startsWith('|')) 1 else 0
        for (index in start until trimmed.length) {
            if (trimmed[index] != '|' || index > 0 && trimmed[index - 1] == '\\') continue
            cells += trimmed.substring(start, index).trim()
            start = index + 1
        }
        if (start < trimmed.length) cells += trimmed.substring(start).trim()
        return cells
    }
}
