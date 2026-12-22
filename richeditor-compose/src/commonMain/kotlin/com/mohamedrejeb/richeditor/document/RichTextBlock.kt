package com.mohamedrejeb.richeditor.document

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * One paragraph of content. [text] is the flattened paragraph text (list prefixes excluded,
 * one U+FFFC placeholder per inline image). Styling is carried by [spans] as inclusive
 * character ranges over [text].
 *
 * A block whose content is not a paragraph of text, such as a [RichTextBlockType.Table], keeps
 * it in its [type]. Its [text] and [spans] are empty and its [headingLevel] is 0.
 *
 * [quote] is the quote the block sits in, or null outside of one. [listDepth] is the number of
 * list items the block sits in without being an item itself: 1 for the second paragraph or the
 * code block of a first-level item. It is 0 for a [RichTextBlockType.ListItem], whose own
 * `indent` says how deep it is. Numbering goes on across such a block. A quote opened inside a
 * list item is one the item itself is not part of.
 */
@ExperimentalRichTextApi
public data class RichTextBlock(
    public val text: String = "",
    public val type: RichTextBlockType = RichTextBlockType.Paragraph,
    public val spans: List<RichTextSpanMark> = emptyList(),
    public val headingLevel: Int = 0,
    public val textAlign: TextAlign = TextAlign.Unspecified,
    public val textDirection: TextDirection = TextDirection.Unspecified,
    public val lineHeight: TextUnit = TextUnit.Unspecified,
    public val textIndent: TextIndent? = null,
    public val isLineBreak: Boolean = false,
    public val quote: RichTextQuote? = null,
    public val listDepth: Int = 0,
) {
    init {
        require(headingLevel in 0..6) { "headingLevel must be in 0..6, was $headingLevel" }
        require(listDepth >= 0) { "listDepth must be >= 0, was $listDepth" }
        require(listDepth == 0 || type !is RichTextBlockType.ListItem) {
            "listDepth is for blocks inside a list item, a list item has an indent"
        }
        require(!type.holdsItsContent || (text.isEmpty() && headingLevel == 0)) {
            "This type of block has no text and no heading level of its own"
        }
        requireMarksInside(text, spans)
    }
}

@OptIn(ExperimentalRichTextApi::class)
internal fun requireMarksInside(text: String, spans: List<RichTextSpanMark>) {
    spans.forEach { mark ->
        require(!mark.range.isEmpty()) { "Span mark range must not be empty: ${mark.range}" }
        require(mark.range.first >= 0 && mark.range.last < text.length) {
            "Span mark ${mark.range} is out of bounds for text of length ${text.length}"
        }
    }
}

/** Whether the content of the block is in its type, so the block has no text. */
@OptIn(ExperimentalRichTextApi::class)
private val RichTextBlockType.holdsItsContent: Boolean
    get() = this is RichTextBlockType.Table || this is RichTextBlockType.Math || this is RichTextBlockType.Divider
