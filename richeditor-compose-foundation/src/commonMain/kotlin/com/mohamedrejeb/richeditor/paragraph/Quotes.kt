package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.withStart
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.ui.QuoteStyle
import com.mohamedrejeb.richeditor.ui.viewer.MaxQuoteDepth

/** Deeper quotes are written as one of this depth: a stored document can hold any number. */
internal const val MaxWrittenQuoteDepth = 100

/** Whether a quote starts, ends or changes between [previous] and this paragraph. Lists do not go on across it. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.isQuoteEdge(previous: RichParagraph): Boolean {
    val quote = quote
    val previousQuote = previous.quote
    if (quote == null || previousQuote == null) return quote !== previousQuote
    return quote.isQuoteStart || quote.depth != previousQuote.depth || quote.alert != previousQuote.alert
}

/** See [isQuoteEdge], for the paragraph at [index] and the one above it. */
internal fun List<RichParagraph>.isQuoteEdge(index: Int): Boolean {
    val previous = getOrNull(index - 1) ?: return false
    return getOrNull(index)?.isQuoteEdge(previous) == true
}

/** Whether [quote] ends above this paragraph, which is below one in it. A quote inside of it does not end it. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.isOutsideOf(quote: RichTextQuote?): Boolean {
    if (quote == null) return false
    val own = this.quote ?: return true
    return own.depth < quote.depth || own.depth == quote.depth && (own.isQuoteStart || own.alert != quote.alert)
}

/** Whether a quote starts at this paragraph, below [previous]. One that goes on after a quote inside it does not. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.startsQuote(previous: RichParagraph): Boolean {
    val quote = quote ?: return false
    return isQuoteEdge(previous) && (quote.isQuoteStart || quote.depth >= (previous.quote?.depth ?: 0))
}

/**
 * Moves these paragraphs, which are pasted into [target], into that quote. The first one becomes part
 * of a paragraph of [target], and the others keep their depth relative to it.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.joinQuote(target: RichTextQuote) {
    fun RichTextQuote?.writtenDepth() = minOf(this?.depth ?: 0, MaxWrittenQuoteDepth)
    val firstDepth = first().quote.writtenDepth()
    forEach { paragraph ->
        val quote = paragraph.quote
        val depth = target.writtenDepth() + quote.writtenDepth() - firstDepth
        paragraph.quote =
            if (quote == null || depth <= target.writtenDepth()) target.next()
            else RichTextQuote(depth, quote.alert, quote.isQuoteStart)
    }
}

/** The quote of a paragraph that goes on below one in this quote. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextQuote.next(): RichTextQuote = withStart(false)

/** One quote around a run of paragraphs. [alert] is null until a paragraph right in it tells the kind. */
@OptIn(ExperimentalRichTextApi::class)
internal class QuoteGroup {
    var alert: RichTextAlert? = null
        private set
    private var isAlertKnown = false

    /** How many list items this quote sits in, those that all of its paragraphs are in. Null until it is counted. */
    var listDepth: Int? = null

    /** Whether a paragraph right in this quote can be of kind [alert]. */
    fun accepts(alert: RichTextAlert?): Boolean {
        if (isAlertKnown) return this.alert == alert
        this.alert = alert
        isAlertKnown = true
        return true
    }
}

/**
 * The quotes around each of these paragraphs, outermost first and at most [maxDepth] of them.
 * Paragraphs in the same quotes share one list. The grouping is the one `RichTextViewer` draws.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.quoteGroups(maxDepth: Int): List<List<QuoteGroup>> {
    var open = emptyList<QuoteGroup>()
    return map { paragraph ->
        val quote = paragraph.quote
        val depth = minOf(quote?.depth ?: 0, maxDepth)
        if (quote == null) {
            open = emptyList()
        } else {
            val outer = if (open.size > depth) open.subList(0, depth).toList() else open
            val goesOn = outer.size == depth && !quote.isQuoteStart && outer.last().accepts(quote.alert)
            open = when {
                goesOn -> outer
                outer.size == depth -> outer.dropLast(1) + QuoteGroup()
                else -> outer + List(depth - outer.size) { QuoteGroup() }
            }
            if (!goesOn) open.last().accepts(quote.alert)
        }
        open
    }
}

/** The room one quote takes at the start of a line. In sp, because a paragraph has no indent in dp. */
@OptIn(ExperimentalRichTextApi::class)
internal val QuoteStyle.indent: TextUnit get() = (barWidth.value + contentPadding.value).sp

@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.quoteIndent(style: QuoteStyle): TextUnit =
    style.indent * minOf(quote?.depth ?: 0, MaxQuoteDepth)

/** This style with [indent] added at the start of each line. */
internal fun ParagraphStyle.indentedBy(indent: TextUnit): ParagraphStyle {
    if (indent.value == 0f) return this
    return copy(
        textIndent = TextIndent(
            firstLine = textIndent?.firstLine.plusIndent(indent),
            restLine = textIndent?.restLine.plusIndent(indent),
        ),
    )
}

/** An indent in em cannot be added to one in sp, and the text must not run into the bar of the quote. */
private fun TextUnit?.plusIndent(indent: TextUnit): TextUnit =
    if (this != null && isSpecified && isSp) (value + indent.value).sp else indent

/** The color of the text of a quote that is no alert. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.quoteSpanStyle(style: QuoteStyle): SpanStyle? {
    val quote = quote ?: return null
    return if (quote.alert == null && style.textColor != Color.Unspecified) SpanStyle(color = style.textColor) else null
}

/**
 * A paragraph in the rendered text and the colors of the bars before it, outermost first. A bar is moved by its
 * entry in [barIndents], the room that the list items around its quote take.
 */
internal data class RenderedQuote(
    val start: Int,
    val lastOffset: Int,
    val barColors: List<Color>,
    val barIndents: List<TextUnit> = emptyList(),
)

/** Those of these paragraphs, which are in the order of the text, that have text between two offsets. */
internal fun List<RenderedQuote>.between(start: Int, end: Int): List<RenderedQuote> {
    val first = binarySearch { if (it.lastOffset < start) -1 else 1 }.inv()
    val last = binarySearch(fromIndex = first) { if (it.start <= end) -1 else 1 }.inv()
    return subList(first, last)
}

/** The quoted ones of [paragraphs] located in [annotated], the text built from them. */
@OptIn(ExperimentalRichTextApi::class)
internal fun renderQuotes(
    paragraphs: List<RichParagraph>,
    annotated: AnnotatedString,
    style: QuoteStyle,
    itemIndent: (RichParagraph) -> TextUnit = { 0.sp },
): List<RenderedQuote> {
    val ranges = annotated.paragraphStyles
    if (ranges.size != paragraphs.size || paragraphs.none { it.quote != null }) return emptyList()
    val groups = paragraphs.quoteGroups(MaxQuoteDepth)
    groups.countListDepths(paragraphs)
    // Paragraphs in the same quotes share the list of them, so they share the colors too.
    var coloredQuotes = emptyList<QuoteGroup>()
    var barColors = emptyList<Color>()
    var barIndents = emptyList<TextUnit>()
    // The items around the current paragraph, outermost first.
    val items = mutableListOf<RichParagraph>()
    // The kind of an outer quote can come from a paragraph further down.
    return groups.mapIndexedNotNull { index, open ->
        val paragraph = paragraphs[index]
        if (!paragraph.isLineBreakLine)
            while (items.isNotEmpty() && items.last().openListDepth > paragraph.nesting) items.removeAt(items.lastIndex)
        if (open !== coloredQuotes) {
            // A quote keeps its place when an item in it begins or ends.
            barIndents = open.mapIndexed { depth, group ->
                if (coloredQuotes.getOrNull(depth) === group) barIndents[depth]
                else items.lastOrNull { (it.quote?.depth ?: 0) <= depth && it.openListDepth <= (group.listDepth ?: 0) }?.let(itemIndent) ?: 0.sp
            }
            coloredQuotes = open
            barColors = open.map { group -> group.alert?.let { style.alerts[it]?.color } ?: style.barColor }
        }
        if (paragraph.type is ConfigurableListLevel) items += paragraph
        if (open.isEmpty()) return@mapIndexedNotNull null
        val range = ranges[index]
        RenderedQuote(
            start = range.start,
            lastOffset = maxOf(range.start, range.end - 1),
            barColors = barColors,
            barIndents = barIndents,
        )
    }
}
