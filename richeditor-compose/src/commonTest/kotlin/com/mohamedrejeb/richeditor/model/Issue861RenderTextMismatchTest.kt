package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Issue 861: `StringIndexOutOfBoundsException` while the annotated string was rebuilt, which
 * took the host app down.
 *
 * Cause: the rebuild sliced each span's text out of the text it was handed, at offsets taken
 * from the span tree. A text shorter than the tree made a slice run out of bounds inside a
 * paragraph, and silently dropped the paragraphs behind it otherwise.
 *
 * Fix: the span tree is the source of truth. A text whose length disagrees with the tree is
 * replaced by the tree's own text before the rebuild.
 */
class Issue861RenderTextMismatchTest {

    private val html = "<p>Hello <b>bold <i>nested</i></b> world</p>"

    @Test
    fun `a text shorter than the span tree does not crash the rebuild`() {
        val state = RichTextState().apply { setHtml(html) }
        val text = state.annotatedString.text

        state.updateAnnotatedString(TextFieldValue(text.dropLast(8), TextRange(0)))

        assertEquals(text, state.annotatedString.text)
        assertEquals(html, state.toHtml())
    }

    @Test
    fun `a text longer than the span tree is not rendered`() {
        val state = RichTextState().apply { setHtml(html) }
        val text = state.annotatedString.text

        state.updateAnnotatedString(TextFieldValue(text + " stray", TextRange(0)))

        assertEquals(text, state.annotatedString.text)
        assertEquals(html, state.toHtml())
    }

    @Test
    fun `a text shorter than the span tree keeps the paragraphs behind it`() {
        val document = "<p>First</p><p>Second</p><p>Third</p>"
        val state = RichTextState().apply { setHtml(document) }
        val text = state.annotatedString.text

        state.updateAnnotatedString(TextFieldValue(text.take(3), TextRange(0)))

        assertEquals(3, state.richParagraphList.size)
        assertEquals(document, state.toHtml())
    }
}
