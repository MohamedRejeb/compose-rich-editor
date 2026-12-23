package com.mohamedrejeb.richeditor.document

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.paragraph.MaxWrittenQuoteDepth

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
    private val outerCounters = mutableListOf<Map<Int, Int>>()

    /**
     * Goes from a block in [previous] to one in [quote]. [openItems] is how many list items are open at the end of
     * the first one, and [nesting] how many the second one is in.
     */
    fun crossEdge(previous: RichTextQuote?, quote: RichTextQuote?, openItems: Int, nesting: Int) {
        val quoteDepth = minOf(quote?.depth ?: 0, MaxWrittenQuoteDepth)
        val previousDepth = previous?.depth ?: 0
        val isNewQuote = quote != null &&
                (previousDepth == quote.depth || previousDepth > quote.depth && quote.isQuoteStart)
        val keptDepth = if (isNewQuote) quoteDepth - 1 else quoteDepth
        if (outerCounters.size > keptDepth) {
            counters.clear()
            counters += outerCounters[keptDepth]
            while (outerCounters.size > keptDepth) outerCounters.removeAt(outerCounters.lastIndex)
        }
        if (outerCounters.size < quoteDepth) {
            counters.keys.retainAll { it <= minOf(openItems, nesting) }
            // One copy for all of them: a stored document can open many quotes in many levels, many times.
            val outer = counters.toMap()
            while (outerCounters.size < quoteDepth) outerCounters += outer
        }
    }
}
