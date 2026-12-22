package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An asterisk or tilde with a space on both sides is text, as in CommonMark.
 *
 * The tidy pass that moves spaces out of emphasis markers read such a marker as an opening one:
 * `2 * 3 = 6` loaded as `2 *3 = 6`, `a * b * c` made `b` italic, and the same text typed in the
 * editor was exported that way. Export now puts the edge spaces of a styled span outside its
 * markers itself, so it does not depend on the tidy pass guessing.
 */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownLoneAsteriskTest {

    private fun imported(markdown: String) = RichTextState().apply { setMarkdown(markdown) }

    private fun RichTextState.styledText(isStyled: (SpanStyle) -> Boolean): String =
        annotatedString.spanStyles
            .filter { isStyled(it.item) }
            .joinToString("") { annotatedString.text.substring(it.start, it.end) }

    private fun RichTextState.italicText() = styledText { it.fontStyle == FontStyle.Italic }

    private fun RichTextState.boldText() = styledText { it.fontWeight == FontWeight.Bold }

    @Test
    fun `an asterisk between spaces is kept where it is`() {
        val state = imported("2 * 3 = 6")

        assertEquals("2 * 3 = 6", state.annotatedString.text)
        assertEquals("", state.italicText())
    }

    @Test
    fun `two asterisks between spaces do not make the text between them italic`() {
        val state = imported("a * b * c")

        assertEquals("a * b * c", state.annotatedString.text)
        assertEquals("", state.italicText())
    }

    @Test
    fun `a double asterisk between spaces is kept where it is`() {
        val state = imported("2 ** 3 = 8")

        assertEquals("2 ** 3 = 8", state.annotatedString.text)
        assertEquals("", state.boldText())
    }

    @Test
    fun `an asterisk between spaces inside bold is kept where it is`() {
        val state = imported("**2 * 3 = 6**")

        assertEquals("2 * 3 = 6", state.annotatedString.text)
        assertEquals("2 * 3 = 6", state.boldText())
        assertEquals("", state.italicText())
    }

    @Test
    fun `a tilde between spaces is kept where it is`() {
        assertEquals("about ~ 5 km", imported("about ~ 5 km").annotatedString.text)
    }

    @Test
    fun `emphasis after an asterisk between spaces still applies`() {
        val state = imported("x * y and *z*")

        assertEquals("x * y and z", state.annotatedString.text)
        assertEquals("z", state.italicText())
    }

    @Test
    fun `a closing marker after a space still closes`() {
        val state = imported("*Hey All * there")

        assertEquals("Hey All there", state.annotatedString.text)
        assertEquals("Hey All", state.italicText())
    }

    @Test
    fun `asterisks between spaces survive the markdown round trip`() {
        val state = imported("a * b * c and 2 ** 3")

        assertEquals("a * b * c and 2 ** 3", state.toMarkdown())
        assertEquals("a * b * c and 2 ** 3", imported(state.toMarkdown()).annotatedString.text)
    }

    @Test
    fun `typed asterisks between spaces are exported where they are`() {
        val state = RichTextState().apply { setText("2 * 3 = 6 and a * b * c") }

        assertEquals("2 * 3 = 6 and a * b * c", state.toMarkdown())
    }

    @Test
    fun `a styled span between spaces with spaces at its edges keeps its style on export`() {
        val state = RichTextState(
            initialRichParagraphList = listOf(
                RichParagraph().also {
                    it.children.add(RichSpan(text = "a ", paragraph = it))
                    it.children.add(
                        RichSpan(
                            text = " b ",
                            paragraph = it,
                            spanStyle = SpanStyle(fontStyle = FontStyle.Italic),
                        )
                    )
                    it.children.add(RichSpan(text = " c", paragraph = it))
                },
            )
        )

        assertEquals("a  *b*  c", state.toMarkdown())
    }
}
