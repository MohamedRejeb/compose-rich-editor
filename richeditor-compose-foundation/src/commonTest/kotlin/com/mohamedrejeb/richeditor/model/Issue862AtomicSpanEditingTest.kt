package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.toTextFieldBuffer
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Issue 862: a span whose style is atomic (a mention token, an app-defined style) was edited one
 * character at a time. Backspace shortened its text and left the style on what remained, and
 * since Markdown writes the label kept in the token style, the export still showed the whole
 * token. The caret could also rest inside the span and a selection could cut through it.
 *
 * Fix: every edit and every selection is moved off the inside of atomic spans. A removal that
 * cuts into one takes all of it, text aimed inside lands at an edge with the caret after it, a
 * caret inside goes to an edge and a selection grows to cover the span.
 */
@OptIn(ExperimentalRichTextApi::class)
class Issue862AtomicSpanEditingTest {

    private val alice = "[@alice](trigger:mention:u1)"
    private val bob = "[@bob](trigger:mention:u2)"

    private fun mentionState(markdown: String = "Hi $alice there"): RichTextState =
        RichTextState().apply {
            registerTrigger(Trigger(id = "mention", char = '@'))
            setMarkdown(markdown)
        }

    private fun RichTextState.rangeOf(label: String, from: Int = 0): TextRange {
        val start = annotatedString.text.indexOf(label, from)
        assertTrue(start >= 0, "$label is not in ${annotatedString.text}")
        return TextRange(start, start + label.length)
    }

    private fun RichTextState.hasToken(): Boolean = "trigger:" in toMarkdown()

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

    private fun RichTextState.backspaceAt(offset: Int) {
        selection = TextRange(offset)
        imeBatch {
            replace(offset - 1, offset, "")
            selection = TextRange(offset - 1)
        }
    }

    private fun RichTextState.forwardDeleteAt(offset: Int) {
        selection = TextRange(offset)
        imeBatch {
            replace(offset, offset + 1, "")
            selection = TextRange(offset)
        }
    }

    /** A selection the text field made on its own, as the selection observer reports it. */
    private fun RichTextState.fieldMovesSelectionTo(target: TextRange) {
        setTextFieldStateFromValue(annotatedString.text, target)
        handleSelectionChanged(textFieldState.selection, fromGestureObserver = true)
    }

    @Test
    fun `backspace at the end of a token removes the whole token`() {
        val state = mentionState()

        state.backspaceAt(state.rangeOf("@alice").max)

        assertEquals("Hi  there", state.annotatedString.text)
        assertFalse(state.hasToken(), state.toMarkdown())
        assertEquals(TextRange(3), state.selection)
    }

    @Test
    fun `forward delete at the start of a token removes the whole token`() {
        val state = mentionState()

        state.forwardDeleteAt(state.rangeOf("@alice").min)

        assertEquals("Hi  there", state.annotatedString.text)
        assertFalse(state.hasToken(), state.toMarkdown())
        assertEquals(TextRange(3), state.selection)
    }

    @Test
    fun `a caret set inside a token moves to its nearer edge`() {
        val state = mentionState()
        val token = state.rangeOf("@alice")

        state.selection = TextRange(token.min + 2)
        assertEquals(TextRange(token.min), state.selection)

        state.selection = TextRange(token.max - 2)
        assertEquals(TextRange(token.max), state.selection)
    }

    @Test
    fun `text an edit aims inside a token lands at an edge with the caret after it`() {
        val state = mentionState()
        val token = state.rangeOf("@alice")
        state.selection = TextRange(token.max)

        // An input method that still holds a caret inside the token.
        state.imeBatch {
            replace(token.max - 2, token.max - 2, "x")
            selection = TextRange(token.max - 1)
        }

        assertEquals("Hi @alicex there", state.annotatedString.text)
        assertEquals(TextRange(token.max + 1), state.selection)
        assertTrue(alice in state.toMarkdown(), state.toMarkdown())
    }

    @Test
    fun `a selection that cuts through a token grows to cover it`() {
        val state = mentionState()
        val token = state.rangeOf("@alice")

        state.selection = TextRange(token.min + 2, token.max + 3)
        assertEquals(TextRange(token.min, token.max + 3), state.selection)

        state.selection = TextRange(token.max + 3, token.min + 2)
        assertEquals(TextRange(token.max + 3, token.min), state.selection)

        state.selection = TextRange(token.min + 2, token.min + 4)
        assertEquals(TextRange(token.min, token.max), state.selection)
    }

    @Test
    fun `a caret that steps into a token goes on to its far edge`() {
        val state = mentionState()
        val token = state.rangeOf("@alice")
        state.selection = TextRange(token.min)

        state.fieldMovesSelectionTo(TextRange(token.min + 1))
        assertEquals(TextRange(token.max), state.selection)

        state.fieldMovesSelectionTo(TextRange(token.max - 1))
        assertEquals(TextRange(token.min), state.selection)
    }

    @Test
    fun `a selection edge that steps back into a token shrinks across it`() {
        val state = mentionState()
        val token = state.rangeOf("@alice")
        state.selection = TextRange(token.min, token.max)

        state.fieldMovesSelectionTo(TextRange(token.min, token.max - 1))

        assertEquals(TextRange(token.min), state.selection)
    }

    @Test
    fun `undo brings back the whole token after backspace removed it`() {
        val state = mentionState()
        val before = state.annotatedString.text
        state.backspaceAt(state.rangeOf("@alice").max)

        state.history.undo()

        assertEquals(before, state.annotatedString.text)
        assertTrue(alice in state.toMarkdown(), state.toMarkdown())
    }

    @Test
    fun `backspace removes a token that ends the document`() {
        val state = mentionState("Hi $alice")
        val token = state.rangeOf("@alice")

        state.backspaceAt(token.max)

        assertEquals("Hi ", state.annotatedString.text)
        assertFalse(state.hasToken(), state.toMarkdown())
        assertEquals(TextRange(token.min), state.selection)
    }

    @Test
    fun `forward delete removes a token that starts the document`() {
        val state = mentionState("$alice hi")

        state.forwardDeleteAt(0)

        assertEquals(" hi", state.annotatedString.text)
        assertFalse(state.hasToken(), state.toMarkdown())
        assertEquals(TextRange(0), state.selection)
    }

    @Test
    fun `forward delete of a token alone in its paragraph leaves no empty token behind`() {
        val state = mentionState(alice)

        state.forwardDeleteAt(0)

        assertEquals("", state.annotatedString.text)
        assertFalse(state.hasToken(), state.toMarkdown())
    }

    @Test
    fun `backspace after two different tokens removes only the last one`() {
        val state = mentionState("$alice$bob")
        val second = state.rangeOf("@bob")

        state.backspaceAt(second.max)

        assertEquals("@alice", state.annotatedString.text)
        assertTrue("trigger:mention:u1" in state.toMarkdown(), state.toMarkdown())
        assertFalse("trigger:mention:u2" in state.toMarkdown(), state.toMarkdown())
    }

    @Test
    fun `backspace after two equal tokens removes only the last one`() {
        val state = mentionState("$alice$alice x")
        val second = state.rangeOf("@alice", from = 1)
        // An edit elsewhere rebuilds the text, which used to merge the two equal tokens into one.
        state.imeBatch {
            val end = state.annotatedString.text.length
            replace(end, end, "y")
        }

        state.backspaceAt(second.max)

        assertEquals("@alice xy", state.annotatedString.text)
        assertTrue(state.hasToken(), state.toMarkdown())
    }

    @Test
    fun `a replacement that cuts into a token replaces the whole token`() {
        val state = mentionState()
        val token = state.rangeOf("@alice")
        state.selection = TextRange(token.max)

        // An autocorrect rewriting the word inside the token.
        state.imeBatch {
            replace(token.min + 1, token.max, "Alicia")
            selection = TextRange(token.min + 7)
        }

        assertEquals("Hi Alicia there", state.annotatedString.text)
        assertFalse(state.hasToken(), state.toMarkdown())
    }

    @Test
    fun `typing next to a token still leaves it whole`() {
        val state = mentionState()
        val token = state.rangeOf("@alice")
        state.selection = TextRange(token.max)

        state.imeBatch {
            replace(token.max, token.max, "!")
            selection = TextRange(token.max + 1)
        }

        assertEquals("Hi @alice! there", state.annotatedString.text)
        assertTrue(alice in state.toMarkdown(), state.toMarkdown())
    }
}
