package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

/** Removing a style from text whose span holds a link or code moved text in front of it, or into the link. */
class RemoveStyleAroundChildrenTest {

    private val bold = SpanStyle(fontWeight = FontWeight.Bold)
    private val heading = "<h1>Hello <a href=\"https://a.b\">link</a> <code>c</code> end</h1>"

    /** What each character is: its text, link, code, bold and italic. */
    private fun RichTextState.characters(): List<String> =
        richParagraphList.flatMap { paragraph -> paragraph.children.flatMap { charactersOf(it, emptySet()) } }

    private fun charactersOf(span: RichSpan, outer: Set<String>): List<String> {
        val full = span.fullSpanStyle
        val marks = outer + when (val style = span.richSpanStyle) {
            is RichSpanStyle.Link -> setOf("link ${style.url}")
            is RichSpanStyle.Code -> setOf("code")
            else -> emptySet()
        }
        val styles = listOfNotNull(
            "bold".takeIf { full.fontWeight == FontWeight.Bold },
            "italic".takeIf { full.fontStyle == FontStyle.Italic },
        )
        return span.text.map { "$it ${marks.sorted()} $styles" } + span.children.flatMap { charactersOf(it, marks) }
    }

    /** Removes bold from every range of [html] and checks that nothing else changes. */
    private fun assertOnlyBoldChanges(html: String) {
        val before = RichTextState().setHtml(html)
        val text = before.annotatedString.text
        for (start in text.indices) for (end in start + 1..text.length) {
            val state = RichTextState().setHtml(html)
            state.removeSpanStyle(bold, TextRange(start, end))

            val expected = before.characters().mapIndexed { index, character ->
                if (index in start until end) character.replace("bold, ", "").replace("bold", "") else character
            }
            assertEquals(expected, state.characters(), "$html without bold in $start..$end")
            assertEquals(text, state.annotatedString.text)
        }
    }

    @Test
    fun `text loses bold in a heading with a link and code`() = assertOnlyBoldChanges(heading)

    @Test
    fun `text loses bold around a link and code`() =
        assertOnlyBoldChanges("<p>a <b>bc <a href=\"https://a.b\">de</a> <code>f</code> <i>g</i> h</b> i</p>")

    @Test
    fun `text loses bold inside a link`() {
        assertOnlyBoldChanges("<p><b>a <a href=\"https://a.b\">b<i>c</i>d</a> e</b></p>")
        assertOnlyBoldChanges("<p><b>a <a href=\"https://a.b\">b<code>c</code>d</a> e</b></p>")
        assertOnlyBoldChanges("<p><a href=\"https://a.b\">a<b>b<i>c</i> d</b> e</a> f</p>")
    }

    @Test
    fun `typing without bold in a heading keeps the text in order`() {
        for (caret in 0..6) {
            val state = RichTextState().setHtml(heading)
            val text = state.annotatedString.text
            state.selection = TextRange(caret)
            state.toggleSpanStyle(bold)
            val typed = text.substring(0, caret) + "X" + text.substring(caret)
            state.onTextFieldValueChange(TextFieldValue(typed, TextRange(caret + 1)))

            assertEquals(typed, state.annotatedString.text)
            assertEquals(typed, state.characters().joinToString("") { it.take(1) })
        }
    }

    @Test
    fun `text loses bold when its list marker is selected with it`() {
        val state = RichTextState().setHtml("<ol><li><b>one <a href=\"https://a.b\">two</a> three</b></li></ol>")
        val text = state.annotatedString.text
        state.removeSpanStyle(bold, TextRange(0, text.indexOf("two")))
        assertEquals(text, state.annotatedString.text)
        assertEquals(
            RichTextState().setHtml("<ol><li>one <b><a href=\"https://a.b\">two</a> three</b></li></ol>").characters(),
            state.characters(),
        )
    }

    @Test
    fun `a toggle in a heading can be toggled back`() {
        val state = RichTextState().setHtml(heading)
        val html = state.toHtml()
        state.selection = TextRange(0, 5)
        state.toggleSpanStyle(bold)
        state.toggleSpanStyle(bold)
        assertEquals(html, state.toHtml())
    }
}
