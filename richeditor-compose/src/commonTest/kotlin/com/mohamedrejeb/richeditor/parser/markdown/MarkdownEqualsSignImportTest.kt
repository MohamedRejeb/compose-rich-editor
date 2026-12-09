package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An equals sign in Markdown text is text.
 *
 * The Markdown parser gained a token of its own for `=` (for `==highlight==`). The importer had
 * no case for it, so every `=` outside code disappeared: `val a = 1` loaded as `val a  1`.
 */
class MarkdownEqualsSignImportTest {

    private fun text(markdown: String): String =
        RichTextState().apply { setMarkdown(markdown) }.annotatedString.text

    @Test
    fun `an equals sign between words is kept`() {
        assertEquals("val a = 1", text("val a = 1"))
    }

    @Test
    fun `equals signs with and without spaces are kept`() {
        assertEquals("x == y and a=b", text("x == y and a=b"))
    }

    @Test
    fun `text between double equals signs is kept as written`() {
        assertEquals("this is ==marked== text", text("this is ==marked== text"))
    }

    @Test
    fun `equals signs inside formatting are kept`() {
        val state = RichTextState().apply { setMarkdown("**a = b** and *c == d*") }

        assertEquals("a = b and c == d", state.annotatedString.text)
        assertEquals("**a = b** and *c == d*", state.toMarkdown())
    }

    @Test
    fun `equals signs survive the markdown round trip`() {
        val state = RichTextState().apply { setMarkdown("total = price + 2 == 10") }

        assertEquals("total = price + 2 == 10", RichTextState().apply { setMarkdown(state.toMarkdown()) }.annotatedString.text)
    }
}
