package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Export wrote the markers of a span again for each span in it with the same style, and next to each other
 * between two spans. `**a**b**c**` and `**a****b**` are not read as bold text.
 */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownNestedFormattingTest {

    private fun imported(markdown: String) = RichTextState().apply { setMarkdown(markdown) }

    private fun assertExported(markdown: String, html: String) {
        val state = RichTextState().apply { setHtml(html) }
        assertEquals(markdown, state.toMarkdown())
        val loaded = imported(markdown)
        assertEquals(state.styles(), loaded.styles())
        assertEquals(markdown, loaded.toMarkdown())
    }

    /** Each character that is not a space, with whether it is bold, italic, struck and code. */
    private fun RichTextState.styles(): List<String> = richParagraphList.flatMap { paragraph ->
        paragraph.children.flatMap { it.styles() }
    }

    private fun RichSpan.styles(): List<String> {
        val style = fullSpanStyle
        val name = buildString {
            if ((style.fontWeight?.weight ?: 400) > 400) append('b')
            if (style.fontStyle == FontStyle.Italic) append('i')
            if (style.textDecoration?.contains(TextDecoration.LineThrough) == true) append('s')
            if (fullStyle is RichSpanStyle.Code) append('c')
        }
        return text.filterNot { it.isWhitespace() }.map { "$it$name" } + children.flatMap { it.styles() }
    }

    @Test
    fun `a style inside the same style is written once`() {
        assertExported("**abc**", "<p><b>a<b>b</b>c</b></p>")
        assertExported("*ab*", "<p><i>a<i>b</i></i></p>")
        assertExported("~~ab~~ c", "<p><s>a<s>b</s></s> c</p>")
        assertExported("**a b** c", "<p><b>a <b>b </b></b>c</p>")
        assertExported("**a*bc***", "<p><b>a<i>b<b>c</b></i></b></p>")
        assertExported("**[a](https://x.y)**", "<p><b><a href=\"https://x.y\"><b>a</b></a></b></p>")
    }

    @Test
    fun `a style that goes on in the next span does not end between them`() {
        assertExported("**a*b*c**", "<p><b>a<i>b</i></b><b>c</b></p>")
        assertExported("~~a**b**c~~", "<p><s>a<b>b</b></s><s>c</s></p>")
        assertExported("**a** **b**", "<p><b>a</b> <b>b</b></p>")
        assertExported("**a***b*", "<p><b>a</b><i>b</i></p>")
        assertExported("***ab***", "<p><b><i>a</i></b><b><i>b</i></b></p>")
        assertExported("**a*bc***", "<p><b>a<i>b</i></b><b><i>c</i></b></p>")
        assertExported("*a**bc**d*", "<p><i>a<b>b</b></i><i><b>c</b>d</i></p>")
        assertExported("**a<u>b</u>c**", "<p><b>a</b><b><u>b</u></b><b>c</b></p>")
    }

    @Test
    fun `a link next to formatted text keeps its brackets and address`() {
        val url = "https://x.y"
        assertExported("**[a*b*]($url)*c***", "<p><a href=\"$url\" style=\"font-weight:bold\">a<i>b</i></a><b><i>c</i></b></p>")
        assertExported("***c*[*a*b]($url)**", "<p><b><i>c</i></b><a href=\"$url\" style=\"font-weight:bold\"><i>a</i>b</a></p>")
        assertExported("**[a](j)b**", "<p><a href=\"j\" style=\"font-weight:bold\">a</a><b>b</b></p>")
    }

    @Test
    fun `two struck code spans in a row are written as one`() {
        val paragraph = RichParagraph()
        // Equal spans in a row are joined by the state itself, so they have a color each.
        listOf("a" to Color.Red, "b" to Color.Blue).forEach { (code, color) ->
            paragraph.children.add(
                RichSpan(
                    text = code,
                    paragraph = paragraph,
                    spanStyle = SpanStyle(color = color, textDecoration = TextDecoration.LineThrough),
                    richSpanStyle = RichSpanStyle.Code(),
                )
            )
        }
        val state = RichTextState(initialRichParagraphList = listOf(paragraph))
        assertEquals("~~`ab`~~", state.toMarkdown())
        assertEquals(state.styles(), imported(state.toMarkdown()).styles())
    }

    @Test
    fun `bold text that only has underlined spaces has no markers`() {
        assertExported("d<u> </u>c", "<p>d<b><u> </u></b>c</p>")
    }

    @Test
    fun `a style nested in itself in any way survives export and import`() {
        val random = Random(7)
        // One style in a text: Markdown cannot write `~~a**b**~~c`, whichever way it is nested.
        val styles = listOf(
            SpanStyle(fontWeight = FontWeight.Bold),
            SpanStyle(fontStyle = FontStyle.Italic),
            SpanStyle(textDecoration = TextDecoration.LineThrough),
        )
        val texts = listOf("a", "b ", " c", "d e", "")

        fun span(paragraph: RichParagraph, parent: RichSpan?, style: SpanStyle, depth: Int): RichSpan {
            val span = RichSpan(text = texts.random(random), paragraph = paragraph, parent = parent, spanStyle = if (random.nextBoolean()) style else SpanStyle())
            if (depth < 3) repeat(random.nextInt(3)) { span.children.add(span(paragraph, span, style, depth + 1)) }
            return span
        }

        repeat(3_000) {
            val paragraph = RichParagraph()
            val style = styles.random(random)
            repeat(random.nextInt(1, 4)) { paragraph.children.add(span(paragraph, null, style, 0)) }
            val state = RichTextState(initialRichParagraphList = listOf(paragraph))
            val markdown = state.toMarkdown()
            assertEquals(state.styles(), imported(markdown).styles(), markdown)
        }
    }

    @Test
    fun `code with backticks in it is written between more of them`() {
        assertExported("``a`b`` 2\\*3 \\*x\\*", "<p><code>a`b</code> 2*3 *x*</p>")
        assertExported("`` `a` `` b", "<p><code>`a`</code> b</p>")
        assertExported("``` a``b` ``` c", "<p><code>a``b`</code> c</p>")
        listOf(" a` ", " ` ", "  `a", "` a ", " a ").forEach { code ->
            val paragraph = RichParagraph()
            paragraph.children.add(RichSpan(text = "x", paragraph = paragraph))
            paragraph.children.add(RichSpan(text = code, paragraph = paragraph, richSpanStyle = RichSpanStyle.Code()))
            paragraph.children.add(RichSpan(text = "y", paragraph = paragraph))
            val markdown = RichTextState(initialRichParagraphList = listOf(paragraph)).toMarkdown()
            assertEquals("x${code}y", imported(markdown).annotatedString.text, markdown)
        }
    }

    @Test
    fun `code between more backticks is read without them`() {
        assertEquals("a b`c d", imported("a ``b`c`` d").annotatedString.text)
        assertEquals("a `b` d", imported("a `` `b` `` d").annotatedString.text)
        // The spaces around other code were always kept.
        assertEquals("a  b  d", imported("a ` b ` d").annotatedString.text)
    }

    @Test
    fun `a comment or an element without a closing tag does not keep the formatting open`() {
        listOf("<!-- c -->", "<?x y?>", "<area>", "<source src=\"x\">").forEach { tag ->
            assertEquals("a <u>b  d</u> e", imported("a <u>b $tag d</u> e").toMarkdown(), tag)
        }
    }

    @Test
    fun `text with two styles in front of text with only the inner one`() {
        assertExported("***a**b*", "<p><b><i>a</i></b><i>b</i></p>")
        assertExported("~~**a**b~~", "<p><s><b>a</b></s><s>b</s></p>")
    }

    @Test
    fun `styles over the same text are written in one order`() {
        assertExported("**[x](u)**", "<p><a href=\"u\"><b>x</b></a></p>")
        assertExported("a[**x**](u)b", "<p>a<a href=\"u\"><b>x</b></a>b</p>")
        assertExported("a[**x**](u)", "<p>a<b><a href=\"u\">x</a></b></p>")
        assertExported("a<u>**x**</u>b", "<p>a<u><b>x</b></u>b</p>")
        assertExported("## `ab`", "<h2><code>a<span style=\"font-weight:600\">b</span></code></h2>")
        assertExported("**[x](u)**", "<p><b><a href=\"u\">x</a></b></p>")
        assertExported("[xy](u)", "<p><a href=\"u\">x</a><a href=\"u\">y</a></p>")
    }
}
