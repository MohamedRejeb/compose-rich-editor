package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.toTextFieldBuffer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.FontRunStyle
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Typing or pasting over a non-collapsed selection styles the inserted text from the
 * replaced range's start (the platform typing-attributes convention), not from the
 * character before the caret, and the restyle is part of the same edit so undo/redo
 * see a single entry.
 */
@OptIn(ExperimentalRichTextApi::class)
class RichTextReplaceSelectionInheritanceTest {

    private val redArgb = 0xFFFF0000L

    private fun stateWithRedWorld(): RichTextState {
        val state = RichTextState()
        state.setText("Hello world")
        state.addSpanStyle(SpanStyle(color = Color(redArgb.toInt())), TextRange(6, 11))
        return state
    }

    @Test
    fun `typing over a colored selection inherits the replaced color`() {
        val state = stateWithRedWorld()
        state.selection = TextRange(6, 11)

        state.onTextFieldValueChange(TextFieldValue("Hello X", selection = TextRange(7)))

        assertEquals("Hello X", state.toText())
        assertTrue(
            state.toRichTextDocument().blocks.single().spans
                .any { it is RichTextSpanMark.TextColor && it.range == 6..6 && it.argb == redArgb },
        )
    }

    // A paragraph separator has no style of its own. A selection that starts on one reads
    // the style of the paragraph below, which only applies when the typed text lands there.

    private fun isBoldAt(state: RichTextState, index: Int): Boolean =
        state.toRichTextDocument().blocks.single().spans
            .any { it is RichTextSpanMark.Bold && index in it.range }

    @Test
    fun `typing over a separator after text keeps the style of that text`() {
        val state = RichTextState()
        state.setHtml("<p><b>ab</b></p><p>cd</p>")
        state.selection = TextRange(2, 3)

        state.onTextFieldValueChange(TextFieldValue("abXcd", selection = TextRange(3)))

        assertEquals("abXcd", state.toText())
        assertTrue(isBoldAt(state, 2), "the typed text joins the bold paragraph it lands in")
    }

    @Test
    fun `typing over a separator after an empty paragraph inherits the style below it`() {
        val state = RichTextState()
        state.setHtml("<p></p><p><b>cd</b></p>")
        state.selection = TextRange(0, 1)

        state.onTextFieldValueChange(TextFieldValue("Xcd", selection = TextRange(1)))

        assertEquals("Xcd", state.toText())
        assertTrue(isBoldAt(state, 0), "the typed text lands in the paragraph the style came from")
    }

    @Test
    fun `typing over a selection that starts inside a paragraph keeps its style across the separator`() {
        val state = RichTextState()
        state.setHtml("<p><b>ab</b></p><p>cd</p>")
        state.selection = TextRange(0, 3)

        state.onTextFieldValueChange(TextFieldValue("Xcd", selection = TextRange(1)))

        assertEquals("Xcd", state.toText())
        assertTrue(isBoldAt(state, 0), "the replaced range started in bold text")
    }

    @Test
    fun `typing over a selection does not inherit the style before the caret`() {
        val state = RichTextState()
        state.setText("Hello world")
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(0, 6))
        state.selection = TextRange(6, 11)

        state.onTextFieldValueChange(TextFieldValue("Hello X", selection = TextRange(7)))

        assertEquals("Hello X", state.toText())
        assertTrue(
            state.toRichTextDocument().blocks.single().spans
                .none { it is RichTextSpanMark.Bold && 6 in it.range },
        )
    }

    @Test
    fun `replacement styling is a single undo entry`() {
        val state = stateWithRedWorld()
        val before = state.toRichTextDocument()
        state.selection = TextRange(6, 11)

        state.onTextFieldValueChange(TextFieldValue("Hello X", selection = TextRange(7)))

        state.history.undo()
        assertEquals(before, state.toRichTextDocument())
    }

    @Test
    fun `custom rich span style is inherited when replacing its text`() {
        val state = RichTextState()
        state.setText("Hello world")
        state.addRichSpan(FontRunStyle(slug = "amiri"), TextRange(6, 11))
        state.selection = TextRange(6, 11)

        state.onTextFieldValueChange(TextFieldValue("Hello X", selection = TextRange(7)))

        assertTrue(
            state.toRichTextDocument().blocks.single().spans
                .any { it is RichTextSpanMark.Custom && it.range == 6..6 && it.style == FontRunStyle(slug = "amiri") },
        )
    }

    @Test
    fun `link is not inherited when replacing the whole link`() {
        val state = RichTextState()
        state.setText("Hello world")
        state.addRichSpan(RichSpanStyle.Link(url = "https://example.com"), TextRange(6, 11))
        state.selection = TextRange(6, 11)

        state.onTextFieldValueChange(TextFieldValue("Hello X", selection = TextRange(7)))

        assertTrue(
            state.toRichTextDocument().blocks.single().spans
                .none { it is RichTextSpanMark.Link },
        )
    }

    @Test
    fun `plain paste over a styled selection inherits the replaced style`() {
        val state = stateWithRedWorld()
        state.selection = TextRange(6, 11)

        state.onTextFieldValueChange(TextFieldValue("Hello pasted", selection = TextRange(12)))

        assertEquals("Hello pasted", state.toText())
        assertTrue(
            state.toRichTextDocument().blocks.single().spans
                .any { it is RichTextSpanMark.TextColor && it.range == 6..11 && it.argb == redArgb },
        )
    }

    @Test
    fun `IME rewrite of a styled word with a collapsed caret inherits the first replaced character`() {
        val state = stateWithRedWorld()
        imeRewriteWorld(state, "World")

        assertEquals("Hello World", state.toText())
        assertTrue((6..10).all { state.isRedAt(it) })
    }

    @Test
    fun `IME rewrite does not inherit the style before the replaced word`() {
        val state = RichTextState()
        state.setText("Hello world")
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(0, 6))
        imeRewriteWorld(state, "World")

        assertTrue(
            state.toRichTextDocument().blocks.single().spans
                .none { it is RichTextSpanMark.Bold && 6 in it.range },
        )
    }

    @Test
    fun `IME rewrite inherits the custom rich span style of the replaced word`() {
        val state = RichTextState()
        state.setText("Hello world")
        state.addRichSpan(FontRunStyle(slug = "amiri"), TextRange(6, 11))
        imeRewriteWorld(state, "World")

        assertTrue(
            (6..10).all { index ->
                state.toRichTextDocument().blocks.single().spans.any {
                    it is RichTextSpanMark.Custom && index in it.range && it.style == FontRunStyle(slug = "amiri")
                }
            },
        )
    }

    @Test
    fun `IME rewrite restyling is a single undo entry`() {
        val state = stateWithRedWorld()
        val before = state.toRichTextDocument()
        imeRewriteWorld(state, "World")
        val after = state.toRichTextDocument()

        state.history.undo()
        assertEquals(before, state.toRichTextDocument())
        state.history.redo()
        assertEquals(after, state.toRichTextDocument())
    }

    /**
     * An autocorrect as Gboard sends it: the caret stays collapsed after "world" while the
     * IME composes it, then commits [replacement] in its place.
     */
    private fun imeRewriteWorld(state: RichTextState, replacement: String) {
        state.selection = TextRange(11)
        state.onTextFieldValueChange(
            TextFieldValue("Hello world", selection = TextRange(11), composition = TextRange(6, 11)),
        )
        state.onTextFieldValueChange(
            TextFieldValue("Hello $replacement", selection = TextRange(6 + replacement.length)),
        )
    }

    // An edit that also rewrites the text around it (a list prefix dropped, a list left) moves
    // the inserted text, so the range captured before the edit no longer names it.

    @Test
    fun `enter over a bold list item does not style the paragraph below`() {
        val state = RichTextState()
        state.setHtml("<ul><li><b>Item</b></li></ul><p>Next line</p>")
        state.selection = TextRange(2, 6)

        val buffer = state.textFieldState.toTextFieldBuffer()
        buffer.replace(2, 6, "\n")
        state.applyChangeList(buffer)

        assertTrue(state.toHtml().endsWith("<p>Next line</p>"), state.toHtml())
    }

    @Test
    fun `enter over a bold selection through the text field value bridge does not style the paragraph below`() {
        val state = RichTextState()
        state.setHtml("<ul><li><b>Item</b></li></ul><p>Next line</p>")
        state.selection = TextRange(2, 6)

        state.onTextFieldValueChange(TextFieldValue("\u2022 \n Next line", selection = TextRange(3)))

        assertTrue(state.toHtml().endsWith("<p>Next line</p>"), state.toHtml())
    }

    private fun RichTextState.isRedAt(index: Int): Boolean =
        toRichTextDocument().blocks.single().spans
            .any { it is RichTextSpanMark.TextColor && index in it.range && it.argb == redArgb }
}
