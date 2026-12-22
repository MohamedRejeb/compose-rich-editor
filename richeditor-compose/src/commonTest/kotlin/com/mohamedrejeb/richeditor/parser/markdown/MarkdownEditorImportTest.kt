package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.plainText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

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
}
