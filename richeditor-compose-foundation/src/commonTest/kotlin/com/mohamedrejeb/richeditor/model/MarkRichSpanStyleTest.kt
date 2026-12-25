package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.toTextFieldBuffer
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

    @Test
    fun `Enter in a link inside a mark keeps the link and the mark color on both lines`() {
        assertSplitKeepsStyles("<p><mark style=\"background-color:#bbf7d0\"><a href=\"$url\">hello</a></mark></p>", "<a ")
    }

    @Test
    fun `Enter in inline code inside a mark keeps the code span and the mark color on both lines`() {
        assertSplitKeepsStyles("<p><mark style=\"background-color:#bbf7d0\"><code>hello</code></mark></p>", "<code")
    }

    @Test
    fun `Enter in highlighted code inside a link keeps the background on both lines`() {
        val state = stateOf(
            "<p><a href=\"$url\"><code style=\"background-color:#bbf7d0\">hello</code></a></p>",
            caret = 2,
        )

        state.addTextAfterSelection("\n")

        val html = state.toHtml()
        val lines = html.split("</p>").filter { it.isNotEmpty() }
        assertEquals(2, lines.size, html)
        lines.forEach { line ->
            assertTrue("187, 247, 208" in line, html)
            assertTrue("<a " in line, html)
            assertTrue("<code" in line, html)
        }
        assertFalse("<mark" in html, html)
    }

    @Test
    fun `a URL typed inside a colored mark becomes a link`() {
        val state = stateOf(alone, caret = 5)

        state.type(" $url ")

        assertTrue(state.toHtml().contains("<a href=\"$url\""), state.toHtml())
    }

    @Test
    fun `bold typed inside a colored mark is converted`() {
        val state = stateOf(alone, caret = 5)
        state.config.inlineTypingShortcutsEnabled = true

        state.type(" **bold**")

        assertEquals("hello bold", state.annotatedString.text, state.toHtml())
    }

    @Test
    fun `replacing a selection in a mark inside a link keeps the link`() {
        val state = stateOf("<p><a href=\"$url\">$aroundMark</a></p>")

        state.replace(TextRange(2, 4), "x")

        assertEquals("abxef", state.annotatedString.text)
        val style = state.getRichSpanByTextIndex(2)!!.fullStyle
        assertTrue(style is RichSpanStyle.Link, "$style in ${state.toHtml()}")
    }

    @Test
    fun `replacing a selection in a mark inside inline code keeps the code span`() {
        val state = stateOf("<p><code>$aroundMark</code></p>")

        state.replace(TextRange(2, 4), "x")

        assertEquals("abxef", state.annotatedString.text)
        val style = state.getRichSpanByTextIndex(2)!!.fullStyle
        assertTrue(style is RichSpanStyle.Code, "$style in ${state.toHtml()}")
    }

    @Test
    fun `Enter at the end of a mark in code keeps the code span`() {
        val state = stateOf(inCode, caret = 5)

        state.addTextAfterSelection("\n")
        state.addTextAfterSelection("x")

        assertTrue(state.styleAtCaret() is RichSpanStyle.Code, state.toHtml())
    }

    private val aroundMark = "ab<mark style=\"background-color:#bbf7d0\">cd</mark>ef"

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

    private fun RichTextState.type(text: String) {
        text.forEach { replace(selection, it.toString()) }
    }

    private fun assertSplitKeepsStyles(source: String, tag: String) {
        val state = stateOf(source, caret = 2)

        state.addTextAfterSelection("\n")

        val html = state.toHtml()
        assertEquals(2, state.richParagraphList.size, html)
        assertEquals(2, html.split(tag).size - 1, html)
        assertEquals(2, html.split(exportedMark).size - 1, html)
    }
}
