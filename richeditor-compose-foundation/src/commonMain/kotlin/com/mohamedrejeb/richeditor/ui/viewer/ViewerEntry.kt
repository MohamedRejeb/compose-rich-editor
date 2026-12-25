package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.model.DefaultOrderedListStyleType
import com.mohamedrejeb.richeditor.model.DefaultUnorderedListStyleType
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.paragraph.type.ListStyleTypeKeywords
import com.mohamedrejeb.richeditor.paragraph.type.OrderedListStyleType

/** Deeper quotes are drawn at this depth: each one takes width, and a document can hold any number. */
internal const val MaxQuoteDepth = 6

/** Deeper list items are drawn at this depth, for the same reason. */
internal const val MaxListDepth = 8

/** Roman numerals get as long as the number is large, and stop being readable before that. */
private const val MaxStyledNumber = 3999

/**
 * One block the way the viewer places it: [content] in [listDepth] list items of the quote or the
 * document around it, [gap] away from the block above it.
 */
@Immutable
internal data class ViewerEntry(
    val content: ViewerContent,
    val listDepth: Int,
    val gap: ViewerGap,
)

internal enum class ViewerGap { None, Item, Block }

/** Equal content is not drawn again, which keeps a document that grows at its end cheap. */
@OptIn(ExperimentalRichTextApi::class)
@Immutable
internal sealed interface ViewerContent {
    data class Text(val block: RichTextBlock, val marker: ListMarker?) : ViewerContent
    data class Code(val code: String, val language: String?, val isComplete: Boolean = true) : ViewerContent
    data class Table(val table: RichTextTable) : ViewerContent
    data class Math(val latex: String, val isComplete: Boolean = true) : ViewerContent
    data class Image(
        val image: RichTextSpanMark.Image,
        val linkUrl: String?,
        val textAlign: TextAlign = TextAlign.Unspecified,
        val textDirection: TextDirection = TextDirection.Unspecified,
    ) : ViewerContent
    data class Quote(val quote: RichTextQuote, val entries: List<ViewerEntry>) : ViewerContent
    data object Divider : ViewerContent
}

/** What stands before a list item: a bullet or a number, a checkbox, or a number and a checkbox. */
@Immutable
internal data class ListMarker(val label: String?, val checked: Boolean?)

/**
 * The flat blocks of [document] grouped into what is drawn as one: code blocks and quotes.
 *
 * @param isLastBlockOpen the end of the last block, code or a formula, is still to come.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun viewerEntries(document: RichTextDocument, isLastBlockOpen: Boolean = false): List<ViewerEntry> =
    ViewerEntryBuilder(document.blocks, isLastBlockOpen).build(from = 0, to = document.blocks.size, quoteDepth = 0, listBase = 0)

@OptIn(ExperimentalRichTextApi::class)
private class ViewerEntryBuilder(private val blocks: List<RichTextBlock>, private val isLastBlockOpen: Boolean) {

    private val RichTextBlock.quoteDepth: Int get() = minOf(quote?.depth ?: 0, MaxQuoteDepth)

    /** How many list items the block sits in, itself not counted. */
    private val RichTextBlock.nesting: Int
        get() = minOf((type as? RichTextBlockType.ListItem)?.indent ?: listDepth, MaxListDepth)

    /**
     * The entries of the blocks [from] until [to], which all sit in at least [quoteDepth] quotes.
     * [listBase] is the number of list items around the innermost of those quotes.
     */
    fun build(from: Int, to: Int, quoteDepth: Int, listBase: Int): List<ViewerEntry> {
        val entries = mutableListOf<ViewerEntry>()
        val numbers = ListNumbers()
        // How many list items are open, so a quote knows which of them it is in.
        var openItems = 0
        var previousIsItem = false
        var index = from
        while (index < to) {
            val block = blocks[index]
            val type = block.type
            val nesting = (block.nesting - listBase).coerceAtLeast(0)
            var next = index + 1
            var listDepth = nesting
            val content: ViewerContent? = when {
                block.quoteDepth > quoteDepth -> {
                    val group = quoteAt(index, to, quoteDepth + 1)
                    next = group.end
                    // A list that starts in the quote is not one the quote sits in.
                    listDepth = minOf(nesting, openItems)
                    ViewerContent.Quote(
                        quote = RichTextQuote(depth = quoteDepth + 1, alert = group.alert),
                        entries = build(index, next, quoteDepth + 1, listBase + listDepth),
                    )
                }
                type is RichTextBlockType.CodeBlock -> {
                    next = codeBlockEnd(index, to, quoteDepth)
                    ViewerContent.Code(
                        code = (index until next).joinToString("\n") { blocks[it].text },
                        language = type.language,
                        isComplete = !isLastBlockOpen || next < blocks.size,
                    )
                }
                type is RichTextBlockType.Table -> ViewerContent.Table(type.table)
                type is RichTextBlockType.Math -> ViewerContent.Math(type.latex, isComplete = !isLastBlockOpen || next < blocks.size)
                type is RichTextBlockType.Divider -> ViewerContent.Divider
                type is RichTextBlockType.Unknown && block.text.isEmpty() -> null
                type is RichTextBlockType.ListItem ->
                    ViewerContent.Text(block, type.marker(numbers.next(nesting, type), block.nesting))
                else -> block.imageOnItsOwn() ?: ViewerContent.Text(block, marker = null)
            }

            val isItem = content is ViewerContent.Text && content.marker != null
            openItems = if (isItem) nesting + 1 else listDepth
            if (!isItem) numbers.keepBelow(listDepth)
            if (content != null) {
                val gap = when {
                    entries.isEmpty() || block.isLineBreak -> ViewerGap.None
                    isItem && previousIsItem -> ViewerGap.Item
                    else -> ViewerGap.Block
                }
                if (isItem && block.headingLevel == 0 && '\n' in block.text) {
                    // Android puts the marker's indent on each line after a break, so those lines get
                    // a text of their own, below the text of the item. They are still copied as lines.
                    block.lines().forEachIndexed { line, part ->
                        entries +=
                            if (line == 0) ViewerEntry(ViewerContent.Text(part, (content as ViewerContent.Text).marker), listDepth, gap)
                            else ViewerEntry(ViewerContent.Text(part.copy(type = RichTextBlockType.Paragraph), marker = null), listDepth + 1, ViewerGap.None)
                    }
                } else {
                    entries += ViewerEntry(content, listDepth, gap)
                }
                previousIsItem = isItem
            }
            index = next
        }
        return entries
    }

    private class QuoteGroup(val end: Int, val alert: RichTextAlert?)

    /** The quote of depth [depth] that starts at [start]. */
    private fun quoteAt(start: Int, to: Int, depth: Int): QuoteGroup {
        var alert: RichTextAlert? = null
        var isAlertKnown = false
        var end = start
        while (end < to) {
            val block = blocks[end]
            if (block.quoteDepth < depth) break
            if (block.quoteDepth == depth) {
                // A block in a deeper quote says nothing about the kind of this one.
                if (end > start && block.quote?.isQuoteStart == true) break
                if (isAlertKnown && alert != block.quote?.alert) break
                alert = block.quote?.alert
                isAlertKnown = true
            }
            end++
        }
        return QuoteGroup(end, alert)
    }

    private fun codeBlockEnd(start: Int, to: Int, quoteDepth: Int): Int {
        var end = start + 1
        while (end < to) {
            val block = blocks[end]
            val type = block.type as? RichTextBlockType.CodeBlock ?: break
            if (type.isBlockStart || block.quoteDepth != quoteDepth || block.listDepth != blocks[start].listDepth) break
            end++
        }
        return end
    }
}

/** The number of the last item at each depth. A list goes on across blocks inside its items. */
@OptIn(ExperimentalRichTextApi::class)
private class ListNumbers {
    private val last = mutableListOf<Int>()

    fun next(depth: Int, item: RichTextBlockType.ListItem): Int {
        keepBelow(if (item.ordered) depth + 1 else depth)
        while (last.size <= depth) last += 0
        if (item.ordered) last[depth] = item.startNumber ?: (last[depth] + 1)
        return last[depth]
    }

    fun keepBelow(depth: Int) {
        while (last.size > depth) last.removeAt(last.lastIndex)
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlockType.ListItem.marker(number: Int, depth: Int): ListMarker {
    if (!ordered) {
        if (checked != null) return ListMarker(label = null, checked = checked)
        val prefixes = (ListStyleTypeKeywords.unorderedFromKeyword(listStyleType) ?: DefaultUnorderedListStyleType).prefixes
        return ListMarker(label = prefixes[depth.coerceAtMost(prefixes.lastIndex)], checked = null)
    }
    val styleType =
        if (number in 1..MaxStyledNumber) ListStyleTypeKeywords.orderedFromKeyword(listStyleType) ?: DefaultOrderedListStyleType
        else OrderedListStyleType.Decimal
    val level = depth + 1
    return ListMarker(
        label = (styleType.format(number, level) + styleType.getSuffix(level)).trim(),
        checked = checked,
    )
}

/**
 * This block split at its line breaks. A mark over several lines is on each of them. A formula stays
 * whole: a line break in LaTeX is a space.
 */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.lines(): List<RichTextBlock> {
    // The order in the document says which mark counts where two disagree, so it is kept.
    val drawn = spans.atMostAtOnce(MaxMarksAtOnce).toSet()
    val marks = spans.asReversed().distinct().asReversed().withIndex().filter { it.value in drawn }.sortedBy { it.value.range.first }
    val open = mutableListOf<IndexedValue<RichTextSpanMark>>()
    var next = 0
    var start = 0
    val whole = StringBuilder(text)
    drawn.forEach { mark ->
        if (mark is RichTextSpanMark.Math) mark.range.forEach { if (whole[it] == '\n') whole[it] = ' ' }
    }
    return whole.split('\n').map { line ->
        val end = start + line.length
        while (next < marks.size && marks[next].value.range.first < end) open += marks[next++]
        open.removeAll { it.value.range.last < start }
        val own = open.sortedBy { it.index }.mapNotNull { (_, mark) ->
            val range = maxOf(mark.range.first, start) - start..minOf(mark.range.last, end - 1) - start
            if (range.isEmpty()) null else mark.withRange(range)
        }
        start = end + 1
        copy(text = line, spans = own)
    }
}

/** The image that is all this paragraph holds, or null when there is text or another image. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.imageOnItsOwn(): ViewerContent.Image? {
    if (headingLevel != 0 || text.length != 1) return null
    val image = spans.firstNotNullOfOrNull { it as? RichTextSpanMark.Image } ?: return null
    val linkUrl = spans.firstNotNullOfOrNull { it as? RichTextSpanMark.Link }?.url
    return ViewerContent.Image(image, linkUrl, textAlign, textDirection)
}
