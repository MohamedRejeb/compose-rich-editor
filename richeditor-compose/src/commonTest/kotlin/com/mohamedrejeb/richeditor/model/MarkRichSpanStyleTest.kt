package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A colored `<mark>` must not hide the link or code around it, nor show up as a style of its own (#885). */
@OptIn(ExperimentalRichTextApi::class)
class MarkRichSpanStyleTest {

    private val url = "https://e.com"
    private val mark = "<mark style=\"background-color:#bbf7d0\">hello</mark>"
    private val exportedMark = "<mark data-color=\"#bbf7d0\""

    private val inLink = "<p><a href=\"$url\">$mark</a></p>"
    private val inCode = "<p><code>$mark</code></p>"
    private val alone = "<p>$mark</p>"

    private fun stateOf(html: String, caret: Int = 3) =
        RichTextState().setHtml(html).apply { selection = TextRange(caret) }

    private fun RichTextState.marks() = toRichTextDocument().blocks.single().spans

    private fun RichTextState.styleAtCaret() =
        getRichSpanByTextIndex(selection.min - 1)!!.fullStyle

    @Test
    fun `mark inside a link keeps the link`() {
        val state = stateOf(inLink)

        assertTrue(RichTextSpanMark.Link(0..4, url) in state.marks(), "${state.marks()}")
        assertTrue(state.isLink, "isLink with the caret in a marked link")
        assertEquals(url, state.selectedLinkUrl)
    }

    @Test
    fun `mark inside inline code keeps the code span`() {
        val state = stateOf(inCode)

        assertTrue(RichTextSpanMark.CodeSpan(0..4) in state.marks(), "${state.marks()}")
        assertTrue(state.isCodeSpan, "isCodeSpan with the caret in marked code")
    }

    @Test
    fun `code span can be toggled on and off with the caret in a mark`() {
        val state = stateOf(alone)

        assertEquals<RichSpanStyle>(RichSpanStyle.Default, state.currentRichSpanStyle)
        state.toggleCodeSpan()
        assertTrue(state.isCodeSpan, "first toggle turns code on")
        state.toggleCodeSpan()
        assertFalse(state.isCodeSpan, "second toggle turns code off")
    }

    @Test
    fun `full style looks through the mark`() {
        assertEquals<RichSpanStyle>(RichSpanStyle.Default, stateOf(alone).styleAtCaret())
        assertTrue(stateOf(inLink).styleAtCaret() is RichSpanStyle.Link, "link around the mark")
        assertTrue(stateOf(inCode).styleAtCaret() is RichSpanStyle.Code, "code around the mark")
    }

    @Test
    fun `Enter inside a mark keeps the mark on both lines`() {
        val state = stateOf(alone, caret = 2)

        state.addTextAfterSelection("\n")

        val html = state.toHtml()
        assertEquals(2, state.richParagraphList.size, html)
        assertEquals(2, html.split(exportedMark).size - 1, html)
    }

    @Test
    fun `text typed after Enter at the end of a mark stays marked`() {
        val state = stateOf(alone, caret = 5)

        state.addTextAfterSelection("\n")
        state.addTextAfterSelection("x")

        val html = state.toHtml()
        assertEquals(2, state.richParagraphList.size, html)
        assertEquals(2, html.split(exportedMark).size - 1, html)
    }

    @Test
    fun `Enter inside a mark in a link keeps the link and the mark color on both lines`() {
        assertSplitKeepsStyles(inLink, "<a ")
    }

    @Test
    fun `Enter inside a mark in code keeps the code span and the mark color on both lines`() {
        assertSplitKeepsStyles(inCode, "<code")
    }

    private fun assertSplitKeepsStyles(source: String, outerTag: String) {
        val state = stateOf(source, caret = 2)

        state.addTextAfterSelection("\n")

        val html = state.toHtml()
        assertEquals(2, state.richParagraphList.size, html)
        assertEquals(2, html.split(outerTag).size - 1, html)
        assertEquals(2, html.split(exportedMark).size - 1, html)
    }
}
