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
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter.withoutCarriageReturns
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth

/** Writes a document as Markdown that [MarkdownDocumentReader] reads as the same document. */
@OptIn(ExperimentalRichTextApi::class)
internal object MarkdownDocumentWriter {

    fun write(document: RichTextDocument): String = MarkdownBlockWriter(document.blocks).write()

    /** The lines of [table]. A line break in a cell is written as `<br>`, because a row is one line. */
    fun tableLines(table: RichTextTable): List<String> {
        val alignments = table.columnAlignments.map { alignment ->
            when (alignment) {
                TextAlign.Start, TextAlign.Left -> ":---"
                TextAlign.Center -> ":---:"
                TextAlign.End, TextAlign.Right -> "---:"
                else -> "---"
            }
        }
        val header = table.header.map(::cell)
        return (listOf(header, alignments) + table.rows.map { it.map(::cell) })
            .map { cells -> cells.joinToString(separator = " | ", prefix = "| ", postfix = " |") }
    }

    private fun cell(cell: RichTextTableCell): String {
        val lines = cell.text.withoutCarriageReturns().split('\n')
        // Before they are split, or a mark for every line on every line would be too many.
        val marks = marksByLine(lines, MarkdownInlineWriter.writableMarks(cell.spans))
        val lastTagEnd = cell.text.lastIndexOf('>')
        val lastMath = maxOf(cell.text.lastIndexOf('$'), cell.spans.maxOfOrNull { if (it is RichTextSpanMark.Math) it.range.last else -1 } ?: -1)
        var start = 0
        return lines.mapIndexed { index, line ->
            val markdown = MarkdownInlineWriter.write(
                text = line,
                marks = marks[index],
                startsLine = false,
                isBelowBreak = index > 0,
                isAboveBreak = index < lines.lastIndex,
                hasTagEndBelow = lastTagEnd >= start + line.length,
                readsMath = true,
                hasMathBelow = lastMath >= start + line.length,
            )
            start += line.length + 1
            // A bar ends the cell, also in code and in a formula.
            markdown.trim().replace("|", "\\|")
        }.joinToString("<br>")
    }

    /** The part of each of [marks] that is in each of [lines]. */
    private fun marksByLine(lines: List<String>, marks: List<RichTextSpanMark>): List<List<RichTextSpanMark>> {
        if (lines.size == 1) return listOf(marks)
        val starts = lines.runningFold(0) { start, line -> start + line.length + 1 }
        val result = List(lines.size) { mutableListOf<RichTextSpanMark>() }
        marks.fastForEach { mark ->
            if (mark.range.isEmpty()) return@fastForEach
            var index = starts.binarySearch(mark.range.first).let { if (it < 0) -it - 2 else it }.coerceAtLeast(0)
            while (index < lines.size && starts[index] <= mark.range.last) {
                val first = maxOf(mark.range.first - starts[index], 0)
                val last = minOf(mark.range.last - starts[index], lines[index].length - 1)
                if (first <= last) result[index] += mark.withRange(first..last)
                index++
            }
        }
        return result
    }

    /** Markdown reads a carriage return alone as a line end. The text stays as long as it is, so that the marks still fit. */
    fun String.withoutCarriageReturns(): String = replace('\r', ' ')

    /** The lines of the formula [latex] on lines of its own. */
    fun formulaLines(latex: String): List<String> {
        val lines = latex.lines()
        // An empty line or the delimiter would end it, and a reader without formulas would read a tag.
        val hasTag = TagStart.containsMatchIn(latex) && ('>' in latex || lines.any { it.trimStart().startsWith('<') })
        if (!hasTag && lines.none { it.isBlank() || "$$" in it }) return listOf("$$") + lines + "$$"
        val fence = fenceFor(latex)
        return listOf(fence + "math") + lines + fence
    }
}

@OptIn(ExperimentalRichTextApi::class)
private class MarkdownBlockWriter(private val blocks: List<RichTextBlock>) {

    /** What a block is in. [prefix] starts each of its lines but the first one of an item. */
    private sealed class Container(val prefix: String)

    private class Quote(val alert: RichTextAlert?) : Container("> ")

    /**
     * @property number the number of the item, or null for a bullet.
     * @property delimiter what is behind the number. Another one starts another list.
     */
    private class Item(val number: Int?, val delimiter: Char, prefix: String) : Container(prefix)

    private val result = StringBuilder()
    private val containers = mutableListOf<Container>()

    fun write(): String {
        // The `<br>` of an empty paragraph is only needed between others.
        if (blocks.singleOrNull() == RichTextBlock()) return ""
        var index = 0
        while (index < blocks.size) {
            val end = groupEnd(index)
            writeGroup(start = index, end)
            index = end
        }
        return result.toString()
    }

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
        } else if (first.isText && first.text.isNotBlank()) {
            val listDepth = if (type is RichTextBlockType.ListItem) type.indent + 1 else first.listDepth
            while (end < blocks.size) {
                val next = blocks[end]
                if (!next.isLineBreak || next.type !is RichTextBlockType.Paragraph || next.text.isBlank()) break
                if (next.headingLevel != first.headingLevel || !next.isIn(first, listDepth)) break
                end++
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
            (newItem.continues(sibling) || (block.text.isNotBlank() && (newItem.number ?: 1) == 1))
        val isFirstInEmptyItem = isDirectlyBelowItem && previous?.text?.isBlank() == true && previous.headingLevel == 0 && !block.isTextIn(previous)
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
        // Text such as `[!NOTE]` at the start of a quote would make it an alert.
        val startsQuote = (containers.lastOrNull() as? Quote)?.alert !in KnownAlerts && containers.size > kept
        if (startsQuote && item == null && block.isText && AlertTitle.matches(lines.first())) lines = listOf("\\" + lines.first()) + lines.drop(1)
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
        var items = 0
        var quotes = 0
        containers.forEachIndexed { index, container ->
            val isAround = when (container) {
                is Item -> items++ < block.depthInLists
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
            if (alert != null && alert in KnownAlerts) result.append(prefix()).append("[!").append(alert.toString().uppercase()).append("]\n")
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
        if (!item.ordered) return Item(number = null, delimiter = '-', prefix = " ".repeat(ListIndent))
        val next = sibling?.number?.plus(1)
        val number = (item.startNumber ?: next ?: 1).coerceIn(0, MaxListNumber)
        val isOtherList = next != null && number != next
        val delimiter = if (isOtherList && sibling.delimiter == '.') ')' else if (isOtherList) '.' else sibling?.takeIf { it.number != null }?.delimiter ?: '.'
        return Item(number, delimiter, prefix = " ".repeat(maxOf(ListIndent, "$number. ".length)))
    }

    private fun Item.continues(sibling: Item?): Boolean =
        sibling != null && (number == null) == (sibling.number == null) && delimiter == sibling.delimiter

    private fun linesOf(group: List<RichTextBlock>, next: RichTextBlock?): List<String> {
        val block = group.first()
        return when (val type = block.type) {
            is RichTextBlockType.Table ->
                if (type.table.header.isEmpty()) emptyList() else MarkdownDocumentWriter.tableLines(type.table)
            is RichTextBlockType.Math -> MarkdownDocumentWriter.formulaLines(type.latex)
            is RichTextBlockType.Divider -> listOf("---")
            is RichTextBlockType.CodeBlock -> {
                val lines = group.flatMap { it.text.lines() }
                val fence = fenceFor(lines.joinToString("\n"))
                // A document can have any text here, and a line end or a backtick would end the first line or the fence.
                val language = type.language.orEmpty().takeWhile { it != '\n' && it != '\r' && it != '`' }
                listOf(fence + language) + lines + fence
            }
            else -> textLines(group, next)
        }
    }

    private fun textLines(group: List<RichTextBlock>, next: RichTextBlock?): List<String> {
        val block = group.first()
        val isItem = block.type is RichTextBlockType.ListItem
        if (block.text.isBlank()) {
            return when {
                block.headingLevel > 0 -> listOf("#".repeat(block.headingLevel))
                // Without the line break the text below would be the text of the item.
                isItem && next?.isTextIn(block) != true -> listOf("")
                else -> listOf("<br>")
            }
        }
        var hasMathBelow = false
        var hasTagEndBelow = false
        val isInOneLine = block.headingLevel > 0
        val lines = group.asReversed().map { line ->
            MarkdownInlineWriter.write(
                text = line.text.withoutCarriageReturns().replace('\n', ' '),
                marks = MarkdownInlineWriter.writableMarks(line.spans),
                isHeading = line.headingLevel > 0,
                isListItem = isItem,
                hasTagEndBelow = hasTagEndBelow,
                readsMath = true,
                hasMathBelow = hasMathBelow,
                isBelowBreak = isInOneLine && line !== group.first(),
                isAboveBreak = isInOneLine && line !== group.last(),
            ).trim().also {
                hasMathBelow = hasMathBelow || '$' in line.text || line.spans.any { it is RichTextSpanMark.Math }
                hasTagEndBelow = hasTagEndBelow || '>' in line.text
            }
        }.asReversed()
        return if (block.headingLevel > 0) listOf("#".repeat(block.headingLevel) + " " + lines.joinToString("<br>")) else lines
    }

    private companion object {
        // Every other reader shows the title of another one as text.
        val KnownAlerts = setOf(RichTextAlert.Note, RichTextAlert.Tip, RichTextAlert.Important, RichTextAlert.Warning, RichTextAlert.Caution)
        val AlertTitle = Regex("\\[![A-Za-z]+\\](?!\\().*")

        // CommonMark nests below `- ` from two spaces and below `1. ` from three.
        const val ListIndent = 4

        // CommonMark reads at most nine digits.
        const val MaxListNumber = 999_999_999
        const val MaxQuoteDepth = 100

        // Import reads no more, and each line starts with the spaces of all of them.
        const val MaxListDepth = MaxSpanDepth - 1
    }
}
