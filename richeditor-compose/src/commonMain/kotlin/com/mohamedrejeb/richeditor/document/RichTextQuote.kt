package com.mohamedrejeb.richeditor.document

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * The quote a [RichTextBlock] sits in. Consecutive quoted blocks form one quote, so a quote can
 * hold paragraphs, lists, code and every other kind of block.
 *
 * @property depth how many quotes the block sits in, 1 for a quote that is not nested.
 * @property alert the kind of alert the quote is, or null for a plain quote.
 * @property isQuoteStart starts a new quote at this block. It is only needed to keep two quotes
 * next to each other apart: the first quoted block after anything else starts a quote by itself.
 */
@ExperimentalRichTextApi
@Immutable
public class RichTextQuote(
    public val depth: Int = 1,
    public val alert: RichTextAlert? = null,
    public val isQuoteStart: Boolean = false,
) {
    init {
        require(depth >= 1) { "depth must be >= 1, was $depth" }
    }

    override fun equals(other: Any?): Boolean =
        this === other || (
            other is RichTextQuote && depth == other.depth && alert == other.alert &&
                isQuoteStart == other.isQuoteStart
            )

    override fun hashCode(): Int = 31 * (31 * depth + alert.hashCode()) + isQuoteStart.hashCode()

    override fun toString(): String = "RichTextQuote(depth=$depth, alert=$alert, isQuoteStart=$isQuoteStart)"
}

/**
 * What an alert, a quote with a title such as "Note", is about. The kinds in the companion are
 * the ones GitHub knows, written `> [!NOTE]` in Markdown. [name] is the lowercase word.
 */
@ExperimentalRichTextApi
@Immutable
public class RichTextAlert(name: String) {
    public val name: String = name.lowercase()

    init {
        require(name.isNotBlank()) { "The name of an alert must not be blank" }
    }

    override fun equals(other: Any?): Boolean = this === other || (other is RichTextAlert && name == other.name)

    override fun hashCode(): Int = name.hashCode()

    override fun toString(): String = name

    public companion object {
        public val Note: RichTextAlert = RichTextAlert("note")
        public val Tip: RichTextAlert = RichTextAlert("tip")
        public val Important: RichTextAlert = RichTextAlert("important")
        public val Warning: RichTextAlert = RichTextAlert("warning")
        public val Caution: RichTextAlert = RichTextAlert("caution")
    }
}
