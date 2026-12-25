package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.document.writtenRows
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter.trimmed
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter.withoutCarriageReturns
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth

/**
 * How many characters of addresses can still be repeated. A link in a cell repeats its address on each line, so
 * without a limit for all of them together a small document could fill the memory.
 */
internal class RepeatedAddresses(textLength: Int) {
    private var left = maxOf(100_000, textLength)

    fun canRepeat(address: String): Boolean {
        if (address.length > left) return false
        left -= address.length
        return true
    }
}

/** A byte order mark is no space, but other readers drop it, and a `<br>` below it would start an HTML block there. */
private fun Char.isInvisible(): Boolean = isWhitespace() || this == '\uFEFF'

private fun String.isEmptyLine(): Boolean = all { it.isInvisible() }

private fun String.isNotEmptyLine(): Boolean = !isEmptyLine()

// Every other reader shows the title of another one as text.
private val KnownAlerts =
    setOf(RichTextAlert.Note, RichTextAlert.Tip, RichTextAlert.Important, RichTextAlert.Warning, RichTextAlert.Caution)
private val AlertTitle = Regex("\\[![A-Za-z]+\\](?!\\().*")

/** The line that makes a quote an alert of this kind, or null when Markdown has none for it. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextAlert.markdownTitle(): String? = if (this in KnownAlerts) "[!${toString().uppercase()}]" else null

/** Text such as `[!NOTE]` at the start of a quote would make it an alert. */
internal fun escapeAlertTitle(firstLine: String): String = if (AlertTitle.matches(firstLine)) "\\" + firstLine else firstLine

/** What stands for a column with this [alignment] below the header of a table. */
internal fun columnMarkdown(alignment: TextAlign): String = when (alignment) {
    TextAlign.Start, TextAlign.Left -> ":---"
    TextAlign.Center -> ":---:"
    TextAlign.End, TextAlign.Right -> "---:"
    else -> "---"
}

internal fun columnAlignmentOf(markdown: String): TextAlign {
    val column = markdown.trim()
    return when {
        column.length > 1 && column.startsWith(':') && column.endsWith(':') -> TextAlign.Center
        column.startsWith(':') -> TextAlign.Start
        column.endsWith(':') -> TextAlign.End
        else -> TextAlign.Unspecified
    }
}

/** Writes a document as Markdown that [MarkdownDocumentReader] reads as the same document. */
@OptIn(ExperimentalRichTextApi::class)
internal object MarkdownDocumentWriter {

    fun write(document: RichTextDocument): String = MarkdownBlockWriter(document.blocks).write()

    /** The lines of [table]. A line break in a cell is written as `<br>`, because a row is one line. */
    fun tableLines(
        table: RichTextTable,
        repeats: RepeatedAddresses = RepeatedAddresses((table.header + table.rows.flatten()).sumOf { it.text.length }),
    ): List<String> {
        val alignments = table.columnAlignments.map(::columnMarkdown)
        val cells = table.header + table.rows.flatten()
        // A reader without tables takes all of it for one paragraph.
        val hasCode = cells.any { cell -> cell.spans.any { it is RichTextSpanMark.CodeSpan } }
        fun cell(cell: RichTextTableCell) = cell(cell, hasCode, repeats)
        return (listOf(table.header.map(::cell), alignments) + table.writtenRows().map { it.map(::cell) })
            .map { cells -> cells.joinToString(separator = " | ", prefix = "| ", postfix = " |") }
    }

    private fun cell(cell: RichTextTableCell, hasCode: Boolean, repeats: RepeatedAddresses): String {
        val lines = cell.text.withoutCarriageReturns().split('\n')
        // Before they are split, or a mark for every line on every line would be too many.
        val writable = MarkdownInlineWriter.writableMarks(cell.text, cell.spans).filterNot { mark ->
            // Some readers end the cell at the bar in `\\|`, and the rest of the code would be Markdown. As text it is `\\\|`.
            mark is RichTextSpanMark.CodeSpan && "\\|" in cell.text.substring(mark.range)
        }
        val marks = marksByLine(lines, writable, repeats)
        val lastMath = maxOf(cell.text.lastIndexOf('$'), cell.spans.maxOfOrNull { if (it is RichTextSpanMark.Math) it.range.last else -1 } ?: -1)
        var start = 0
        return lines.mapIndexed { index, line ->
            val (text, marksOfText) = trimmed(line, marks[index])
            val markdown = MarkdownInlineWriter.write(
                text = text,
                marks = marksOfText,
                startsLine = false,
                isBelowBreak = index > 0,
                isAboveBreak = index < lines.lastIndex,
                readsMath = true,
                hasMathBelow = lastMath >= start + line.length,
                hasCodeAround = hasCode,
                isInCell = true,
            )
            start += line.length + 1
            // A bar ends the cell, also in code and in a formula.
            markdown.trim().replace("|", "\\|")
        }.joinToString("<br>")
    }

    /**
     * The part of each of [marks] that is in each of [lines].
     *
     * An image or a mention over several lines is only in the first of them. The text of a link has no link on
     * the lines for which there are no [repeats] left.
     */
    fun marksByLine(
        lines: List<String>,
        marks: List<RichTextSpanMark>,
        repeats: RepeatedAddresses,
    ): List<List<RichTextSpanMark>> {
        if (lines.size == 1) return listOf(marks)
        val starts = lines.runningFold(0) { start, line -> start + line.length + 1 }
        val result = List(lines.size) { mutableListOf<RichTextSpanMark>() }
        marks.fastForEach { mark ->
            if (mark.range.isEmpty()) return@fastForEach
            var index = starts.binarySearch(mark.range.first).let { if (it < 0) -it - 2 else it }.coerceAtLeast(0)
            var isRepeated = false
            while (index < lines.size && starts[index] <= mark.range.last) {
                val first = maxOf(mark.range.first - starts[index], 0)
                val last = minOf(mark.range.last - starts[index], lines[index].length - 1)
                index++
                if (first > last) continue
                if (isRepeated && mark is RichTextSpanMark.Link && !repeats.canRepeat(mark.url)) break
                result[index - 1] += mark.withRange(first..last)
                if (mark is RichTextSpanMark.Image || mark is RichTextSpanMark.Token) break
                isRepeated = true
            }
        }
        return result
    }

    /**
     * The [text] without the spaces at its edges, and its [marks]. Markdown drops them, so they have to be gone before
     * the text is escaped: behind them can be what starts a block, and in front of them a backslash.
     */
    fun trimmed(text: String, marks: List<RichTextSpanMark>): Pair<String, List<RichTextSpanMark>> {
        val start = text.indexOfFirst { !it.isInvisible() }
        if (start < 0) return "" to emptyList()
        val end = text.indexOfLast { !it.isInvisible() }
        if (start == 0 && end == text.lastIndex) return text to marks
        return text.substring(start, end + 1) to marks.mapNotNull { mark ->
            val range = maxOf(mark.range.first, start) - start..minOf(mark.range.last, end) - start
            if (range.isEmpty()) null else mark.withRange(range)
        }
    }

    /** Markdown reads a carriage return alone as a line end. The text stays as long as it is, so that the marks still fit. */
    fun String.withoutCarriageReturns(): String = replace('\r', ' ')

    /** The lines of the formula [latex] on lines of its own. */
    fun formulaLines(latex: String): List<String> {
        val lines = latex.lines()
        // An empty line or the delimiter would end it. A reader without formulas would read a tag, an image, a link or the address of one, or take a fence in it
        // for the start of code, and the code below would be text.
        val hasSyntax = TagStart.containsMatchIn(latex) || ImageStart in latex || LinkMiddle in latex || "]:" in latex || "```" in latex || "~~~" in latex
        if (!hasSyntax && lines.none { it.isBlank() || "$$" in it }) return listOf("$$") + lines + "$$"
        val fence = fenceFor(latex)
        return listOf(fence + "math") + lines + fence
    }
}

@OptIn(ExperimentalRichTextApi::class)
private class MarkdownBlockWriter(private var blocks: List<RichTextBlock>) {

    /** What a block is in. [prefix] starts each of its lines but the first one of an item. */
    private sealed class Container(val prefix: String)

    private class Quote(val alert: RichTextAlert?) : Container("> ")

    /**
     * @property indent how many lists the item is in. There can be fewer around it here, when the document leaves out a level.
     * @property number the number of the item, or null for a bullet.
     * @property delimiter what is behind the number. Another one starts another list.
     */
    private class Item(val indent: Int, val number: Int?, val delimiter: Char, prefix: String) : Container(prefix)

    private val result = StringBuilder()
    private val containers = mutableListOf<Container>()

    fun write(): String {
        // The `<br>` of an empty paragraph is only needed between others.
        if (blocks.singleOrNull() == RichTextBlock()) return ""
        var index = 0
        while (index < blocks.size) {
            var end = groupEnd(index)
            if (!isFlat && !hasRoomFor(index, end)) {
                isFlat = true
                blocks = blocks.mapIndexed { i, block -> if (i < index) block else block.flat() }
                end = groupEnd(index)
            }
            writeGroup(start = index, end)
            index = end
        }
        return result.toString()
    }

    // Each line starts with the markers of all quotes and lists it is in. For many short lines that are deep in them,
    // that would be a thousand times the text. Past the limit the rest of the document is written without them.
    private val repeats = RepeatedAddresses(blocks.sumOf { it.text.length })
    private var isFlat = false
    private var room = 1_000_000

    private fun hasRoomFor(start: Int, end: Int): Boolean {
        val first = blocks[start]
        // A number can need more than the usual width.
        val width = minOf(first.quote?.depth ?: 0, MaxQuoteDepth) * 2 + first.depthInLists * ListIndent +
            containers.sumOf { if (it is Item) it.prefix.length - ListIndent else 0 }
        val lines = (start until end).sumOf { index ->
            val block = blocks[index]
            when (val type = block.type) {
                is RichTextBlockType.Table -> type.table.rows.size + 2
                is RichTextBlockType.Math -> type.latex.countLines()
                else -> block.text.countLines()
            }
        }
        val needed = (width - 40L) * lines
        if (needed > room) return false
        if (needed > 0) room -= needed.toInt()
        return true
    }

    private fun String.countLines(): Int = 1 + count { it == '\n' || it == '\r' }

    private fun RichTextBlock.flat(): RichTextBlock =
        copy(type = (type as? RichTextBlockType.ListItem)?.copy(indent = 0) ?: type, quote = null, listDepth = 0)

    /** Where the blocks end that are written as one: the lines of a paragraph, or of a code block. */
    private fun groupEnd(start: Int): Int {
        val first = blocks[start]
        val type = first.type
        var end = start + 1
        if (type is RichTextBlockType.CodeBlock) {
            while (end < blocks.size) {
                val next = blocks[end].type as? RichTextBlockType.CodeBlock ?: break
                if (next.isBlockStart || next.language != type.language || !blocks[end].isIn(first, first.listDepth)) break
                end++
            }
        } else if (first.isText && first.text.isNotEmptyLine()) {
            val listDepth = if (type is RichTextBlockType.ListItem) type.indent + 1 else first.listDepth
            for (index in end until blocks.size) {
                val next = blocks[index]
                if (!next.isLineBreak || next.type !is RichTextBlockType.Paragraph) break
                if (next.headingLevel != first.headingLevel || !next.isIn(first, listDepth)) break
                // Empty lines are only in the paragraph when text is below them.
                if (next.text.isNotEmptyLine()) end = index + 1
            }
        }
        return end
    }

    private val RichTextBlock.isText get() = type is RichTextBlockType.Paragraph || type is RichTextBlockType.ListItem

    /** How many items the block is in. An item is not in itself. */
    private val RichTextBlock.depthInLists get() = minOf((type as? RichTextBlockType.ListItem)?.indent ?: listDepth, MaxListDepth)

    private fun RichTextBlock.isIn(first: RichTextBlock, listDepth: Int): Boolean =
        this.listDepth == listDepth && quote?.depth == first.quote?.depth && quote?.alert == first.quote?.alert &&
            quote?.isQuoteStart != true

    /** Writes the blocks from [start] to [end], which are one paragraph, one code block, or a single block. */
    private fun writeGroup(start: Int, end: Int) {
        val group = blocks.subList(start, end)
        val block = group.first()
        val previous = blocks.getOrNull(start - 1)
        val item = block.type as? RichTextBlockType.ListItem

        val kept = keptContainers(block)
        val sibling = (containers.getOrNull(kept) as? Item)?.takeIf { item != null }
        val isBelowText = previous?.isText == true
        val isInItem = containers.any { it is Item }
        val isDirectlyBelowItem = kept == containers.size && previous?.type is RichTextBlockType.ListItem
        while (containers.size > kept) containers.removeAt(containers.lastIndex)

        val newItem = item?.let { itemBelow(it, sibling) }
        // Text goes on in the line below, unless what is there can end it.
        val canEndText = newItem != null && isBelowText && isInItem && (sibling != null || isDirectlyBelowItem) &&
            (newItem.continues(sibling) || (block.text.isNotEmptyLine() && (newItem.number ?: 1) == 1))
        val isFirstInEmptyItem = isDirectlyBelowItem && previous?.text?.isEmptyLine() == true && previous.headingLevel == 0 && !block.isTextIn(previous)
        if (result.isNotEmpty()) {
            if (!canEndText && !isFirstInEmptyItem) result.append('\n').append(prefix().trimEnd())
            result.append('\n')
        }

        openQuotes(start)
        var firstPrefix = prefix()
        if (item != null && newItem != null) {
            firstPrefix += when {
                newItem.number == null -> "- "
                else -> "${newItem.number}${newItem.delimiter} "
            }
            if (item.checked != null) firstPrefix += if (item.checked) "[x] " else "[ ] "
            containers += newItem
        }

        var lines = linesOf(group, next = blocks.getOrNull(end))
        val startsQuote = (containers.lastOrNull() as? Quote)?.alert !in KnownAlerts && containers.size > kept
        if (startsQuote && item == null && block.isText) lines = listOf(escapeAlertTitle(lines.first())) + lines.drop(1)
        lines.forEachIndexed { index, line ->
            if (index > 0) result.append('\n')
            val prefix = if (index == 0) firstPrefix else prefix()
            result.append(if (line.isEmpty()) prefix.trimEnd() else prefix + line)
        }
    }

    /** Whether the block would be read as the text of the [item] above it when that one is empty. */
    private fun RichTextBlock.isTextIn(item: RichTextBlock): Boolean =
        type is RichTextBlockType.Paragraph && quote?.depth == item.quote?.depth &&
            listDepth > (item.type as RichTextBlockType.ListItem).indent

    private fun prefix(): String = containers.joinToString("") { it.prefix }

    /** How many of the open containers the block is in. */
    private fun keptContainers(block: RichTextBlock): Int {
        val quoteDepth = block.quote?.depth ?: 0
        var quotes = 0
        containers.forEachIndexed { index, container ->
            val isAround = when (container) {
                is Item -> container.indent < block.depthInLists
                is Quote -> {
                    quotes++
                    quotes < quoteDepth || (quotes == quoteDepth && block.quote?.isQuoteStart != true && container.alert == block.quote?.alert)
                }
            }
            if (!isAround) return index
        }
        return containers.size
    }

    /** Opens the quotes that the block at [index] starts, with the title of those that are an alert. */
    private fun openQuotes(index: Int) {
        val quote = blocks[index].quote ?: return
        val open = containers.count { it is Quote }
        // More of them could be more than there are characters in the document.
        val depth = minOf(quote.depth, MaxQuoteDepth)
        for (level in open + 1..depth) {
            val alert = if (level == depth) quote.alert else alertOfQuote(level, index)
            containers += Quote(alert)
            val title = alert?.markdownTitle()
            if (title != null) result.append(prefix()).append(title).append('\n')
        }
    }

    /** The alert of a quote that starts with another quote: only a later block in it says which one. */
    private fun alertOfQuote(depth: Int, start: Int): RichTextAlert? {
        for (index in start + 1 until blocks.size) {
            val quote = blocks[index].quote ?: return null
            // The quote ends with the list item it is in.
            if (blocks[index].depthInLists < blocks[start].depthInLists) return null
            if (quote.depth <= depth) return quote.alert.takeIf { quote.depth == depth && !quote.isQuoteStart }
        }
        return null
    }

    /** @param sibling the item above it in the same place. */
    private fun itemBelow(item: RichTextBlockType.ListItem, sibling: Item?): Item {
        val indent = minOf(item.indent, MaxListDepth)
        if (!item.ordered) return Item(indent, number = null, delimiter = '-', prefix = " ".repeat(ListIndent))
        val next = sibling?.number?.plus(1)
        val number = (item.startNumber ?: next ?: 1).coerceIn(0, MaxListNumber)
        val isOtherList = next != null && number != next
        val delimiter = if (isOtherList && sibling.delimiter == '.') ')' else if (isOtherList) '.' else sibling?.takeIf { it.number != null }?.delimiter ?: '.'
        return Item(indent, number, delimiter, prefix = " ".repeat(maxOf(ListIndent, "$number. ".length)))
    }

    private fun Item.continues(sibling: Item?): Boolean =
        sibling != null && (number == null) == (sibling.number == null) && delimiter == sibling.delimiter

    private fun linesOf(group: List<RichTextBlock>, next: RichTextBlock?): List<String> {
        val block = group.first()
        return when (val type = block.type) {
            is RichTextBlockType.Table ->
                if (type.table.header.isEmpty()) emptyList() else MarkdownDocumentWriter.tableLines(type.table, repeats)
            is RichTextBlockType.Math -> MarkdownDocumentWriter.formulaLines(type.latex)
            is RichTextBlockType.Divider -> listOf("---")
            is RichTextBlockType.CodeBlock -> {
                val lines = group.flatMap { it.text.lines() }
                val fence = fenceFor(lines.joinToString("\n"))
                listOf(fence + type.language.asFenceLanguage()) + lines + fence
            }
            else -> textLines(group, next)
        }
    }

    private fun textLines(group: List<RichTextBlock>, next: RichTextBlock?): List<String> {
        val block = group.first()
        val isItem = block.type is RichTextBlockType.ListItem
        if (block.text.isEmptyLine()) {
            return when {
                block.headingLevel > 0 -> listOf("#".repeat(block.headingLevel))
                // Without the line break the text below would be the text of the item.
                isItem && next?.isTextIn(block) != true -> listOf("")
                else -> listOf("<br>")
            }
        }
        var hasMathBelow = false
        val isInOneLine = block.headingLevel > 0
        val hasCode = group.any { line -> line.spans.any { it is RichTextSpanMark.CodeSpan } }
        // A reader can skip what is above the first `<br>`, and then an HTML block starts with it.
        val firstBreak = if (isInOneLine) -1 else group.indexOfFirst { it.text.isEmptyLine() }
        val lines = group.indices.reversed().map { index ->
            val line = group[index]
            if (line.text.isEmptyLine()) return@map if (isInOneLine) "" else "<br>"
            val (text, marks) = trimmed(
                text = line.text.withoutCarriageReturns().replace('\n', ' '),
                marks = MarkdownInlineWriter.writableMarks(line.text, line.spans, isHeading = line.headingLevel > 0),
            )
            MarkdownInlineWriter.write(
                text = text,
                marks = marks,
                isHeading = line.headingLevel > 0,
                isListItem = isItem,
                readsMath = true,
                hasMathBelow = hasMathBelow,
                isBelowBreak = isInOneLine && index > 0,
                isAboveBreak = isInOneLine && index < group.lastIndex,
                hasCodeAround = hasCode,
                isInHtmlBlock = firstBreak in 0 until index,
            ).trim().also {
                hasMathBelow = hasMathBelow || '$' in line.text || line.spans.any { it is RichTextSpanMark.Math }
            }
        }.asReversed()
        return if (block.headingLevel > 0) listOf("#".repeat(block.headingLevel) + " " + lines.joinToString("<br>")) else lines
    }

    private companion object {
        // CommonMark nests below `- ` from two spaces and below `1. ` from three.
        const val ListIndent = 4

        // CommonMark reads at most nine digits.
        const val MaxListNumber = 999_999_999
        const val MaxQuoteDepth = 100

        // Import reads no more, and each line starts with the spaces of all of them.
        const val MaxListDepth = MaxSpanDepth - 1
    }
}
