package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals

/** Enter inside a link or code took it away from the styled parts after the caret. */
class SplitInsideLinkTest {

    /** What each character is, without paragraph breaks and list markers. */
    private fun RichTextState.characters(): List<String> {
        fun charactersOf(span: RichSpan): List<String> {
            val style = when (val style = span.fullStyle) {
                is RichSpanStyle.Link -> style.url
                is RichSpanStyle.Code -> "code"
                else -> ""
            }
            val bold = span.fullSpanStyle.fontWeight == FontWeight.Bold
            return span.text.map { "$it $style $bold" } + span.children.flatMap(::charactersOf)
        }
        return richParagraphList.flatMap { paragraph -> paragraph.children.flatMap(::charactersOf) }
    }

    private fun RichSpan.textLength(): Int = text.length + children.sumOf { it.textLength() }

    private fun assertEnterKeepsStyles(html: String) {
        val before = RichTextState().setHtml(html)
        val first = before.richParagraphList.first().type.startRichSpan.text.length
        for (caret in first + 1 until before.annotatedString.text.length) {
            val state = RichTextState().setHtml(html)
            state.selection = TextRange(caret)
            state.addTextAfterSelection("\n")
            assertEquals(2, state.richParagraphList.size, "$html at $caret")
            assertEquals(before.characters(), state.characters(), "$html at $caret")
            val firstLine = state.richParagraphList.first()
            val typed = firstLine.children.sumOf { it.textLength() }
            assertEquals(caret - first, typed, "the line breaks at the caret, $html at $caret")
        }
    }

    @Test
    fun `Enter in a partly bold link keeps the link`() {
        assertEnterKeepsStyles("<p>x <a href=\"https://a.b\">a<b>bcd</b>e</a> f</p>")
        assertEnterKeepsStyles("<p><a href=\"https://a.b\">a<b>b<i>c</i>d</b><i>e</i>f</a></p>")
    }

    @Test
    fun `Enter in partly bold code keeps the code`() =
        assertEnterKeepsStyles("<p>x <code>a<b>bcd</b>e</code> f</p>")

    @Test
    fun `Enter in a link of a list item keeps the link`() =
        assertEnterKeepsStyles("<ul><li>x <a href=\"https://a.b\">a<b>bcd</b>e</a> f</li></ul>")

    @Test
    fun `Enter in a bold text with a link keeps the link`() =
        assertEnterKeepsStyles("<p><b>ab <a href=\"https://a.b\">cd</a> ef</b> g</p>")
}
