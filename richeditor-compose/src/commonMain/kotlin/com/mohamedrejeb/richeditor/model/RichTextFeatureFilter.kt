package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.TextUnit
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.toTextBlocks
import com.mohamedrejeb.richeditor.document.withStart
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList

/**
 * The content of this document that [features] allows. Marks and block attributes of a
 * disallowed feature are dropped and their text kept, except images, whose placeholder
 * character goes with them; a block emptied that way is dropped too. Returns this instance
 * when [features] allows everything.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextDocument.restrictedTo(features: Set<RichTextFeature>): RichTextDocument {
    if (features.containsAll(RichTextFeature.entries)) return this
    val blocks = if (RichTextFeature.Quote in features) blocks else blocks.withNumbersBelowQuoteEdges()
    val restricted = mutableListOf<RichTextBlock>()
    // What the blocks removed since the last kept one stood between.
    var separatesCode = false
    var separatesQuotes = false
    blocks.forEach { block ->
        val kept = block.restrictedTo(features)
        if (kept.isEmpty()) {
            if ((block.type as? RichTextBlockType.CodeBlock)?.isBlockStart != false) separatesCode = true
            if (block.quote?.isQuoteStart != false) separatesQuotes = true
            return@forEach
        }
        restricted += kept.first().separatedFrom(restricted.lastOrNull(), code = separatesCode, quotes = separatesQuotes)
        restricted += kept.drop(1)
        separatesCode = false
        separatesQuotes = false
    }
    return if (restricted.isEmpty()) RichTextDocument.empty() else RichTextDocument(restricted)
}

/**
 * These blocks with the numbers that follow from where a quote starts or ends, so that a list keeps them without the
 * quotes.
 */
@OptIn(ExperimentalRichTextApi::class)
private fun List<RichTextBlock>.withNumbersBelowQuoteEdges(): List<RichTextBlock> {
    if (none { it.quote != null }) return this
    val numbers = RichTextDocumentDecoder.decode(RichTextDocument(this)).mapNotNull { (it.type as? OrderedList)?.number }
    var numberIndex = 0
    val levels = mutableSetOf<Int>()
    // The levels that had an item since the last edge, or null above the first one.
    var levelsSinceEdge: MutableSet<Int>? = null
    return mapIndexed { index, block ->
        val quote = block.quote
        if (quote != getOrNull(index - 1)?.quote || quote?.isQuoteStart == true) levelsSinceEdge = mutableSetOf()
        val type = block.type
        if (type !is RichTextBlockType.ListItem || !type.ordered) return@mapIndexed block
        val number = numbers[numberIndex++]
        val isFirstOfLevel = levels.add(type.indent)
        val isFirstSinceEdge = levelsSinceEdge?.add(type.indent) == true
        if (isFirstSinceEdge && !(isFirstOfLevel && number == 1)) block.copy(type = type.copy(startNumber = number)) else block
    }
}

/** This block marked as a new code block or quote where it would otherwise join the one of [previous]. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.separatedFrom(previous: RichTextBlock?, code: Boolean, quotes: Boolean): RichTextBlock {
    val type = type
    val startsCode = code && type is RichTextBlockType.CodeBlock && previous?.type is RichTextBlockType.CodeBlock
    val startsQuote = quotes && previous?.quote != null
    return copy(
        type = if (startsCode) type.copy(isBlockStart = true) else type,
        quote = if (startsQuote) quote?.withStart(true) else quote,
    )
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.restrictedTo(features: Set<RichTextFeature>): List<RichTextBlock> = when (val type = type) {
    is RichTextBlockType.Divider if RichTextFeature.Divider !in features -> emptyList()
    is RichTextBlockType.Table if RichTextFeature.Table !in features -> textBlocksRestrictedTo(features)
    is RichTextBlockType.Table -> listOfNotNull(withRestrictedCells(features).withAllowedStyling(features))
    is RichTextBlockType.Math if RichTextFeature.Math !in features -> textBlocksRestrictedTo(features)
    else -> listOfNotNull(withAllowedStyling(features))
}

/** The text of this block that is left. Its first paragraph starts the quote when the block did. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.textBlocksRestrictedTo(features: Set<RichTextFeature>): List<RichTextBlock> =
    withRestrictedCells(features).toTextBlocks()
        .zip(toTextBlocks()) { kept, original ->
            // A row that held only images goes, like a paragraph that held only an image.
            kept.takeUnless { it.text.isEmpty() && original.text.isNotEmpty() }?.withAllowedStyling(features)
        }
        .filterNotNull()
        .mapIndexed { index, block ->
            if (index == 0 && quote?.isQuoteStart == true) block.copy(quote = block.quote?.withStart(true)) else block
        }

/** This block with the marks and images [features] allows in the cells of its table, when it has one. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.withRestrictedCells(features: Set<RichTextFeature>): RichTextBlock {
    val table = (type as? RichTextBlockType.Table)?.table ?: return this
    return copy(type = RichTextBlockType.Table(table.restrictedTo(features)))
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextTable.restrictedTo(features: Set<RichTextFeature>): RichTextTable {
    fun RichTextTableCell.restricted(): RichTextTableCell {
        if (text.isEmpty()) return this
        val block = RichTextBlock(text = text, spans = spans).withAllowedStyling(features)
        return RichTextTableCell(text = block?.text.orEmpty(), spans = block?.spans.orEmpty())
    }
    return RichTextTable(
        header = header.map { it.restricted() },
        rows = rows.map { row -> row.map { it.restricted() } },
        columnAlignments = columnAlignments,
    )
}

/** This block with the marks and block attributes [features] allows, or null when only images were in it. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.withAllowedStyling(features: Set<RichTextFeature>): RichTextBlock? {
    val block = if (RichTextFeature.Image in features) this else withoutImages() ?: return null
    val allowsLists = RichTextFeature.OrderedList in features || RichTextFeature.UnorderedList in features
    return block.copy(
        type = block.type.restrictedTo(features),
        spans = block.spans.filter { it.feature()?.let(features::contains) == true },
        headingLevel = if (RichTextFeature.Heading in features) block.headingLevel else 0,
        textAlign = if (RichTextFeature.ParagraphStyle in features) block.textAlign else TextAlign.Unspecified,
        textDirection = if (RichTextFeature.ParagraphStyle in features) block.textDirection else TextDirection.Unspecified,
        lineHeight = if (RichTextFeature.ParagraphStyle in features) block.lineHeight else TextUnit.Unspecified,
        textIndent = if (RichTextFeature.ParagraphStyle in features) block.textIndent else null,
        quote = if (RichTextFeature.Quote in features) block.quote else null,
        listDepth = if (allowsLists) block.listDepth else 0,
    )
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlockType.restrictedTo(features: Set<RichTextFeature>): RichTextBlockType {
    val feature = when (this) {
        is RichTextBlockType.ListItem -> if (ordered) RichTextFeature.OrderedList else RichTextFeature.UnorderedList
        is RichTextBlockType.CodeBlock -> RichTextFeature.CodeBlock
        // The rest is plain text, or was handled as a whole block.
        else -> return this
    }
    return when {
        feature !in features -> RichTextBlockType.Paragraph
        this is RichTextBlockType.ListItem && checked != null && RichTextFeature.TaskList !in features -> copy(checked = null)
        else -> this
    }
}

/**
 * This block without its image marks and their placeholder characters, the other marks
 * shifted over the removed characters, or null when no text remains.
 */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.withoutImages(): RichTextBlock? {
    val images = spans.filterIsInstance<RichTextSpanMark.Image>()
    if (images.isEmpty()) return this

    val kept = BooleanArray(text.length) { true }
    images.forEach { image -> image.range.forEach { kept[it] = false } }
    val newText = text.filterIndexed { index, _ -> kept[index] }
    if (newText.isEmpty()) return null

    // keptBefore[i] is the number of kept characters before index i, i.e. the new index of
    // the first kept character at or after i.
    val keptBefore = IntArray(text.length + 1)
    for (i in text.indices) keptBefore[i + 1] = keptBefore[i] + if (kept[i]) 1 else 0

    val shifted = spans.filter { it !is RichTextSpanMark.Image }.mapNotNull { mark ->
        val first = keptBefore[mark.range.first]
        val lastExclusive = keptBefore[mark.range.last + 1]
        if (lastExclusive <= first) null else mark.withRange(first until lastExclusive)
    }
    return copy(text = newText, spans = shifted)
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextSpanMark.feature(): RichTextFeature? = when (this) {
    is RichTextSpanMark.Bold -> RichTextFeature.Bold
    is RichTextSpanMark.Italic -> RichTextFeature.Italic
    is RichTextSpanMark.Underline -> RichTextFeature.Underline
    is RichTextSpanMark.Strikethrough -> RichTextFeature.Strikethrough
    is RichTextSpanMark.CodeSpan -> RichTextFeature.CodeSpan
    is RichTextSpanMark.Link -> RichTextFeature.Link
    is RichTextSpanMark.TextColor -> RichTextFeature.TextColor
    is RichTextSpanMark.Highlight -> RichTextFeature.Highlight
    is RichTextSpanMark.FontSize -> RichTextFeature.FontSize
    is RichTextSpanMark.FontWeight -> RichTextFeature.FontWeight
    is RichTextSpanMark.LetterSpacing -> RichTextFeature.LetterSpacing
    is RichTextSpanMark.BaselineShift -> RichTextFeature.BaselineShift
    is RichTextSpanMark.Shadow -> RichTextFeature.Shadow
    is RichTextSpanMark.Image -> RichTextFeature.Image
    is RichTextSpanMark.Token -> RichTextFeature.Token
    is RichTextSpanMark.Math -> RichTextFeature.Math
    is RichTextSpanMark.Custom -> RichTextFeature.CustomSpanStyle
    is RichTextSpanMark.Unknown -> null
}

@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextSpanMark.withRange(range: IntRange): RichTextSpanMark = when (this) {
    is RichTextSpanMark.Bold -> copy(range = range)
    is RichTextSpanMark.Italic -> copy(range = range)
    is RichTextSpanMark.Underline -> copy(range = range)
    is RichTextSpanMark.Strikethrough -> copy(range = range)
    is RichTextSpanMark.CodeSpan -> copy(range = range)
    is RichTextSpanMark.Link -> copy(range = range)
    is RichTextSpanMark.TextColor -> copy(range = range)
    is RichTextSpanMark.Highlight -> copy(range = range)
    is RichTextSpanMark.FontSize -> copy(range = range)
    is RichTextSpanMark.FontWeight -> copy(range = range)
    is RichTextSpanMark.LetterSpacing -> copy(range = range)
    is RichTextSpanMark.BaselineShift -> copy(range = range)
    is RichTextSpanMark.Shadow -> copy(range = range)
    is RichTextSpanMark.Image -> copy(range = range)
    is RichTextSpanMark.Token -> copy(range = range)
    is RichTextSpanMark.Math -> RichTextSpanMark.Math(range)
    is RichTextSpanMark.Custom -> copy(range = range)
    is RichTextSpanMark.Unknown -> copy(range = range)
}
