package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.toTextFieldBuffer
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Inline code and links around or inside a colored `<mark>` can be added and removed, and the mark stays. */
@OptIn(ExperimentalRichTextApi::class)
class MarkRemovalTest {

    private val open = "<mark data-color=\"#bbf7d0\" style=\"background-color: #bbf7d0\">"
    private val link = "<a href=\"https://e.com\" target=\"_blank\">"

    private val all = TextRange(0, 5)
    private val middle = TextRange(1, 4)
    private val start = TextRange(0, 3)

    private fun String.after(action: RichTextState.() -> Unit): String {
        val state = RichTextState().setHtml("<p>$this</p>")
        val text = state.annotatedString.text
        state.action()
        val html = state.toHtml()
        assertEquals(html, RichTextState().setHtml(html).toHtml(), "loads back as written")
        if (state.annotatedString.text.length == text.length) assertEquals(text, state.annotatedString.text)
        return html.removePrefix("<p>").removeSuffix("</p>")
    }

    @Test
    fun `inline code around a mark can be removed`() {
        val html = "<code>${open}hello</mark></code>"

        assertEquals("${open}hello</mark>", html.after { selection = all; toggleCodeSpan() })
        assertEquals("${open}hello</mark>", html.after { removeRichSpan(RichSpanStyle.Code(), all) })
        assertEquals(
            "<code>${open}h</mark></code>${open}ell</mark><code>${open}o</mark></code>",
            html.after { selection = middle; removeCodeSpan() },
        )
    }

    @Test
    fun `inline code can be removed from a mark with code around it`() {
        val html = "<code>ab${open}cd</mark>ef</code>"

        assertEquals("ab${open}cd</mark>ef", html.after { selection = TextRange(0, 6); toggleCodeSpan() })
        assertEquals(
            "<code>ab</code>${open}cd</mark><code>ef</code>",
            html.after { selection = TextRange(2, 4); toggleCodeSpan() },
        )
    }

    @Test
    fun `text typed with code turned off is not code`() {
        val html = "<code>${open}hello</mark></code>"

        assertEquals(
            "<code>${open}he</mark></code>${open}x</mark><code>${open}llo</mark></code>",
            html.after { selection = TextRange(2); toggleCodeSpan(); replace(selection, "x") },
        )
        assertEquals(
            "<code>${open}hello</mark></code>${open}x</mark>",
            html.after { selection = TextRange(5); toggleCodeSpan(); replace(selection, "x") },
        )
    }

    @Test
    fun `text typed over plain text after marked code stays plain`() {
        val html = "<code>${open}hello</mark></code>plain"

        assertEquals("<code>${open}hello</mark></code>x", html.after { replace(TextRange(5, 10), "x") })
    }

    @Test
    fun `inline code inside a mark can be removed and the mark stays`() {
        val html = "${open}<code>hello</code></mark>"

        assertEquals("${open}hello</mark>", html.after { selection = all; toggleCodeSpan() })
        assertFalse("<span" in html.after { selection = middle; toggleCodeSpan() })
        assertFalse("<span" in html.after { selection = start; toggleCodeSpan() })
    }

    @Test
    fun `adding inline code or a link keeps the mark around it`() {
        val html = "${open}hello</mark>"

        assertEquals("${open}<code>hello</code></mark>", html.after { selection = all; addCodeSpan() })
        assertEquals("${open}h<code>ell</code>o</mark>", html.after { selection = middle; addCodeSpan() })
        assertEquals("${open}<code>hel</code>lo</mark>", html.after { selection = start; addCodeSpan() })
        assertEquals(
            "${open}${link}hello</a></mark>",
            html.after { selection = all; addLinkToSelection("https://e.com") },
        )
    }

    @Test
    fun `adding and removing inline code leaves the mark as it was`() {
        listOf(all, middle, start).forEach { range ->
            val html = "${open}hello</mark>".after {
                selection = range
                addCodeSpan()
                removeCodeSpan()
            }
            assertFalse("<code" in html, html)
            assertFalse("<span" in html, html)
        }
    }

    @Test
    fun `removing a link around a mark keeps the mark`() {
        assertEquals(
            "${open}hello</mark>",
            "${link}${open}hello</mark></a>".after { selection = TextRange(2); removeLink() },
        )
    }

    @Test
    fun `inline code around bold text can be removed`() {
        val html = "<code>ab<b>cd</b>ef</code>"

        assertEquals("ab<b>cd</b>ef", html.after { selection = TextRange(0, 6); toggleCodeSpan() })
        assertEquals(
            "<code>ab</code><b>cd</b><code>ef</code>",
            html.after { selection = TextRange(2, 4); toggleCodeSpan() },
        )
        assertEquals(
            "<code>ab<b>c</b></code><b>x</b><code><b>d</b>ef</code>",
            html.after { selection = TextRange(3); toggleCodeSpan(); replace(selection, "x") },
        )
    }

    /** One user edit through the pipeline, then the write-back the editor does after it. */
    private fun RichTextState.replace(range: TextRange, text: String) {
        val buffer = textFieldState.toTextFieldBuffer()
        buffer.replace(range.min, range.max, text)
        buffer.selection = TextRange(range.min + text.length)
        applyChangeList(buffer)
        val caret = pendingSelectionDuringSync ?: buffer.selection
        pendingSelectionDuringSync = null
        setTextFieldStateFromValue(text = annotatedString.text, selection = caret)
    }
}
