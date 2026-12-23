package com.mohamedrejeb.richeditor.document

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.paragraph.MaxWrittenQuoteDepth
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.blockNesting
import com.mohamedrejeb.richeditor.paragraph.isLineBreakLine
import com.mohamedrejeb.richeditor.paragraph.isQuoteEdge
import com.mohamedrejeb.richeditor.paragraph.openItems
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList

/**
 * The last number of each list level, kept apart for each open quote: a quote numbers its own lists, and
 * the list around it goes on after it only when the quote is in one of its items. A document leaves out the
 * numbers that follow from this, so what writes it and what reads it both count with this class.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class QuoteCounters {

    /** The numbers in the innermost open quote. */
    val counters = mutableMapOf<Int, Int>()

    /** The counters around each open quote, outermost first. */
    private val outerCounters = mutableListOf<OuterCounters>()

    private class OuterCounters(val numbers: Map<Int, Int>) {
        val maxLevel = numbers.keys.maxOrNull() ?: 0
    }

    /** The smallest nesting since the last edge. */
    private var minNesting = Int.MAX_VALUE

    /** Goes to the paragraph at [index] of [paragraphs] from the one above it, or from the start of a text. */
    fun crossEdge(paragraphs: List<RichParagraph>, index: Int, isStart: Boolean = index == 0) {
        val paragraph = paragraphs[index]
        if (isStart) {
            if (paragraph.quote != null) crossEdge(previous = null, paragraph.quote, openItems = 0, paragraph.blockNesting)
        } else if (paragraphs.isQuoteEdge(index)) {
            val previous = paragraphs[index - 1]
            crossEdge(previous.quote, paragraph.quote, previous.openItems, paragraph.blockNesting)
        }
    }

    /** Ends the lists that [paragraph] is not in, and those of the other kind on its level. */
    fun endLists(paragraph: RichParagraph) {
        val type = paragraph.type
        if (type !is ConfigurableListLevel && paragraph.isLineBreakLine) return
        endListsAroundQuotes(paragraph)
        when {
            type is UnorderedList -> counters.keys.retainAll { it < type.level }
            type is ConfigurableListLevel -> counters.keys.retainAll { it <= type.level }
            else -> counters.keys.retainAll { it <= paragraph.listDepth }
        }
    }

    /** Ends the lists around the open quotes that [paragraph], and so its quote, is not in. */
    fun endListsAroundQuotes(paragraph: RichParagraph) {
        // A quote is only in the items that all of its paragraphs are in, as in HTML.
        if (outerCounters.isNotEmpty() && paragraph.blockNesting < minNesting) {
            minNesting = paragraph.blockNesting
            var changed: OuterCounters? = null
            var replacement: OuterCounters? = null
            for (depth in outerCounters.indices) {
                val outer = outerCounters[depth]
                if (outer.maxLevel <= minNesting) continue
                // Quotes that start together share their counters.
                if (outer !== changed) {
                    changed = outer
                    replacement = OuterCounters(outer.numbers.filterKeys { it <= minNesting })
                }
                replacement?.let { outerCounters[depth] = it }
            }
        }
    }

    /**
     * Goes from a block in [previous] to one in [quote]. [openItems] is how many list items are open at the end of
     * the first one, and [nesting] how many the second one is in.
     */
    fun crossEdge(previous: RichTextQuote?, quote: RichTextQuote?, openItems: Int, nesting: Int) {
        minNesting = Int.MAX_VALUE
        val quoteDepth = minOf(quote?.depth ?: 0, MaxWrittenQuoteDepth)
        val previousDepth = previous?.depth ?: 0
        val isNewQuote = quote != null &&
                (previousDepth == quote.depth || previousDepth > quote.depth && quote.isQuoteStart)
        val keptDepth = if (isNewQuote) quoteDepth - 1 else quoteDepth
        if (outerCounters.size > keptDepth) {
            counters.clear()
            counters += outerCounters[keptDepth].numbers
            while (outerCounters.size > keptDepth) outerCounters.removeAt(outerCounters.lastIndex)
        }
        if (outerCounters.size < quoteDepth) {
            counters.keys.retainAll { it <= minOf(openItems, nesting) }
            // One copy for all of them: a stored document can open many quotes in many levels, many times.
            val outer = OuterCounters(counters.toMap())
            while (outerCounters.size < quoteDepth) outerCounters += outer
            // An item of a list around the quote cannot be in it, so one on that level starts a list of the quote.
            counters.clear()
        }
    }
}
