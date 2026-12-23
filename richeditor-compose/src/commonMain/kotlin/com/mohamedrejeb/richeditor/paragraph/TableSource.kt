package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.document.fitsRichTextTable
import com.mohamedrejeb.richeditor.parser.markdown.columnAlignmentOf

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

    /** For each line the original one it is, or -1 for a new one. */
    private val originalIndexes: IntArray by lazy {
        val indexes = IntArray(lines.size) { -1 }
        for (index in 0 until sameAbove) indexes[index] = index
        for (index in lines.size - sameBelow until lines.size) indexes[index] = index - lines.size + originalLines.size
        val changed = sameAbove until lines.size - sameBelow
        val left = (sameAbove until originalLines.size - sameBelow).toMutableSet()
        fun match(index: Int, original: Int) {
            indexes[index] = original
            left -= original
        }
        // A line that is still the same can be in another place, because one above it is new or gone. When some of several equal
        // ones are gone, it is only known for those in their old place.
        val originalsByText = left.groupBy { originalLines[it] }
        changed.groupBy { lines[it] }.forEach { (text, same) ->
            val originals = originalsByText[text].orEmpty()
            if (same.size == originals.size) same.forEachIndexed { at, index -> match(index, originals[at]) }
        }
        if (lines.size == originalLines.size)
            for (index in changed)
                if (indexes[index] < 0 && index in left && lines[index] == originalLines[index]) match(index, index)
        // As many lines as there were between two that are still there were edited in their place.
        var above = sameAbove - 1
        for (index in sameAbove..changed.last + 1) {
            val isEnd = index == changed.last + 1
            if (!isEnd && indexes[index] < 0) continue
            val originalAbove = if (above < 0) -1 else indexes[above]
            val original = if (isEnd) originalLines.size - sameBelow else indexes[index]
            val between = originalAbove + 1 until original
            if (index - above == original - originalAbove && between.all { it in left })
                for (line in above + 1 until index) match(line, line - above + originalAbove)
            above = index
        }
        indexes
    }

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
        if (columns == 0) return null
        // A few short rows below a very wide one would be a very large table.
        if (!fitsRichTextTable(columns, rows.map { (_, cells) -> cells })) return null
        val alignments = cellsOf(lines[start + 1]).take(columns).map(::columnAlignmentOf)
        val kept = rows.map { (index, sources) ->
            val (originalSources, cells) = originalRowOf(index) ?: return@map emptyList()
            sources.mapIndexed { column, source -> if (source == originalSources.getOrNull(column)) cells.getOrNull(column) else null }
        }
        // Each in a row of its own, because a formula could go on from one cell to the next.
        val changed = rows.flatMapIndexed { row, (_, sources) ->
            sources.filterIndexed { column, source -> source.isNotEmpty() && kept[row].getOrNull(column) == null }
        }
        val changedCells = if (changed.isEmpty()) emptyList() else readCells(changed) ?: return null
        var next = 0
        val read = rows.mapIndexed { row, (_, sources) ->
            sources.mapIndexed { column, source ->
                kept[row].getOrNull(column) ?: if (source.isEmpty()) RichTextTableCell.Empty else changedCells[next++]
            }
        }
        return RichTextTable(header = read.first(), rows = read.drop(1), columnAlignments = alignments)
    }

    private fun readCells(sources: List<String>): List<RichTextTableCell>? {
        val markdown = sources.joinToString(separator = "\n", prefix = "| |\n| --- |\n") { "| $it |" }
        return readTable(markdown)?.takeIf { it.columnCount == 1 && it.rows.size == sources.size }?.rows?.map { it.single() }
    }

    /** The Markdown and the cells of the row of the original table that the line at [index] was, or null for a new row. */
    private fun originalRowOf(index: Int): Pair<List<String>, List<RichTextTableCell>>? {
        val originalIndex = originalIndexes[index]
        // Below the header is the line with the dashes.
        val cells = when (originalIndex) {
            -1 -> return null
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
