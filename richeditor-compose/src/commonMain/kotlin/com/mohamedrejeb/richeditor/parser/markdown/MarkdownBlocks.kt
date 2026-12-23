package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth

/** An open quote. Two quotes next to each other are two scopes. */
@OptIn(ExperimentalRichTextApi::class)
internal class QuoteScope(val parent: QuoteScope?, val alert: RichTextAlert?) {
    val depth: Int = (parent?.depth ?: 0) + 1
}

/** A list item that is open. Its first paragraph [isWritten] as the item, and the blocks after it sit in it. */
@OptIn(ExperimentalRichTextApi::class)
internal class ItemScope(
    val type: RichTextBlockType.ListItem,
    val number: Int?,
    val context: BlockContext,
    /** Where the text behind the marker can start on its line. */
    val textColumn: Int = 0,
) {
    var isWritten = false
}

/** Where a block is. [listDepth] is the number of list items around it. */
internal class BlockContext(val quote: QuoteScope? = null, val item: ItemScope? = null, val listDepth: Int = 0) {

    /**
     * Where the editor puts a line of a paragraph that starts at [column]. For Markdown a line right below the text of
     * an item goes on in it, wherever the line starts. The editor writes a paragraph below a list like that.
     *
     * @param itemAround the item that all of the Markdown is in.
     */
    fun ofLineAt(column: Int, itemAround: ItemScope?): BlockContext {
        var context = this
        while (true) {
            val item = context.item ?: return context
            if (item === itemAround || item.textColumn <= column || item.context.quote !== context.quote) return context
            context = item.context
        }
    }
}

/** The column where the text of the line at [lineStart] starts, behind the `>` of [quoteDepth] quotes. */
internal fun String.textColumn(lineStart: Int, quoteDepth: Int): Int {
    var index = lineStart
    var quotesLeft = quoteDepth
    while (index < length && (this[index] == ' ' || this[index] == '\t' || this[index] == '>' && quotesLeft-- > 0)) index++
    return columnOf(lineStart, index)
}

/** The column of [index] on the line at [lineStart]. A tab goes to the next column that is a multiple of four. */
internal fun String.columnOf(lineStart: Int, index: Int): Int {
    var column = 0
    for (i in lineStart until index) column += if (this[i] == '\t') 4 - column % 4 else 1
    return column
}

/** Collects the blocks of a document in the order they are read. */
@OptIn(ExperimentalRichTextApi::class)
internal class MarkdownBlocks(private val options: MarkdownReaderOptions) {

    /**
     * @property number the number the list item is written with.
     * @property isOpen the paragraph is empty because a line ended, so the next block takes its place.
     * @property isFromBreak a `<br>` made the paragraph.
     * @property isBelowBlock the paragraph is only there when something else than an empty line is written below code, a formula, a table or a quote.
     */
    private class Entry(
        val block: RichTextBlock,
        val quote: QuoteScope? = null,
        val number: Int? = null,
        var isOpen: Boolean = false,
        var isFromBreak: Boolean = false,
        val isBelowBlock: Boolean = false,
    ) {
        val isEmpty get() = block.type is RichTextBlockType.Paragraph && block.text.isEmpty() && block.headingLevel == 0
        val isBlankText get() = !isCode && block.text.isEmpty() && block.headingLevel == 0 && !holdsContent
        val isCode get() = block.type is RichTextBlockType.CodeBlock
        private val holdsContent
            get() = block.type !is RichTextBlockType.Paragraph && block.type !is RichTextBlockType.ListItem
    }

    private val entries = mutableListOf<Entry>()

    /** How many blocks were read. Without [MarkdownReaderOptions.keepBlankLines] each of them stays. */
    val size: Int get() = entries.size

    init {
        if (options.keepBlankLines) entries += Entry(RichTextBlock(), isOpen = true)
    }

    fun add(block: RichTextBlock, context: BlockContext) {
        val item = context.item
        if (item != null && !item.isWritten) {
            if (block.type is RichTextBlockType.Paragraph && context.quote === item.context.quote) {
                item.isWritten = true
                item.context.item?.let(::writeEmptyItem)
                put(Entry(block.copy(type = item.type, isLineBreak = false), context.quote, number = item.number))
                return
            }
            writeEmptyItem(item)
        }
        // The editor shows its source, a block that needs the empty lines around it.
        if (options.keepBlankLines && (block.type is RichTextBlockType.Math || block.type is RichTextBlockType.Table && options.keepsTables)) {
            startBlock(context)
            entries += Entry(block.inList(context.listDepth), context.quote)
            removeEmptyLinesBelowBlock(context)
            return
        }
        // Items from HTML come with their number.
        val number = (block.type as? RichTextBlockType.ListItem)?.startNumber
        put(Entry(block.inList(context.listDepth), context.quote, number))
    }

    /** Writes [lines] of code as one block. */
    fun addCode(language: String?, lines: List<String>, context: BlockContext) {
        context.item?.let(::writeEmptyItem)
        removeEmptyLinesAboveBlock()
        val isBelowCode = entries.lastOrNull()?.isCode == true
        lines.ifEmpty { listOf("") }.forEachIndexed { index, line ->
            val type = RichTextBlockType.CodeBlock(
                language = language,
                isBlockStart = index == 0 && (isBelowCode || options.keepBlankLines),
            )
            entries += Entry(RichTextBlock(text = line, type = type, listDepth = context.listDepth), context.quote)
        }
        removeEmptyLinesBelowBlock(context)
    }

    /** The empty lines above a fence are syntax. A `<br>` is content the author asked for. */
    private fun removeEmptyLinesAboveBlock() {
        if (!options.keepBlankLines) return
        // Those at the end of a quote above are lines of it.
        val quote = entries.lastOrNull()?.quote
        while (entries.lastOrNull()?.let { it.isEmpty && !it.isFromBreak && it.quote === quote } == true) entries.removeAt(entries.lastIndex)
    }

    /** And so are the ones below it. */
    private fun removeEmptyLinesBelowBlock(context: BlockContext) {
        if (options.keepBlankLines) entries += Entry(RichTextBlock(listDepth = context.listDepth), context.quote, isOpen = true, isBelowBlock = true)
    }

    /** A quote starts. The empty lines around it are needed to end what is above it and the quote. */
    fun startQuote(context: BlockContext) {
        if (options.keepsQuotes) startBlock(context)
    }

    private fun startBlock(context: BlockContext) {
        context.item?.let(::writeEmptyItem)
        removeEmptyLinesAboveBlock()
        val last = entries.lastOrNull() ?: return
        val aboveLast = entries.getOrNull(entries.lastIndex - 1)
        // A `<br>` right below a text is that empty paragraph and the line below it, which is the block here.
        if (
            last.isFromBreak && last.isOpen && aboveLast?.isEmpty == true && aboveLast.quote === last.quote &&
            !aboveLast.isOpen && !aboveLast.isFromBreak
        ) {
            entries.removeAt(entries.lastIndex)
            aboveLast.isFromBreak = true
        }
        // What is above the block is not replaced by it.
        last.isOpen = false
    }

    fun endQuote(context: BlockContext) {
        if (options.keepsQuotes) removeEmptyLinesBelowBlock(context)
    }

    /** Writes the item, and those around it, when nothing in them was written yet. */
    fun writeEmptyItem(item: ItemScope) {
        val items = generateSequence(item) { it.context.item }.takeWhile { !it.isWritten }.toList()
        items.asReversed().forEach {
            it.isWritten = true
            put(Entry(RichTextBlock(type = it.type), it.context.quote, number = it.number))
        }
    }

    fun endsWithItem(): Boolean = entries.lastOrNull()?.block?.type is RichTextBlockType.ListItem

    /** A line ends in or below a block. [endsItem] says that the line is the last one of a list item. */
    fun endLine(context: BlockContext, endsItem: Boolean = false) {
        if (!options.keepBlankLines) return
        val last = entries.lastOrNull()
        val beforeLast = entries.getOrNull(entries.lastIndex - 1)
        // More empty lines in a row are one.
        if (endsItem || last?.isBlankText != true || beforeLast?.isBlankText == false || last.isFromBreak) {
            entries += Entry(RichTextBlock(listDepth = context.listDepth), context.quote, isOpen = true)
        }
    }

    /** A `<br>` on a line of its own, in [quote] when HTML has it there. */
    fun addEmptyParagraph(context: BlockContext, quote: RichTextQuote? = null) {
        if (!options.keepBlankLines) {
            add(RichTextBlock(quote = quote), context)
            return
        }
        val item = context.item
        if (item != null && !item.isWritten) {
            // Export writes an empty item like this below another empty paragraph.
            writeEmptyItem(item)
            return
        }
        val last = entries.lastOrNull()
        if (last != null && last.isOpen && !last.isFromBreak && entries.getOrNull(entries.lastIndex - 1)?.isBlankText == true) {
            // More than one empty line above it. They can be in an item or a quote that has ended.
            entries.removeAt(entries.lastIndex)
            entries += Entry(RichTextBlock(quote = quote, listDepth = context.listDepth), context.quote, isOpen = true, isFromBreak = true)
            return
        }
        last?.isOpen = false
        entries += Entry(RichTextBlock(quote = quote, listDepth = context.listDepth), context.quote, isOpen = true, isFromBreak = true)
    }

    private fun put(entry: Entry) {
        val open = entries.lastOrNull()?.takeIf { it.isOpen }
        if (open == null) {
            entries += entry
        } else {
            entries[entries.lastIndex] =
                Entry(entry.block, entry.quote, entry.number, isFromBreak = open.isFromBreak)
        }
    }

    private fun RichTextBlock.inList(depth: Int): RichTextBlock {
        val type = type
        return when {
            depth == 0 -> this
            type is RichTextBlockType.ListItem -> copy(type = type.copy(indent = minOf(type.indent + depth, MaxSpanDepth - 1)))
            else -> copy(listDepth = minOf(listDepth + depth, MaxSpanDepth))
        }
    }

    fun toBlocks(): List<RichTextBlock> {
        if (options.keepBlankLines) removeUnusedParagraphs()
        val numbers = ListNumbers()
        var previousQuote: QuoteScope? = null
        return entries.map { entry ->
            val block = entry.block
            if (entry.quote !== previousQuote) numbers.crossQuoteEdge()
            val type = block.type
            val numbered = when {
                type is RichTextBlockType.ListItem ->
                    if (type.ordered) type.copy(startNumber = numbers.startOf(type, entry.number)) else type.also(numbers::skip)
                else -> type.also { numbers.endAt(block.listDepth) }
            }
            val quote = entry.quote?.let { scope ->
                RichTextQuote(depth = scope.depth, alert = scope.alert, isQuoteStart = scope.startsBelow(previousQuote))
            }
            previousQuote = entry.quote
            block.copy(type = numbered, quote = quote ?: block.quote)
        }
    }

    /** Whether a reader would take this quote as a part of the [previous] one. */
    private fun QuoteScope.startsBelow(previous: QuoteScope?): Boolean {
        var other = previous
        while (other != null && other.depth > depth) other = other.parent
        return other != null && other.depth == depth && other !== this
    }

    private fun removeUnusedParagraphs() {
        // Empty lines between two <br> are not visible.
        val unused = mutableSetOf<Int>()
        var lastText = -1
        var lastBreak = -1
        entries.forEachIndexed { index, entry ->
            if (entry.isFromBreak && lastText < lastBreak) unused += lastBreak + 1 until index
            // An empty item has a marker, and a quote its bar.
            if (!entry.isBlankText || entry.block.type is RichTextBlockType.ListItem || entry.quote != null) lastText = index
            if (entry.isFromBreak) lastBreak = index
        }
        var index = 0
        entries.removeAll { entry -> index++ in unused || (entry.isBelowBlock && entry.isBlankText && !entry.isFromBreak) }
    }

    /** Which number a list item has when nothing says another one. */
    private class ListNumbers {
        private val last = mutableListOf<Int>()

        /** The levels that had an item since the last edge of a quote. */
        private val levelsSinceEdge = mutableSetOf<Int>()

        /** A list starts again at the edges of a quote, or goes on around it, so the next number has to be written. */
        fun crossQuoteEdge() = levelsSinceEdge.clear()

        /** The start number of an item written with [number], or null when it has that number anyway. */
        fun startOf(item: RichTextBlockType.ListItem, number: Int?): Int? {
            endAt(item.indent + 1)
            while (last.size <= item.indent) last += 0
            val next = last[item.indent] + 1
            last[item.indent] = number ?: next
            val isFirstSinceEdge = levelsSinceEdge.add(item.indent)
            return number?.takeIf { it != next || isFirstSinceEdge && it != 1 }
        }

        fun skip(item: RichTextBlockType.ListItem) = endAt(item.indent)

        /** A block that sits in [depth] items ends the lists that are deeper. */
        fun endAt(depth: Int) {
            while (last.size > depth) last.removeAt(last.lastIndex)
        }
    }
}
