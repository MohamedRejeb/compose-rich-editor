package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.toTextFieldBuffer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun `inline code around several styles can be removed`() {
        assertEquals("<b><i>hello</i></b>", "<code><b><i>hello</i></b></code>".after { selection = all; toggleCodeSpan() })
        assertEquals(
            "$open<b><i>hello</i></b></mark>",
            "<code>$open<b><i>hello</i></b></mark></code>".after { selection = all; toggleCodeSpan() },
        )
        listOf(
            "<code>ab<b>cd<i>ef</i></b></code>",
            "<code><b>ab<i>cd</i>ef</b></code>",
            "<code><b>ab<span>cd</span></b>ef</code>",
            "<b><code>ab<i>cd</i>ef</code></b>",
        ).forEach { html ->
            val withoutCode = html.replace("<code>", "").replace("</code>", "").after { }
            // Selected and typed text have the same styles as if the code was never there.
            assertEquals(withoutCode.characters(), html.after { selection = TextRange(0, 6); removeCodeSpan() }.characters())
            for (index in 1..5) {
                val typed = html.after { typeWithoutCode(index) }.characters()
                for (at in index..index + 2) assertFalse("code" in typed[at], typed.toString())
            }
        }
    }

    @Test
    fun `removing inline code keeps the link around it`() {
        listOf("hello", "<b>hello</b>", "<b><i>hello</i></b>").forEach { text ->
            val html = "$link<code>$text</code></a>"
            assertEquals("$link$text</a>", html.after { selection = all; toggleCodeSpan() })
            val part = html.after { selection = middle; toggleCodeSpan() }.characters()
            assertEquals(5, part.count { "link" in it }, part.toString())
            assertEquals(2, part.count { "code" in it }, part.toString())
            val typed = html.after { typeWithoutCode(2) }.characters()
            assertEquals(8, typed.count { "link" in it }, typed.toString())
            assertEquals(5, typed.count { "code" in it }, typed.toString())
            for (at in 2..4) assertFalse("code" in typed[at], typed.toString())
        }
        assertEquals(
            "$link${open}hello</mark></a>",
            "$link<code>${open}hello</mark></code></a>".after { selection = all; toggleCodeSpan() },
        )
        assertEquals(
            "$link<code>${open}he</mark></code>${open}xyz</mark><code>${open}llo</mark></code></a>",
            "$link<code>${open}hello</mark></code></a>".after { typeWithoutCode(2) },
        )
        assertEquals(
            "$link$open<code>he</code>xyz<code>llo</code></mark></a>",
            "$link$open<code>hello</code></mark></a>".after { typeWithoutCode(2) },
        )
    }

    @Test
    fun `text typed without code keeps every style between the code and the link`() {
        assertEquals(
            "$link<code>$open<b>he</b></mark></code>$open<b>xyz</b></mark><code>$open<b>llo</b></mark></code></a>",
            "$link<code>$open<b>hello</b></mark></code></a>".after { typeWithoutCode(2) },
        )

        val custom = object : RichSpanStyle {
            override fun getSpanStyle(config: RichTextConfig): SpanStyle = SpanStyle()
        }
        val state = RichTextState().setHtml("<p>${link}abcdefgh</a></p>")
        state.addRichSpan(custom, TextRange(1, 7))
        state.addRichSpan(RichSpanStyle.Code(), TextRange(2, 6))
        state.typeWithoutCode(4)
        assertEquals("abcdxyzefgh", state.annotatedString.text)
        val typed = state.getRichSpanByTextIndex(5)!!
        assertEquals("xyz", typed.text)
        assertEquals(custom, typed.fullStyle)
        assertTrue(generateSequence(typed) { it.parent }.any { it.richSpanStyle is RichSpanStyle.Link })
    }

    @Test
    fun `inline code can be switched off again with an empty marked line`() {
        val state = RichTextState().setHtml("<p>${open}hello</mark></p>")
        state.selection = TextRange(5)
        for (typed in listOf("\n", "\n", "b")) state.replace(state.selection, typed)
        state.selection = TextRange(0, state.annotatedString.text.length)
        val before = state.toHtml()
        state.toggleCodeSpan()
        assertTrue("<code>hello</code>" in state.toHtml(), state.toHtml())
        state.toggleCodeSpan()
        assertFalse("<code" in state.toHtml(), state.toHtml())
        assertEquals(before.replace("<br>", ""), state.toHtml().replace("<br>", ""))
    }

    @Test
    fun `clearing takes the link and the code`() {
        listOf("hello", "<b>hello</b>", "${open}hello</mark>").forEach { text ->
            val html = "$link<code>$text</code></a>"
            assertEquals(text, html.after { selection = all; clearRichSpans() })
            assertEquals(text, html.after { selection = TextRange(2); clearRichSpans(all) })
            val typed = html.after { selection = TextRange(2); clearRichSpans(); replace(selection, "x") }.characters()
            assertFalse("link" in typed[2] || "code" in typed[2], typed.toString())
        }
    }

    @Test
    fun `clearing takes the link around bold text with code`() {
        val html = "$link<b>ab<code>cd</code></b></a>"

        assertEquals("$link<b>ab</b></a><b>cd</b>", html.after { selection = TextRange(2, 4); clearRichSpans() })
        assertEquals(
            "<b>hello</b>",
            "$link<b><code>hello</code></b></a>".after { selection = all; clearRichSpans() },
        )
    }

    @Test
    fun `text typed after switching code off and clearing is outside the link`() {
        listOf("<code>hello</code>", "<code><b>hello</b></code>", "<b><code>hello</code></b>").forEach { text ->
            val typed = "$link$text</a>".after {
                selection = TextRange(2)
                toggleCodeSpan()
                clearRichSpans()
                for (typed in listOf("x", "y")) replace(selection, typed)
            }.characters()
            for (at in 2..3) assertFalse("link" in typed[at] || "code" in typed[at], typed.toString())
        }
    }

    @Test
    fun `clearing part of a link takes only that part out of it`() {
        val html = "${link}ab<b>cd</b>ef</a>"

        assertEquals("${link}ab</a><b>cd</b>${link}ef</a>", html.after { selection = TextRange(2, 4); clearRichSpans() })
    }

    /** Three characters one by one, as they are typed. */
    private fun RichTextState.typeWithoutCode(index: Int) {
        selection = TextRange(index)
        toggleCodeSpan()
        for (typed in listOf("x", "y", "z")) replace(selection, typed)
    }

    /** The styles of every character of this HTML, without how the tags are nested. */
    private fun String.characters(): List<String> {
        val open = mutableListOf<String>()
        return Regex("<[^>]*>|[^<]").findAll(this).mapNotNull { match ->
            val part = match.value
            when {
                part.startsWith("</") -> { open.removeAt(open.lastIndex); null }
                part.startsWith("<a ") -> { open += "link"; null }
                part.startsWith("<") -> { open += part.drop(1).dropLast(1); null }
                else -> part + open.sorted()
            }
        }.toList()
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
