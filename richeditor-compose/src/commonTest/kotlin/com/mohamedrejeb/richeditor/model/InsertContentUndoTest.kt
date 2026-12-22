package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Inserting HTML or Markdown used to record no undo step, so the next undo took it away for good. */
class InsertContentUndoTest {

    private fun typed(text: String): RichTextState =
        RichTextState().apply { onTextFieldValueChange(TextFieldValue(text, TextRange(text.length))) }

    private fun assertInsertIsOneStep(typedText: String = "Hello", insert: RichTextState.() -> Unit) {
        val state = typed(typedText)
        val before = state.toHtml()

        state.insert()
        val inserted = state.toHtml()
        val insertedText = state.annotatedString.text

        assertTrue(state.history.undo())
        assertEquals(before, state.toHtml(), "one undo removes only what was inserted")

        assertTrue(state.history.redo())
        assertEquals(inserted, state.toHtml(), "redo brings the inserted content back")
        assertEquals(insertedText, state.annotatedString.text)

        assertTrue(state.history.undo())
        assertTrue(state.history.undo())
        assertEquals("", state.annotatedString.text)
        assertFalse(state.history.canUndo)
    }

    @Test
    fun `insertHtml is one undo step`() =
        assertInsertIsOneStep { insertHtml("<b>World</b>", position = 5) }

    @Test
    fun `insertHtml of several paragraphs is one undo step`() =
        assertInsertIsOneStep { insertHtml("<p>one</p><ul><li>two</li></ul><p>three</p>", position = 2) }

    @Test
    fun `insertHtmlAfterSelection is one undo step`() =
        assertInsertIsOneStep { insertHtmlAfterSelection("<b>World</b>") }

    @Test
    fun `insertMarkdown is one undo step`() =
        assertInsertIsOneStep { insertMarkdown("**World**", position = 0) }

    @Test
    fun `insertMarkdown of a code block is one undo step`() =
        assertInsertIsOneStep { insertMarkdown("```kotlin\nval a = 1\n\nval b = 2\n```", position = 5) }

    @Test
    fun `insertMarkdownAfterSelection is one undo step`() =
        assertInsertIsOneStep { insertMarkdownAfterSelection("**World**") }

    @Test
    fun `undo restores the selection the insert collapsed`() {
        val state = typed("Hello")
        state.selection = TextRange(1, 3)

        state.insertHtmlAfterSelection("<b>X</b>")
        state.history.undo()

        assertEquals(TextRange(1, 3), state.selection)
    }

    @Test
    fun `an insert that adds nothing records no undo step`() {
        val state = RichTextState().setText("Hello")

        state.insertHtml("", position = 2)
        state.insertMarkdown("", position = 2)
        state.insertHtmlAfterSelection("")
        state.insertMarkdownAfterSelection("")

        assertEquals("Hello", state.annotatedString.text)
        assertFalse(state.history.canUndo)
    }

    @Test
    fun `an empty code block records an undo step only where it changes something`() {
        val state = RichTextState().setText("Hello")
        state.insertMarkdown("```kotlin\n```", position = 5)
        assertEquals("Hello", state.annotatedString.text)
        assertFalse(state.history.canUndo)

        val empty = RichTextState()
        empty.insertMarkdown("```kotlin\n```", position = 0)
        assertTrue(empty.richParagraphList.single().type is CodeBlock)
        assertTrue(empty.history.undo())
        assertFalse(empty.richParagraphList.single().type is CodeBlock)
    }

    @Test
    fun `typing after an insert is its own undo step`() {
        val state = typed("Hello")
        state.insertMarkdownAfterSelection("**World**")
        val text = state.annotatedString.text
        state.onTextFieldValueChange(TextFieldValue("$text!", TextRange(text.length + 1)))

        state.history.undo()
        assertEquals("HelloWorld", state.annotatedString.text)
        state.history.undo()
        assertEquals("Hello", state.annotatedString.text)
    }

    @Test
    fun `a state without a history records nothing and drops what could be redone`() {
        val state = typed("Hello")
        state.history.undo()
        assertTrue(state.history.canRedo)

        state.history.limit = 0
        state.insertMarkdown("**World**", position = 0)

        assertEquals("World", state.annotatedString.text)
        assertFalse(state.history.canUndo)
        assertFalse(state.history.canRedo)
        assertFalse(state.history.redo())
        assertEquals("World", state.annotatedString.text)
    }

    @Test
    fun `a restored state keeps its history limit`() {
        @Suppress("UNCHECKED_CAST")
        val saver = RichTextState.Saver as Saver<RichTextState, Any>
        val saved = with(saver) { SaverScope { true }.save(RichTextState(historyLimit = 0)) }

        assertEquals(0, saver.restore(checkNotNull(saved))?.history?.limit)
        @Suppress("UNCHECKED_CAST")
        val savedByOlderVersion = (saved as List<Any>).take(3)
        assertEquals(100, saver.restore(savedByOlderVersion)?.history?.limit)
    }

    @Test
    fun `an insert drops what could be redone`() {
        val state = typed("Hello")
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(0, 5))
        state.history.undo()
        assertTrue(state.history.canRedo)

        state.insertHtml("<i>X</i>", position = 5)

        assertFalse(state.history.canRedo)
    }
}
