package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlHandler
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.document.fitsRichTextTable
import com.mohamedrejeb.richeditor.document.withShiftedRange
import com.mohamedrejeb.richeditor.document.writtenRows
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.paragraph.RichParagraph

/** What the parser found in a table, kept to be read later. */
internal sealed class HtmlEvent {
    abstract fun sendTo(handler: KsoupHtmlHandler)

    internal class Text(val text: String) : HtmlEvent() {
        override fun sendTo(handler: KsoupHtmlHandler) = handler.onText(text)
    }

    internal class Open(val name: String, val attributes: Map<String, String>, val isImplied: Boolean) : HtmlEvent() {
        override fun sendTo(handler: KsoupHtmlHandler) = handler.onOpenTag(name, attributes, isImplied)
    }

    internal class Close(val name: String, val isImplied: Boolean) : HtmlEvent() {
        override fun sendTo(handler: KsoupHtmlHandler) = handler.onCloseTag(name, isImplied)
    }
}

/** A `<table>` that is still open, with all that is in it. A table in it would make it a layout, so it has none. */
internal class OpenHtmlTable(val open: HtmlEvent.Open) {
    val events: MutableList<HtmlEvent> = mutableListOf()
}

/**
 * The table of an [OpenHtmlTable].
 *
 * @property above what is in the element and in no cell, such as its caption.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class HtmlTable(val above: List<HtmlEvent>, val table: RichTextTable)

/**
 * Reads the events of one table.
 *
 * @param readCell the paragraphs of the content of a cell.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class HtmlTableReader(
    private val source: OpenHtmlTable,
    private val readCell: (List<HtmlEvent>) -> List<RichParagraph>,
) {
    /** Events in which every element that is opened is closed, also when a cell ends inside of it as in `<td><b>a<td>`. */
    private class Events {
        val all = mutableListOf<HtmlEvent>()
        private val open = mutableListOf<String>()

        fun add(event: HtmlEvent) {
            if (event is HtmlEvent.Open) open += event.name
            if (event is HtmlEvent.Close) {
                val index = open.lastIndexOf(event.name)
                if (index < 0) return
                open.removeAt(index)
            }
            all += event
        }

        fun end() {
            while (open.isNotEmpty()) all += HtmlEvent.Close(open.removeAt(open.lastIndex), isImplied = true)
        }
    }

    /** What the attributes of an element say about the text in it, with what those around it say. */
    private class Format(val style: SpanStyle, val alignment: TextAlign)

    private class Cell(val open: HtmlEvent.Open, val format: Format) {
        val events = Events()
    }

    private val rows = mutableListOf<MutableList<Cell>>()
    private val above = Events()
    private var hasHeader = false
    private var hasBlocks = false

    /** The table, or null when the element is only there to place its content, as many emails have it. */
    fun read(): HtmlTable? {
        if (source.open.attributes["role"]?.lowercase() in LayoutRoles) return null
        collectCells()
        // Without a header cell it can still be one, such as a table of Google Docs.
        if (!hasHeader && (hasBlocks || rows.maxOfOrNull { it.size } == 1)) return null
        // A cell of a row above can go on in a row without cells, so these count up to here.
        val grid = grid()?.filter { row -> row.any { it != null } } ?: return null
        val columns = grid.maxOfOrNull { it.size } ?: return null
        if (columns == 0 || !fitsRichTextTable(columns, grid) || grid.sumOf { columns - it.size } > maxEmptyCells()) return null

        val cells = grid.map { row -> row.map { cell -> if (cell == null) RichTextTableCell.Empty to TextAlign.Unspecified else read(cell) } }
        return HtmlTable(
            above = above.all.takeIf { events -> events.any { it is HtmlEvent.Text && it.text.isNotBlank() || it is HtmlEvent.Open && it.name == "img" } }.orEmpty(),
            table = RichTextTable(
                header = cells.first().map { it.first },
                rows = cells.drop(1).map { row -> row.map { it.first } },
                columnAlignments = List(columns) { column ->
                    cells.take(2).firstNotNullOfOrNull { row -> row.getOrNull(column)?.second?.takeIf { it != TextAlign.Unspecified } }
                        ?: TextAlign.Unspecified
                },
            ),
        )
    }

    private fun collectCells() {
        var cell: Cell? = null
        val tableFormat = source.open.format(Format(SpanStyle(), TextAlign.Unspecified))
        var partFormat = tableFormat
        var rowFormat = tableFormat
        // An element that is not shown, such as a `<style>` of the table.
        var skipped: String? = null
        fun endCell() {
            cell?.events?.end()
            cell = null
        }
        source.events.fastForEach { event ->
            val name = (event as? HtmlEvent.Open)?.name ?: (event as? HtmlEvent.Close)?.name
            when {
                skipped != null -> if (event is HtmlEvent.Close && name == skipped) skipped = null
                name == "td" || name == "th" -> {
                    endCell()
                    if (event is HtmlEvent.Open) {
                        if (rows.isEmpty()) rows += mutableListOf<Cell>()
                        rows.last() += Cell(event, event.format(rowFormat)).also { cell = it }
                        if (name == "th") hasHeader = true
                    }
                }
                name == "tr" -> {
                    endCell()
                    rowFormat = partFormat
                    if (event is HtmlEvent.Open) {
                        rowFormat = event.format(partFormat)
                        rows += mutableListOf<Cell>()
                    }
                }
                name in TableParts -> {
                    endCell()
                    partFormat = if (event is HtmlEvent.Open && name != "caption") event.format(tableFormat) else tableFormat
                    rowFormat = partFormat
                }
                cell == null && event is HtmlEvent.Open && name in skippedHtmlElements -> skipped = name
                else -> {
                    if (event is HtmlEvent.Open && name in LayoutElements) hasBlocks = true
                    (cell?.events ?: above).add(event)
                }
            }
        }
        endCell()
        above.end()
    }

    /**
     * The cells of each row, null where a cell of another row or column goes on: its text is only in its first place.
     * Null when these are many more than the cells, as a few characters could ask for thousands of columns.
     */
    private fun grid(): List<List<Cell?>>? {
        var room = maxEmptyCells()
        // For each column, in how many rows from here on a cell from above goes on.
        var rowsLeft = IntArray(0)
        // No column behind this one has any.
        var lastOpen = -1
        return rows.map { cells ->
            val row = mutableListOf<Cell?>()
            fun skipOpenColumns() {
                while (row.size < rowsLeft.size && rowsLeft[row.size] > 0) {
                    rowsLeft[row.size]--
                    row += null
                    room--
                }
            }
            cells.fastForEachIndexed { cellIndex, cell ->
                skipOpenColumns()
                val rowsBelow = cell.span("rowspan") - 1
                // A row ends with its last cell. Many titles have a `colspan` of 100 to reach over any number of columns.
                val columns = if (cellIndex == cells.lastIndex && rowsBelow == 0) 1 else cell.span("colspan")
                room -= columns - 1
                if (room < 0) return null
                repeat(columns) { index ->
                    // Two cells can be in the same place, and then the one from above is over.
                    if (rowsBelow > 0) {
                        if (row.size >= rowsLeft.size) rowsLeft = rowsLeft.copyOf(maxOf(row.size + 1, rowsLeft.size * 2))
                        rowsLeft[row.size] = rowsBelow
                        lastOpen = maxOf(lastOpen, row.size)
                    } else if (row.size < rowsLeft.size) {
                        rowsLeft[row.size] = 0
                    }
                    row += if (index == 0) cell else null
                }
            }
            // Those behind the last cell of the row, with the gaps between them.
            while (lastOpen >= 0 && rowsLeft[lastOpen] == 0) lastOpen--
            while (row.size <= lastOpen && room >= 0) {
                if (rowsLeft[row.size] > 0) rowsLeft[row.size]--
                row += null
                room--
            }
            if (room < 0) return null
            row
        }
    }

    private fun maxEmptyCells(): Int = maxFilledUpHtmlCells(rows.sumOf { it.size })

    private fun Cell.span(attribute: String): Int =
        open.attributes[attribute]?.trim()?.toIntOrNull()?.coerceIn(1, MaxSpannedCells) ?: 1

    private fun read(cell: Cell): Pair<RichTextTableCell, TextAlign> {
        val style = cell.format.style.let { if (it.fontWeight == FontWeight.Normal) it.copy(fontWeight = null) else it }
        val paragraphs = readCell(cell.events.all)
        if (style != SpanStyle()) paragraphs.fastForEach { it.wrapIn(style) }
        val blocks = RichTextDocumentEncoder.encode(paragraphs).blocks

        val text = StringBuilder()
        val spans = mutableListOf<RichTextSpanMark>()
        // The last number of each open list, 0 for one without numbers.
        val numbers = mutableListOf<Int>()
        // Where in the list the marks are that end with the line above.
        var open = emptyList<Int>()
        blocks.fastForEachIndexed { index, block ->
            if (index > 0) text.append('\n')
            val (line, marks) = lineOf(block, numbers)
            open = spans.addLine(marks, start = text.length, length = line.length, open = open)
            text.append(line)
        }

        val textAlign = blocks.firstOrNull { it.text.isNotEmpty() }?.textAlign ?: TextAlign.Unspecified
        return RichTextTableCell(text.toString(), spans) to columnAlignment(textAlign).takeIf { it != TextAlign.Unspecified }.let { it ?: cell.format.alignment }
    }

    private fun HtmlEvent.Open.format(around: Format): Format {
        val css = attributes["style"]?.let { CssEncoder.parseCssStyle(it) }.orEmpty()
        val alignment = columnAlignment(attributes["align"].takeIf { name != TableTagName } ?: css["text-align"])
        return Format(
            style = if (css.isEmpty()) around.style else around.style.merge(CssEncoder.parseCssStyleMapToSpanStyle(css)),
            alignment = if (alignment == TextAlign.Unspecified) around.alignment else alignment,
        )
    }

    private fun RichParagraph.wrapIn(style: SpanStyle) {
        val wrapper = RichSpan(paragraph = this, spanStyle = style)
        children.fastForEach { it.parent = wrapper }
        wrapper.children += children
        children.clear()
        children += wrapper
    }

    /** A cell has only text, so what else is in it becomes that. */
    private fun lineOf(block: RichTextBlock, numbers: MutableList<Int>): Pair<String, List<RichTextSpanMark>> = when (val type = block.type) {
        is RichTextBlockType.ListItem -> {
            while (numbers.size > type.indent + 1) numbers.removeAt(numbers.lastIndex)
            while (numbers.size <= type.indent) numbers += 0
            numbers[type.indent] = if (type.ordered) type.startNumber ?: (numbers[type.indent] + 1) else 0
            val box = when (type.checked) {
                null -> ""
                true -> "[x] "
                false -> "[ ] "
            }
            val marker = (if (type.ordered) "${numbers[type.indent]}. " else "• ") + box
            marker + block.text to block.spans.map { it.withShiftedRange(marker.length) }
        }
        is RichTextBlockType.CodeBlock ->
            block.text to if (block.text.isEmpty()) emptyList() else listOf(RichTextSpanMark.CodeSpan(block.text.indices))
        is RichTextBlockType.Math -> type.latex.lines().joinToString(" ").trim().let { latex ->
            latex to if (latex.isEmpty()) emptyList() else listOf(RichTextSpanMark.Math(latex.indices))
        }
        else -> block.text to block.spans
    }.also {
        if (block.type !is RichTextBlockType.ListItem) while (numbers.size > block.listDepth) numbers.removeAt(numbers.lastIndex)
    }

    /**
     * Adds the marks of the line that starts at [start]. One that goes on from the line above, where it is in [open], is
     * one mark. Returns where the marks are that end with this line.
     */
    private fun MutableList<RichTextSpanMark>.addLine(marks: List<RichTextSpanMark>, start: Int, length: Int, open: List<Int>): List<Int> {
        val openBelow = mutableListOf<Int>()
        marks.fastForEach { mark ->
            val moved = mark.withShiftedRange(start)
            val above = if (mark.range.first == 0 && mark.canGoOn()) open.firstOrNull { this[it].withRange(moved.range) == moved } else null
            if (above == null) add(moved) else set(above, moved.withRange(this[above].range.first..moved.range.last))
            if (mark.range.last == length - 1) openBelow += above ?: lastIndex
        }
        return openBelow
    }

    private fun RichTextSpanMark.canGoOn(): Boolean =
        this !is RichTextSpanMark.Image && this !is RichTextSpanMark.Token && this !is RichTextSpanMark.Math

    private companion object {
        val LayoutRoles = setOf("presentation", "none")
        val TableParts = setOf("thead", "tbody", "tfoot", "colgroup", "col", "caption")
        /** Without a header cell, a table with one of these in it is a layout, such as an email signature with a logo. */
        val LayoutElements = setOf("img", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "pre", "blockquote", "hr")
    }
}

/** As many as a table can be filled up with, see [RichTextTable]. */
private const val MaxSpannedCells = 10_000
private const val MaxFilledUpPerCell = 20

/** How many cells without a text of their own a table with this many [cells] can get when it is read. */
private fun maxFilledUpHtmlCells(cells: Int): Int = minOf(cells.toLong() * MaxFilledUpPerCell, MaxSpannedCells.toLong()).toInt()

/** The rows as they are written in HTML, where the reader fills up fewer cells the fewer there are. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTable.writtenHtmlRows(): List<List<RichTextTableCell>> {
    val cells = (rows.size + 1L) * columnCount
    return writtenRows(maxLeftOut = minOf(cells * MaxFilledUpPerCell / (MaxFilledUpPerCell + 1), MaxSpannedCells.toLong()).toInt())
}

/** The alignment that Markdown has for a column with this `align` attribute or `text-align` property. */
private fun columnAlignment(value: String?): TextAlign = when (value?.trim()?.lowercase()) {
    "left", "start" -> TextAlign.Start
    "center" -> TextAlign.Center
    "right", "end" -> TextAlign.End
    else -> TextAlign.Unspecified
}

private fun columnAlignment(textAlign: TextAlign): TextAlign = when (textAlign) {
    TextAlign.Left, TextAlign.Start -> TextAlign.Start
    TextAlign.Center -> TextAlign.Center
    TextAlign.Right, TextAlign.End -> TextAlign.End
    else -> TextAlign.Unspecified
}

/** The `align` attribute of a cell in a column with [alignment], or null when it needs none. */
internal fun alignAttribute(alignment: TextAlign): String? = when (alignment) {
    TextAlign.Left, TextAlign.Start -> "left"
    TextAlign.Center -> "center"
    TextAlign.Right, TextAlign.End -> "right"
    else -> null
}
