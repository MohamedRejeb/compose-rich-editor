package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.model.DividerSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpan

/** The text of a divider. It is not drawn, and is what plain text and a screen reader have of the line. */
internal const val DividerText = "---"

/** A divider is a paragraph with one unit of text and nothing else, see [separateDividers]. */
@OptIn(ExperimentalRichTextApi::class)
internal fun dividerParagraph(quote: RichTextQuote? = null): RichParagraph {
    val paragraph = RichParagraph(quote = quote)
    paragraph.children += RichSpan(paragraph = paragraph, text = DividerText, richSpanStyle = DividerSpanStyle)
    return paragraph
}

internal val RichParagraph.isDivider: Boolean get() = children.fastAny { it.hasDivider() }

@OptIn(ExperimentalRichTextApi::class)
private fun RichSpan.hasDivider(): Boolean =
    (richSpanStyle is DividerSpanStyle && text.isNotEmpty()) || children.fastAny { it.hasDivider() }

private fun RichSpan.textLength(): Int {
    var length = text.length
    children.fastForEach { length += it.textLength() }
    return length
}

/**
 * Gives each divider a paragraph of its own again. An edit puts text next to one when the user types beside
 * it, pastes there, or removes the line break between it and a line of text.
 *
 * @return the offsets, in the text before this call, that now have a separator behind them.
 */
internal fun MutableList<RichParagraph>.separateDividers(): List<Int> {
    if (none { it.isDivider && it.children.size > 1 }) return emptyList()

    val separators = mutableListOf<Int>()
    val separated = mutableListOf<RichParagraph>()
    var offset = 0
    fastForEach { paragraph ->
        offset += paragraph.type.startRichSpan.text.length
        if (!paragraph.isDivider) {
            separated += paragraph
            paragraph.children.fastForEach { offset += it.textLength() }
        } else {
            // The first run of text stays in this paragraph. A divider takes no list or heading from it.
            var isParagraphUsed = false
            var textRun: RichParagraph? = null
            var pieces = 0
            fun add(piece: RichParagraph) {
                if (pieces++ > 0) {
                    separators += offset
                    piece.quote = paragraph.quote?.next()
                }
                separated += piece
            }
            val children = paragraph.children.toList()
            paragraph.children.clear()
            children.fastForEach { child ->
                val length = child.textLength()
                if (child.hasDivider()) {
                    add(dividerParagraph(paragraph.quote))
                    textRun = null
                } else if (length > 0) {
                    val run = textRun ?: run {
                        val new = if (isParagraphUsed) RichParagraph(paragraphStyle = paragraph.paragraphStyle) else paragraph
                        isParagraphUsed = true
                        add(new)
                        new
                    }
                    textRun = run
                    run.children += child
                    child.paragraph = run
                    child.updateChildrenParagraph(run)
                }
                offset += length
            }
        }
        // The separator behind the paragraph.
        offset++
    }
    clear()
    addAll(separated)
    return separators
}

/** Where a selection is after [separateDividers] added a separator behind each of [separators]. */
internal fun TextRange.movedBy(separators: List<Int>): TextRange {
    fun moved(offset: Int) = offset + separators.count { it < offset }
    return TextRange(moved(start), moved(end))
}
