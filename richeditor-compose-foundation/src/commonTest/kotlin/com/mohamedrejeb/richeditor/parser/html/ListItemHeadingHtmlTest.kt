package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

/** A heading in a list item was written without its tag and without its size, so it became plain text. */
class ListItemHeadingHtmlTest {

    private fun assertLooksLikeH1(state: RichTextState) {
        val loaded = RichTextState().setHtml(state.toHtml())
        assertEquals(state.annotatedString.text, loaded.annotatedString.text)
        val style = loaded.getSpanStyle(TextRange(loaded.annotatedString.text.indexOf("Title"), loaded.annotatedString.text.length))
        assertEquals(2.em, style.fontSize, state.toHtml())
        assertEquals(FontWeight.Bold, style.fontWeight, state.toHtml())
    }

    @Test
    fun `a heading in a list item from Markdown keeps its look`() {
        assertLooksLikeH1(RichTextState().setMarkdown("- # Title"))
        assertLooksLikeH1(RichTextState().setMarkdown("1. # Title"))
    }

    @Test
    fun `a list item made a heading keeps its look`() {
        val state = RichTextState().setHtml("<ul><li>Title</li></ul>")
        state.selection = TextRange(state.annotatedString.text.length)
        state.setHeadingStyle(HeadingStyle.H1)
        assertLooksLikeH1(state)
    }

    /** The JVM writes `2.0em` where JavaScript writes `2em`. */
    private fun withWholeNumbers(html: String) = html.replace(".0em", "em")

    @Test
    fun `the look of a list item heading is written as styles`() {
        val item = "<li><span style=\"font-size: 2em;\"><b>Title</b></span></li>"
        assertEquals("<ul>$item</ul>", withWholeNumbers(RichTextState().setMarkdown("- # Title").toHtml()))

        val state = RichTextState().setHtml("<ul><li>Title<br>Title</li></ul>")
        state.selection = TextRange(0, state.annotatedString.text.length)
        state.setHeadingStyle(HeadingStyle.H1)
        assertEquals(2, withWholeNumbers(state.toHtml()).split("2em").size - 1, state.toHtml())
    }

    @Test
    fun `a heading outside a list still leaves its look to the tag`() {
        assertEquals("<h1>Title</h1>", RichTextState().setMarkdown("# Title").toHtml())
        assertEquals("<h2>a<br>b</h2>", RichTextState().setHtml("<h2>a<br>b</h2>").toHtml())
    }
}
