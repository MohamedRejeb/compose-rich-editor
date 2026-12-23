package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel

/** How many list items a paragraph below this one can be in. */
internal val RichParagraph.openListDepth: Int
    get() = (type as? ConfigurableListLevel)?.level ?: listDepth

/** How many list items this paragraph is in. An item is in those around it and not in itself. */
internal val RichParagraph.nesting: Int
    get() = (type as? ConfigurableListLevel)?.let { it.level - 1 } ?: listDepth

/** A line that a `<br>` put below another one. It belongs to the paragraph above, also when that is a list item. */
internal val RichParagraph.isLineBreakLine: Boolean
    get() = isFromLineBreak && type !is ConfigurableListLevel && isNotEmpty()

/** The [RichParagraph.listDepth] this paragraph has as a block. A line below a `<br>` in an item becomes a block of that item. */
internal val RichParagraph.depthInItem: Int
    get() = if (listDepth == 0 && isLineBreakLine) listItem?.openListDepth ?: 0 else listDepth

/**
 * Takes the blocks out of the list items that are not above them any more, and tells each block which item it is
 * in. Every edit can remove or move an item, so this runs before the text is built.
 */
internal fun List<RichParagraph>.updateListItemBlocks() {
    // The items around the current paragraph, outermost first.
    val items = mutableListOf<RichParagraph>()
    var hasBlocks = false
    fastForEach { if (it.listDepth > 0 || it.isFromLineBreak || it.listItem != null) hasBlocks = true }
    if (!hasBlocks) return

    val quoteGroups = if (fastAny { it.quote != null }) quoteGroups(MaxWrittenQuoteDepth) else null
    // The quotes around each of the items.
    val itemQuotes = mutableListOf<List<QuoteGroup>>()
    var isItemAbove = false
    fastForEachIndexed { index, paragraph ->
        val type = paragraph.type
        val quotes = quoteGroups?.get(index).orEmpty()
        // The end of a quote ends the items in it.
        while (itemQuotes.isNotEmpty() && itemQuotes.last().let { it !== quotes && it.lastOrNull() !== quotes.getOrNull(it.lastIndex) }) {
            itemQuotes.removeAt(itemQuotes.lastIndex)
            items.removeAt(items.lastIndex)
        }
        if (type is ConfigurableListLevel) {
            paragraph.listDepth = 0
            paragraph.listItem = null
            while (items.isNotEmpty() && items.last().openListDepth >= type.level) {
                items.removeAt(items.lastIndex)
                itemQuotes.removeAt(itemQuotes.lastIndex)
            }
            items += paragraph
            itemQuotes += quotes
            isItemAbove = true
            return@fastForEachIndexed
        }
        val isLineBreakLine = paragraph.isLineBreakLine
        if (isLineBreakLine && isItemAbove && items.isNotEmpty()) {
            // It is part of the item, which it stays in when it stops being such a line.
            paragraph.listDepth = 0
            paragraph.listItem = items.last()
            return@fastForEachIndexed
        }
        isItemAbove = false
        if (paragraph.listDepth == 0 && paragraph.listItem != null && paragraph.listItem === items.lastOrNull())
            paragraph.listDepth = items.last().openListDepth
        if (!isLineBreakLine)
            while (items.isNotEmpty() && items.last().openListDepth > paragraph.listDepth) {
                items.removeAt(items.lastIndex)
                itemQuotes.removeAt(itemQuotes.lastIndex)
            }
        paragraph.listItem = items.lastOrNull()
        paragraph.listDepth = items.lastOrNull()?.openListDepth ?: 0
    }
}

/** The room the list items around this paragraph take at the start of its lines, so it is below the text of its item. */
internal fun RichParagraph.listIndent(config: RichTextConfig): TextUnit {
    if (listDepth == 0) return 0.sp
    return listItem?.itemTextIndent(config) ?: 0.sp
}

/** Where the text of this item starts, below its marker. */
internal fun RichParagraph.itemTextIndent(config: RichTextConfig): TextUnit {
    val style: ParagraphStyle = type.getStyle(config)
    return style.textIndent?.restLine?.takeIf { it.isSpecified && it.isSp } ?: 0.sp
}

/** The item this block is in, or null when that is outside of the quote around the block. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.itemInSameQuote(): RichParagraph? =
    listItem?.takeIf { listDepth > 0 && it.quote?.depth == quote?.depth }

/** Moves these paragraphs, which are pasted into [target], into the items [target] is a block of. */
internal fun List<RichParagraph>.joinListItemsOf(target: RichParagraph) {
    if (target.listDepth == 0) return
    fastForEach { paragraph ->
        val type = paragraph.type
        if (type is ConfigurableListLevel) type.level += target.listDepth else paragraph.listDepth += target.listDepth
    }
}
