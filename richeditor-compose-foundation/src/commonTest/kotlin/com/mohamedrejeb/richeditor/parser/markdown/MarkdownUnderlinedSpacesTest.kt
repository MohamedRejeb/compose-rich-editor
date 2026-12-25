package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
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

    private fun stateWithBoldParent(text: String, child: String, childStyle: SpanStyle = underline) = RichTextState(
        initialRichParagraphList = listOf(
            RichParagraph().also { paragraph ->
                val parent = RichSpan(text = text, paragraph = paragraph, spanStyle = bold)
                parent.children.add(RichSpan(text = child, paragraph = paragraph, parent = parent, spanStyle = childStyle))
                paragraph.children.add(RichSpan(text = "a ", paragraph = paragraph))
                paragraph.children.add(parent)
                paragraph.children.add(RichSpan(text = "d", paragraph = paragraph))
            }
        )
    )

    @Test
    fun `underlined spaces at the edge of a bold parent stay underlined and the parent bold`() {
        assertRoundTrip(
            stateWithBoldParent("b", " c "),
            markdown = "a **b<u> c</u>**<u> </u>d",
            underlined = ".c.",
            bold = "b.c",
        )
    }

    @Test
    fun `only underlined spaces at the edge of a bold parent leave no empty tags`() {
        assertRoundTrip(stateWithBoldParent("b", " "), markdown = "a **b**<u> </u>d", underlined = ".", bold = "b")
        assertRoundTrip(
            RichTextState().apply { setHtml("<p>a<b><u> </u>b</b></p>") },
            markdown = "a<u> </u>**b**",
            underlined = ".",
            bold = "b",
        )
    }

    @Test
    fun `a non-breaking space at the edge of an underline moves out of the bold markers`() {
        assertEquals("a **b<u> c</u>**<u>\u00A0</u>d", stateWithBoldParent("b", " c\u00A0").toMarkdown())
    }

    @Test
    fun `spaces of a bold parent next to underlined ones move out of the markers too`() {
        assertEquals("a **b**\u00A0<u> </u>d", stateWithBoldParent("b\u00A0", " ").toMarkdown())
        assertEquals(
            "a<u> </u>\u00A0**b**",
            RichTextState().apply { setHtml("<p>a<b><u> </u>&nbsp;b</b></p>") }.toMarkdown(),
        )
    }

    @Test
    fun `several underlined spaces between words are all kept`() {
        val state = state("a" to SpanStyle(), "     " to underline, "b" to SpanStyle())
        assertRoundTrip(state, markdown = "a<u>     </u>b", underlined = ".....")
        assertEquals("a     b", RichTextState().apply { setMarkdown(state.toMarkdown()) }.annotatedString.text)
        val edges = RichTextState().apply { setMarkdown("a<u>   b   </u>c") }
        assertEquals("a   b   c", edges.annotatedString.text)
    }

    @Test
    fun `an underline inside an underline is written once`() {
        val state = RichTextState().apply { setHtml("<p><b><u>b<u>c </u></u></b>d</p>") }

        assertRoundTrip(state, markdown = "<u>**bc** </u>d", underlined = "bc.", bold = "bc")
    }

    @Test
    fun `an image without an address is left out`() {
        listOf(SpanStyle(), underline, bold).forEach { style ->
            val state = state("a" to SpanStyle(), "b" to SpanStyle())
            val paragraph = state.richParagraphList.first()
            val image = RichSpanStyle.Image(model = 1, width = 10.sp, height = 10.sp)
            paragraph.children.add(1, RichSpan(paragraph = paragraph, spanStyle = style, richSpanStyle = image))

            assertEquals("ab", state.toMarkdown())
        }
    }

    @Test
    fun `a line of underlined spaces is an empty line`() {
        assertEquals("  ", state("  " to underline).toMarkdown())
    }
}
