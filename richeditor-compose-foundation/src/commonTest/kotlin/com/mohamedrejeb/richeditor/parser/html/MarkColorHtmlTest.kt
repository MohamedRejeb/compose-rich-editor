package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MarkColorHtmlTest {

    private val green = Color(0xFFBBF7D0)

    private fun stateOf(html: String) = RichTextState().apply { setHtml(html) }

    private fun backgrounds(state: RichTextState): Set<Color> =
        state.annotatedString.spanStyles
            .map { it.item.background }
            .filter { it != Color.Unspecified }
            .toSet()

    // AC1
    @Test
    fun `mark inline background is imported`() {
        val state = stateOf("<p><mark style=\"background-color:#bbf7d0\">x</mark></p>")
        assertEquals(setOf(green), backgrounds(state))
    }

    // AC2
    @Test
    fun `mark data-color only is imported`() {
        val state = stateOf("<p><mark data-color=\"#bbf7d0\">x</mark></p>")
        assertEquals(setOf(green), backgrounds(state))
    }

    // AC2
    @Test
    fun `inline style wins over data-color`() {
        val state = stateOf(
            "<p><mark data-color=\"#ff0000\" style=\"background-color:#bbf7d0\">x</mark></p>"
        )
        assertEquals(setOf(green), backgrounds(state))
    }

    // AC3, AC5
    @Test
    fun `issue sample round trips with exact mark string and span unchanged`() {
        val html = stateOf(
            "<p><mark data-color=\"#bbf7d0\" style=\"background-color: #bbf7d0; color: inherit\">green mark</mark>" +
                " and <span style=\"background-color: #bbf7d0\">green span</span></p>"
        ).toHtml()
        assertTrue(
            html.contains("<mark data-color=\"#bbf7d0\" style=\"background-color: #bbf7d0\">green mark</mark>"),
            html,
        )
        assertTrue(html.contains("<span style=\"background: rgba(187, 247, 208, 1.0);\">green span</span>"), html)
    }

    // AC3 alpha format; round trip stable
    @Test
    fun `translucent mark exports rgba style and 8 digit data-color and is stable`() {
        val first = stateOf(
            "<p><mark style=\"background-color: rgba(187, 247, 208, 0.5)\">x</mark></p>"
        ).toHtml()
        assertTrue(first.startsWith("<p><mark data-color=\"#"), first)
        assertTrue(Regex("data-color=\"#[0-9a-f]{8}\"").containsMatchIn(first), first)
        assertTrue(first.contains("rgba("), first)
        assertEquals(first, stateOf(first).toHtml())
    }

    // AC4
    @Test
    fun `mark without color stays yellow plain mark`() {
        val state = stateOf("<p><mark>x</mark></p>")
        assertEquals(setOf(Color.Yellow), backgrounds(state))
        assertEquals("<p><mark>x</mark></p>", state.toHtml())
    }

    // AC6
    @Test
    fun `span with exact yellow exports as mark`() {
        val html = stateOf("<p><span style=\"background-color: #ffff00\">x</span></p>").toHtml()
        assertEquals("<p><mark>x</mark></p>", html)
    }

    // AC7
    @Test
    fun `mark with white or transparent or invalid color is plain yellow mark`() {
        listOf(
            "<mark style=\"background-color:#ffffff\">x</mark>",
            "<mark style=\"background-color:rgba(0, 0, 0, 0)\">x</mark>",
            "<mark style=\"background-color:notacolor\">x</mark>",
            "<mark data-color=\"#ffffff\">x</mark>",
            "<mark data-color=\"#00000000\">x</mark>",
            "<mark data-color=\"garbage\">x</mark>",
            // An unusable inline background wins over data-color, so the mark stays yellow (AC2, AC7).
            "<mark style=\"background-color:#fff\" data-color=\"#ff0000\">x</mark>",
            "<mark style=\"background-color:rgba(0, 0, 0, 0)\" data-color=\"#ff0000\">x</mark>",
            "<mark style=\"background-color:notacolor\" data-color=\"#ff0000\">x</mark>",
        ).forEach { mark ->
            val state = stateOf("<p>$mark</p>")
            assertEquals(setOf(Color.Yellow), backgrounds(state), mark)
            assertEquals("<p><mark>x</mark></p>", state.toHtml(), mark)
        }
    }

    @Test
    fun `a line break inside a colored mark keeps the mark on both lines`() {
        val html = stateOf("<p><mark style=\"background-color:#bbf7d0\">a<br>b</mark></p>").toHtml()
        val mark = "<mark data-color=\"#bbf7d0\" style=\"background-color: #bbf7d0\">"
        assertTrue("${mark}a</mark>" in html && "${mark}b</mark>" in html, html)
    }

    @Test
    fun `mark color without spaces or with 8 digits is imported`() {
        listOf(
            "style=\"background-color:rgb(187,247,208)\"" to green,
            "data-color=\"rgb(187,247,208)\"" to green,
            "style=\"background-color:#bbf7d080\"" to Color(187, 247, 208, 128),
            "data-color=\"#bbf7d080\"" to Color(187, 247, 208, 128),
            "style=\"background-color:hsl(142, 77%, 85%)\"" to Color.Yellow,
        ).forEach { (attribute, color) ->
            assertEquals(setOf(color), backgrounds(stateOf("<p><mark $attribute>x</mark></p>")), attribute)
        }
    }

    @Test
    fun `an almost transparent mark does not come back yellow`() {
        val html = stateOf("<p><mark data-color=\"#bbf7d001\">x</mark></p>").toHtml()
        assertFalse(Color.Yellow in backgrounds(stateOf(html)), html)
    }

    @Test
    fun `cleared highlight does not come back yellow`() {
        listOf(Color.White, Color.Transparent).forEach { cleared ->
            val state = stateOf("<p><mark style=\"background-color:#bbf7d0\">x</mark></p>")
            state.addSpanStyle(SpanStyle(background = cleared), TextRange(0, 1))

            val html = state.toHtml()

            assertFalse(html.contains("<mark"), html)
            assertFalse(Color.Yellow in backgrounds(stateOf(html)), html)
        }
    }

    // AC8
    @Test
    fun `mark with explicit yellow is plain mark`() {
        listOf(
            "<mark style=\"background-color:#ffff00\">x</mark>",
            "<mark data-color=\"#ffff00\" style=\"background-color:yellow\">x</mark>",
        ).forEach { mark ->
            val html = stateOf("<p>$mark</p>").toHtml()
            assertEquals("<p><mark>x</mark></p>", html, mark)
            assertFalse(html.contains("data-color"), html)
        }
    }
}
