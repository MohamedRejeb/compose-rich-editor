package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.FontRunStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.richSpanStyleDescriptor
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Markdown the editor lost text or formatting of before it read it as a document. */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownEditorImportTest {

    private fun imported(markdown: String) = RichTextState().apply { setMarkdown(markdown) }

    private fun texts(markdown: String) = imported(markdown).richParagraphList.map { it.plainText() }

    private fun RichSpan.all(): List<RichSpan> = listOf(this) + children.flatMap { it.all() }

    @Test
    fun `text is not lost`() {
        assertEquals(listOf("a ` b"), texts("a ` b"))
        assertEquals(listOf("https://a.b"), texts("<https://a.b>"))
        assertEquals(listOf("a", "", "b", "", "c"), texts("a\n\n<br>\nb\n<br>\nc").filterIndexed { index, _ -> index != 1 })
    }

    @Test
    fun `an empty item stays above what is nested in it`() {
        assertEquals(listOf("", "a"), texts("- - a"))
        assertEquals("- \n    - a", imported("- - a").toMarkdown())
    }

    @Test
    fun `an item with only a line break is one empty item`() {
        assertEquals(listOf("a", ""), texts("- a\n- <br>"))
    }

    @Test
    fun `formatting goes on over a line end`() {
        val state = imported("**a\nb**")

        assertEquals(listOf("a", "b"), state.richParagraphList.map { it.plainText() })
        state.richParagraphList.forEach { assertEquals(FontWeight.Bold, it.children.single().spanStyle.fontWeight) }
    }

    @Test
    fun `an underlined heading and a link by reference are read`() {
        val state = imported("a\n===\n\n[b][c]\n\n[c]: https://d.e")

        assertEquals(1, state.richParagraphList.first().headingStyle.level)
        val link = state.richParagraphList.flatMap { it.children }.first { it.text == "b" }.richSpanStyle
        assertEquals("https://d.e", assertIs<RichSpanStyle.Link>(link).url)
    }

    @Test
    fun `an item below a text is no underline`() {
        assertEquals(listOf(0, 0), imported("a\n-").richParagraphList.map { it.headingStyle.level })
    }

    @Test
    fun `an image in a link keeps the link in a document`() {
        val document = imported("[![a](https://b.c)](https://d.e) [`f`](https://g.h)").toRichTextDocument()

        val spans = RichTextState().setRichTextDocument(document).richParagraphList.single().children.flatMap { it.all() }

        assertEquals(document, RichTextState().setRichTextDocument(document).toRichTextDocument())
        assertEquals(1, spans.count { it.richSpanStyle is RichSpanStyle.Image })
        assertEquals(1, spans.count { it.richSpanStyle is RichSpanStyle.Code })
        assertEquals(2, spans.count { it.richSpanStyle is RichSpanStyle.Link })
    }

    private fun RichTextState.styled(isStyled: (RichSpan) -> Boolean): List<String> =
        richParagraphList.flatMap { it.children }.flatMap { it.all() }.filter { it.text.isNotEmpty() && isStyled(it) }.map { it.text }

    @Test
    fun `code next to a link and to formatted text stays code`() {
        val parts = listOf("`a`", "[`b`](https://x.y)", "**`c`**", "*`d`*", "~~`e`~~", "<u>`f`</u>")
        for (first in parts) for (second in parts) {
            if (first == second) continue
            val state = imported(first + second)
            val markdown = state.toMarkdown()

            assertEquals(2, state.styled { it.fullStyle is RichSpanStyle.Code }.joinToString("").length, markdown)
            assertEquals(state.toRichTextDocument(), imported(markdown).toRichTextDocument(), markdown)
            assertEquals(markdown, imported(markdown).toMarkdown())
        }
    }

    @Test
    fun `formatting ends with its element when a tag from outside closes in it`() {
        assertEquals(listOf("a"), imported("<u>**a</u>** b").styled { it.fullSpanStyle.fontWeight == FontWeight.Bold })
        assertEquals(listOf("a"), imported("<u>[a</u>](https://x.y) b").styled { it.fullStyle is RichSpanStyle.Link })
    }

    @Test
    fun `a list in HTML keeps its numbers`() {
        fun numbers(html: String) = imported(html).richParagraphList.map { (it.type as OrderedList).number }

        assertEquals(listOf(5, 6), numbers("<ol start=\"5\"><li>a</li><li>b</li></ol>"))
        assertEquals(listOf(1, 7, 8), numbers("<ol><li>a</li><li value=\"7\">b</li><li>c</li></ol>"))
    }

    @Test
    fun `a relative size in a heading is relative to the heading`() {
        listOf("# a <small>b</small>", "<h1>a <small>b</small></h1>", "# **c** <small>b</small>").forEach { markdown ->
            val state = imported(markdown)
            val small = state.richParagraphList.single().children.flatMap { it.all() }.single { it.text == "b" }

            assertEquals(0.8.em, small.spanStyle.fontSize, markdown)
            assertEquals(2.em, small.parent?.spanStyle?.fontSize, markdown)
        }
    }

    @Test
    fun `the address of a link is kept when no link has it`() {
        assertEquals(listOf("[TODO]: call"), texts("[TODO]: call"))
        assertEquals(listOf("a"), texts("[a]\n\n[a]: https://b.c").filter { it.isNotEmpty() })
        assertEquals(listOf("https://d.e"), imported("<br>\n[b][c]\n\n[c]: https://d.e").let { state ->
            state.richParagraphList.flatMap { it.children }.mapNotNull { (it.richSpanStyle as? RichSpanStyle.Link)?.url }
        })
        assertEquals(listOf("b"), texts("<br>\n[b][c]\n\n[c]: https://d.e").filter { it.isNotEmpty() })
    }

    @Test
    fun `every form of a line break on its own line is an empty paragraph`() {
        val expected = texts("a\n\n<br>\n\nb")

        assertEquals(listOf("a", "", "", "b"), expected)
        listOf("<br/>", "<br />", "<BR>", "<p></p>").forEach { tag ->
            assertEquals(expected, texts("a\n\n$tag\n\nb"), tag)
        }
    }

    @Test
    fun `a relative size in an HTML paragraph is relative to the text around it`() {
        val spans = imported("<p style=\"font-size:20px\">a <small>b <small>c</small></small></p>").richParagraphList.single().children.flatMap { it.all() }

        assertEquals(listOf(20f, 16f, 12.8f), listOf("a ", "b ", "c").map { text -> spans.single { it.text == text }.fullSpanStyle.fontSize.value })

        val inline = imported("a <small>b <small>c</small></small>").richParagraphList.single().children.flatMap { it.all() }
        assertEquals(0.64f, inline.single { it.text == "c" }.fullSpanStyle.fontSize.value, absoluteTolerance = 0.001f)
    }

    @Test
    fun `a line end written as an entity is a space`() {
        listOf("a&#10;b", "a&#13;b", "# a&#10;b", "[a&#10;b](u)").forEach { assertEquals(listOf("a b"), texts(it), it) }
        assertEquals(listOf("@a b"), texts("[@a&#10;b](trigger:mention:1)"))
    }

    @Test
    fun `code in a quote has no quote marker`() {
        assertEquals(listOf("a", "b"), texts(">     a\n>     b"))
    }

    @Test
    fun `HTML lists stop at the limit of levels`() {
        val state = imported("<ol>".repeat(300) + "<li>a</li><p>b</p>".repeat(2))

        assertTrue(state.richParagraphList.all { ((it.type as? OrderedList)?.level ?: 0) <= 100 })
    }

    @Test
    fun `an HTML list below a Markdown list starts at one`() {
        val state = imported("1. a\n\n<ol><li>x</li><li>y</li></ol>")

        assertEquals(listOf(1, 1, 2), state.richParagraphList.mapNotNull { (it.type as? OrderedList)?.number })
    }

    @Test
    fun `a long address that many links repeat is not repeated without end`() {
        listOf("https://x.y/", "trigger:x:").forEach { start ->
            val state = imported("[a]: $start" + "z".repeat(50_000) + "\n\n" + "[a], ".repeat(1_000) + "\n\n<br>\n" + "[a], ".repeat(1_000))

            assertTrue(state.toHtml().length < 400_000, start)
        }
    }

    @Test
    fun `what is between two dollar signs keeps its formatting`() {
        val withoutFormulas = RichTextState()
        withoutFormulas.config.features = RichTextFeature.All - RichTextFeature.Math
        withoutFormulas.setMarkdown("\$5, `\$HOME` at https://a.b or \\\$6 or 7\$")

        listOf(withoutFormulas, imported("\$5, `\$HOME` at https://a.b or \\\$6 or 7 \$")).forEach { state ->
            assertEquals(listOf("\$HOME"), state.styled { it.fullStyle is RichSpanStyle.Code })
            assertEquals(listOf("https://a.b"), state.styled { it.fullStyle is RichSpanStyle.Link })
        }
    }

    @Test
    fun `images in images without an address do not overflow the stack`() {
        val state = imported("![".repeat(3000) + "x" + "][u]".repeat(3000))

        assertTrue("x" in state.annotatedString.text)
    }

    @Test
    fun `a link stays around a custom style`() {
        val custom = "one <span data-richeditor-kind=\"font\" data-richeditor-attrs=\"font=a\">two</span> three"
        listOf("[$custom](https://d.e)", "<p><a href=\"https://d.e\">$custom</a></p>").forEach { markdown ->
            val state = RichTextState()
            state.spanStyleRegistry.register(
                richSpanStyleDescriptor<FontRunStyle>(
                    kind = "font",
                    encode = { mapOf("font" to it.slug) },
                    decode = { attrs -> attrs["font"]?.let { FontRunStyle(slug = it) } },
                ),
            )
            state.setMarkdown(markdown)

            val link = state.richParagraphList.single().children.single()
            assertIs<RichSpanStyle.Link>(link.richSpanStyle, markdown)
            assertEquals("two", link.all().single { it.richSpanStyle is FontRunStyle }.text, markdown)
        }
    }

    @Test
    fun `small text in small text of a heading is smaller`() {
        listOf("<h1>a <small>b <small>c</small></small></h1>", "<h1><small>b <small>c</small></small></h1>").forEach { markdown ->
            val spans = imported(markdown).richParagraphList.single().children.flatMap { it.all() }

            assertEquals(0.8.em, spans.single { it.text.trim() == "b" }.spanStyle.fontSize, markdown)
            assertEquals(0.64f, spans.single { it.text == "c" }.spanStyle.fontSize.value, 0.001f, markdown)
        }
    }

    @Test
    fun `an escaped bracket below a line break uses no address`() {
        assertEquals("[a]: b", texts("<br>\n\\[a]\n\n[a]: b").last())
    }
}
