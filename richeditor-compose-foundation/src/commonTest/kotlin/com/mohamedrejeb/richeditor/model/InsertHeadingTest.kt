package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

/** A heading that was inserted first became large bold text, because its level was dropped. */
class InsertHeadingTest {

    private fun assertInserts(start: String, html: String, position: Int, expected: String) {
        val state = RichTextState().setHtml(start)
        state.insertHtml(html, position)
        assertEquals(RichTextState().setHtml(expected).toHtml(), state.toHtml())

        state.history.undo()
        assertEquals(RichTextState().setHtml(start).toHtml(), state.toHtml())
    }

    @Test
    fun `a heading inserted into an empty document stays a heading`() {
        assertInserts("", "<h2>Title</h2>", 0, "<h2>Title</h2>")
        assertInserts("", "<h1>Title</h1><p>Text</p>", 0, "<h1>Title</h1><p>Text</p>")
    }

    @Test
    fun `a heading inserted into an empty paragraph stays a heading`() =
        assertInserts("<p>One</p><p></p><p>Two</p>", "<h2>Title</h2>", 4, "<p>One</p><h2>Title</h2><p>Two</p>")

    @Test
    fun `a heading inserted into an empty line of a paragraph is written as a heading`() {
        fun assertHtml(start: String, html: String, position: Int, expected: String) {
            val state = RichTextState().setHtml(start)
            state.insertHtml(html, position)
            assertEquals(expected, state.toHtml())
        }
        assertHtml("<p>One<br><br>Two</p>", "<h2>Title</h2>", 4, "<p>One</p><h2>Title</h2><p>Two</p>")
        assertHtml("<p><br>Two</p>", "<h2>Title</h2>", 0, "<h2>Title</h2><p>Two</p>")
        assertHtml("<p>One<br><br>Two</p>", "<h2>a<br>b</h2><p>c</p>", 4, "<p>One</p><h2>a<br>b</h2><p>c<br>Two</p>")
        assertHtml("<p>One<br><br>Two</p>", "<h2>a<br>b</h2>", 4, "<p>One</p><h2>a<br>b</h2><p>Two</p>")
        assertHtml("<p><br>Two</p>", "<h2>a<br>b</h2>", 0, "<h2>a<br>b</h2><p>Two</p>")
        assertHtml("<p>One<br><br>Two</p>", "<h1>a</h1><h2>b</h2>", 4, "<p>One</p><h1>a</h1><h2>b</h2><p>Two</p>")
        assertHtml("<p>One<br><br>Two</p>", "<p>x</p><h2>y</h2>", 4, "<p>One<br>x</p><h2>y</h2><p>Two</p>")
    }

    @Test
    fun `a heading and more inserted before text stays a heading`() =
        assertInserts("<p>end</p>", "<h2>Title</h2><p>Text </p>", 0, "<h2>Title</h2><p>Text end</p>")

    @Test
    fun `inserted Markdown keeps a heading`() {
        val state = RichTextState()
        state.insertMarkdownAfterSelection("## Title\n\nText")
        assertEquals(RichTextState().setMarkdown("## Title\n\nText").toHtml(), state.toHtml())
    }

    @Test
    fun `text that joins a paragraph takes no level from it and gives none`() {
        val state = RichTextState().setHtml("<p>end</p>")
        state.insertHtml("<h2>Title </h2>", 0)
        assertEquals(HeadingStyle.Normal, state.richParagraphList.single().headingStyle)

        state.setHtml("<h2>Title</h2>")
        state.insertHtml("<p>A </p>", 0)
        assertEquals(HeadingStyle.H2, state.richParagraphList.single().headingStyle)
    }

    @Test
    fun `text typed after an inserted heading is part of it`() {
        val state = RichTextState()
        state.insertHtml("<h2>Title</h2>", 0)
        state.selection = TextRange(5)
        state.addTextAfterSelection("s")
        assertEquals("<h2>Titles</h2>", state.toHtml())
    }
}
