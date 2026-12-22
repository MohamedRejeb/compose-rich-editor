package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An underline is visible on spaces. Export moved the spaces at the edges of underlined text out of
 * `<u>`, as `**` needs, and so the underline on them was lost.
 */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownUnderlinedSpacesTest {

    private val underline = SpanStyle(textDecoration = TextDecoration.Underline)
    private val bold = SpanStyle(fontWeight = FontWeight.Bold)

    private fun state(vararg spans: Pair<String, SpanStyle>) = RichTextState(
        initialRichParagraphList = listOf(
            RichParagraph().also { paragraph ->
                spans.forEach { (text, style) ->
                    paragraph.children.add(RichSpan(text = text, paragraph = paragraph, spanStyle = style))
                }
            }
        )
    )

    /** The styled text, with spaces shown as dots. */
    private fun RichTextState.styled(isStyled: (SpanStyle) -> Boolean): String {
        val styled = BooleanArray(annotatedString.text.length)
        annotatedString.spanStyles.filter { isStyled(it.item) }.forEach { for (i in it.start until it.end) styled[i] = true }
        return annotatedString.text.filterIndexed { index, _ -> styled[index] }.replace(' ', '.')
    }

    private fun assertRoundTrip(state: RichTextState, markdown: String, underlined: String, bold: String = "") {
        assertEquals(markdown, state.toMarkdown())
        val back = RichTextState().apply { setMarkdown(markdown) }
        assertEquals(underlined, back.styled { it.textDecoration == TextDecoration.Underline })
        assertEquals(bold, back.styled { it.fontWeight == FontWeight.Bold })
    }

    @Test
    fun `spaces at the edges of underlined text stay underlined`() {
        assertRoundTrip(
            state("a" to SpanStyle(), " b " to underline, "c" to SpanStyle()),
            markdown = "a<u> b </u>c",
            underlined = ".b.",
        )
    }

    @Test
    fun `an underlined space between words stays underlined`() {
        assertRoundTrip(
            state("a" to SpanStyle(), " " to underline, "b" to SpanStyle()),
            markdown = "a<u> </u>b",
            underlined = ".",
        )
    }

    @Test
    fun `bold and underlined text keeps both`() {
        assertRoundTrip(
            state("a" to SpanStyle(), " b " to underline.merge(bold), "c" to SpanStyle()),
            markdown = "a<u> **b** </u>c",
            underlined = ".b.",
            bold = "b",
        )
    }

    @Test
    fun `without spaces at the edges the tags stay inside the markers`() {
        assertRoundTrip(
            state("a " to SpanStyle(), "b" to underline.merge(bold), " c" to SpanStyle()),
            markdown = "a **<u>b</u>** c",
            underlined = "b",
            bold = "b",
        )
    }

    @Test
    fun `underlined spaces at the edge of a bold parent stay underlined and the parent bold`() {
        val state = RichTextState(
            initialRichParagraphList = listOf(
                RichParagraph().also { paragraph ->
                    val parent = RichSpan(text = "b", paragraph = paragraph, spanStyle = bold)
                    parent.children.add(RichSpan(text = " c ", paragraph = paragraph, parent = parent, spanStyle = underline))
                    paragraph.children.add(RichSpan(text = "a ", paragraph = paragraph))
                    paragraph.children.add(parent)
                    paragraph.children.add(RichSpan(text = "d", paragraph = paragraph))
                }
            )
        )

        assertRoundTrip(state, markdown = "a **b<u> c</u>**<u> </u>d", underlined = ".c.", bold = "b.c")
    }

    @Test
    fun `a line of underlined spaces is an empty line`() {
        assertEquals("  ", state("  " to underline).toMarkdown())
    }
}
