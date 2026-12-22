package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.toTextFieldBuffer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.applyChangeList
import com.mohamedrejeb.richeditor.model.reconcileBufferWithModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Issue #886: `font-family` must survive an HTML import and export.
 */
class HtmlFontFamilyRoundTripTest {

    private val sample =
        """<p><span style="font-family: Times New Roman">Serif</span> and """ +
            """<span style="font-family: Arial; font-size: 18px">sans</span></p>"""

    private fun count(text: String, part: String): Int =
        text.windowed(part.length).count { it == part }

    // AC1, AC2
    @Test
    fun `sample families are kept on import and written on export`() {
        val state = RichTextState()
        state.setHtml(sample)
        val html = state.toHtml()

        assertTrue(html.contains("font-family: Times New Roman"), html)
        assertTrue(html.contains("font-family: Arial"), html)
        assertEquals(2, count(html, "font-family"), html)
    }

    // AC2: family sits next to the font size in the same style attribute
    @Test
    fun `font-family is written in the same style attribute as font-size`() {
        val state = RichTextState()
        state.setHtml(sample)
        val html = state.toHtml()

        val styleAttrs = Regex("""style="([^"]*)"""").findAll(html).map { it.groupValues[1] }.toList()
        assertTrue(
            styleAttrs.any { it.contains("font-family: Arial") && it.contains("font-size: 18.0px") },
            html,
        )
    }

    // AC3
    @Test
    fun `unknown family is kept and does not set a Compose family`() {
        val state = RichTextState()
        state.setHtml("""<p><span style="font-family: Nonexistent Font">text</span></p>""")

        state.selection = TextRange(1)
        assertNull(state.currentSpanStyle.fontFamily)
        assertTrue(state.toHtml().contains("font-family: Nonexistent Font"), state.toHtml())
    }

    // AC4
    @Test
    fun `spans without font-family are unchanged`() {
        val state = RichTextState()
        state.setHtml("""<p><span style="font-size: 18px">sans</span></p>""")
        val html = state.toHtml()

        assertFalse(html.contains("font-family"), html)
        assertEquals("""<p><span style="font-size: 18.0px;">sans</span></p>""", html)
    }

    // AC5
    @Test
    fun `a family list is exported whole`() {
        val state = RichTextState()
        state.setHtml("""<p><span style="font-family: JetBrains Mono,monospace">code</span></p>""")

        assertTrue(state.toHtml().contains("font-family: JetBrains Mono,monospace"), state.toHtml())
    }

    // AC6
    @Test
    fun `monospace imports as the Compose generic and exports as monospace`() {
        val state = RichTextState()
        state.setHtml("""<p><span style="font-family: monospace">code</span></p>""")

        state.selection = TextRange(1)
        assertEquals(FontFamily.Monospace, state.currentSpanStyle.fontFamily)
        assertTrue(state.toHtml().contains("font-family: monospace"), state.toHtml())
    }

    // AC7: style toggle keeps the opaque family
    @Test
    fun `a style toggle keeps the opaque family`() {
        val state = RichTextState()
        state.setHtml("""<p><span style="font-family: Arial">abcdef</span></p>""")

        state.selection = TextRange(2, 4)
        state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))

        val html = state.toHtml()
        assertTrue(html.contains("<b>cd</b>"), html)
        // The family stays on the span that wraps the whole text; the toggled part inherits it.
        assertEquals(1, count(html, "font-family: Arial"), html)
        assertTrue(html.indexOf("font-family: Arial") < html.indexOf("<b>"), html)
        assertEquals("abcdef", Regex("<[^>]*>").replace(html, ""), html)
    }

    // AC7: adjacent spans with different families are not merged
    @Test
    fun `adjacent spans with different families stay separate after an edit`() {
        val state = RichTextState()
        state.setHtml(
            """<p><span style="font-family: Arial">abc</span>""" +
                """<span style="font-family: Georgia">def</span></p>""",
        )

        state.selection = TextRange(0, 6)
        state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))

        val html = state.toHtml()
        assertTrue(html.contains("font-family: Arial"), html)
        assertTrue(html.contains("font-family: Georgia"), html)
        assertTrue(html.indexOf("abc") < html.indexOf("font-family: Georgia"), html)
        assertTrue(html.indexOf("font-family: Arial") < html.indexOf("abc"), html)
    }

    private fun RichTextState.imeBatch(edit: TextFieldBuffer.() -> Unit) {
        val buffer = textFieldState.toTextFieldBuffer()
        buffer.edit()
        applyChangeList(buffer)
        reconcileBufferWithModel(buffer)
        val text = buffer.asCharSequence().toString()
        val selection = buffer.selection
        pendingSelectionDuringSync = null
        setTextFieldStateFromValue(text, selection)
        handleSelectionChanged(textFieldState.selection, fromGestureObserver = true)
    }

    private fun splitAt(html: String, at: Int): String {
        val state = RichTextState()
        state.setHtml(html)
        state.selection = TextRange(at)
        state.imeBatch {
            replace(at, at, "\n")
            selection = TextRange(at + 1)
        }
        return state.toHtml()
    }

    // AC7: Enter in the middle of a span keeps the family on both paragraphs
    @Test
    fun `splitting a paragraph in the middle of a span keeps the opaque family on both halves`() {
        val html = splitAt("""<p><span style="font-family: Arial">abcdef</span></p>""", 3)

        assertEquals(2, count(html, "font-family: Arial"), html)
        assertEquals(2, count(html, "<p"), html)
        assertEquals("abcdef", Regex("<[^>]*>").replace(html, ""), html)
    }

    private fun typeOver(html: String, from: Int, to: Int, typed: String): String {
        val state = RichTextState()
        state.setHtml(html)
        state.selection = TextRange(from, to)
        state.imeBatch {
            replace(from, to, typed)
            selection = TextRange(from + typed.length)
        }
        return state.toHtml()
    }

    // AC7: typing over a selection starting in a later span inherits that span's family
    @Test
    fun `typing over a selection keeps the family of the first replaced character`() {
        val html = typeOver(
            """<p><span style="font-family: Arial">abc</span>""" +
                """<span style="font-family: Georgia">def</span></p>""",
            from = 3,
            to = 5,
            typed = "X",
        )

        assertEquals("abcXf", Regex("<[^>]*>").replace(html, ""), html)
        val georgia = html.indexOf("font-family: Georgia")
        assertTrue(georgia >= 0, html)
        assertTrue(html.indexOf("font-family: Arial") < html.indexOf("abc"), html)
        assertTrue(georgia < html.indexOf("X"), html)
        assertTrue(html.indexOf("abc") < georgia, html)
    }

    // AC7 control: typing over a selection inside one family keeps it
    @Test
    fun `typing over a selection inside one family keeps that family once`() {
        val html = typeOver(
            """<p><span style="font-family: Arial">abcdef</span></p>""",
            from = 2,
            to = 4,
            typed = "X",
        )

        assertEquals("abXef", Regex("<[^>]*>").replace(html, ""), html)
        assertEquals(1, count(html, "font-family: Arial"), html)
        assertTrue(html.indexOf("font-family: Arial") < html.indexOf("abXef".take(2)), html)
    }

    private class StyledChar(val char: Char, val family: String?, val style: SpanStyle)

    /** The effective opaque family and span style of every character of the span tree. */
    private fun RichTextState.styledChars(): List<StyledChar> {
        val result = mutableListOf<StyledChar>()

        fun visit(span: RichSpan) {
            span.text.forEach { result.add(StyledChar(it, span.fullCssFontFamily, span.fullSpanStyle)) }
            span.children.forEach(::visit)
        }

        richParagraphList.forEach { paragraph -> paragraph.children.forEach(::visit) }
        return result
    }

    private fun reimported(html: String): List<StyledChar> {
        val state = RichTextState()
        state.setHtml(html)
        return state.styledChars()
    }

    // AC8: typing over a selection starting in text without a family gives no family
    @Test
    fun `typing over a selection starting outside a family gives the typed text no family`() {
        val html = typeOver(
            """<p><span style="font-family: Arial">abc</span>def</p>""",
            from = 3,
            to = 5,
            typed = "X",
        )
        val chars = reimported(html)

        assertEquals("abcXf", chars.map { it.char }.joinToString(""), html)
        assertEquals(listOf("Arial", "Arial", "Arial", null, null), chars.map { it.family }, html)
        assertEquals(1, count(html, "font-family"), html)
    }

    // AC8: the family is cleared even when it is inherited through a nested tree
    @Test
    fun `typing over a selection after a nested family span gives the typed text no family`() {
        val html = typeOver(
            """<p><span style="font-family: Arial">ab<b>c</b></span>def</p>""",
            from = 3,
            to = 5,
            typed = "X",
        )
        val chars = reimported(html)

        assertEquals("abcXf", chars.map { it.char }.joinToString(""), html)
        assertEquals(listOf("Arial", "Arial", "Arial", null, null), chars.map { it.family }, html)
        assertEquals(
            listOf(null, null, FontWeight.Bold, null, null),
            chars.map { it.style.fontWeight },
            html,
        )
    }

    // AC9: setting the family on the typed text keeps its letter-spacing
    @Test
    fun `typing over a selection keeps the letter-spacing together with the family`() {
        val state = RichTextState()
        state.setHtml(
            """<p><span style="font-family: Arial">abc</span>""" +
                """<span style="font-family: Georgia; letter-spacing: 2px">def</span></p>""",
        )
        state.selection = TextRange(3, 5)
        state.imeBatch {
            replace(3, 5, "X")
            selection = TextRange(4)
        }
        val chars = state.styledChars()

        assertEquals("abcXf", chars.map { it.char }.joinToString(""))
        assertEquals(
            listOf("Arial", "Arial", "Arial", "Georgia", "Georgia"),
            chars.map { it.family },
        )
        assertEquals(2.sp, chars[4].style.letterSpacing)
        assertEquals(2.sp, chars[3].style.letterSpacing)
        assertEquals(2.sp, state.currentSpanStyle.letterSpacing)
        assertEquals(chars.map { it.family }, reimported(state.toHtml()).map { it.family })
    }

    // AC7: siblings moved to the new paragraph keep the family inherited from their old parent
    @Test
    fun `splitting a paragraph keeps the family on moved sibling spans`() {
        val html = splitAt("""<p><span style="font-family: Arial"><b>ab</b>cd</span></p>""", 1)

        val secondParagraph = html.substring(html.lastIndexOf("<p"))
        assertTrue(secondParagraph.contains("font-family: Arial"), html)
        assertTrue(secondParagraph.indexOf("font-family: Arial") < secondParagraph.indexOf("cd"), html)
        assertEquals("abcd", Regex("<[^>]*>").replace(html, ""), html)
    }
}
