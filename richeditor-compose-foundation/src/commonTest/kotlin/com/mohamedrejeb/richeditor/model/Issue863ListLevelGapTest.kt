package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.toTextFieldBuffer
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Issue 863: a list item could end up more than one level deeper than the item above it.
 *
 * Cause: removing a nested item merged or dropped its paragraph and only renumbered ordered
 * items, so the items nested in it kept their level. Backspace on a nested item's marker
 * outdented that item alone, and indenting it again took the items below along, so they went
 * one level deeper on every round.
 *
 * Fix: a removal that crosses a paragraph break or cuts a marker pulls the items nested under
 * the paragraph it ends in back up, keeping their order among themselves.
 */
class Issue863ListLevelGapTest {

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

    private fun RichTextState.listLevels(): List<Int> =
        richParagraphList.map { (it.type as? ConfigurableListLevel)?.level ?: 0 }

    /** Selects from the end of [from] to the end of [to] and deletes the selection. */
    private fun RichTextState.deleteFromEndOf(from: String, to: String) {
        val text = annotatedString.text
        val start = text.indexOf(from) + from.length
        val end = text.indexOf(to) + to.length
        selection = TextRange(start, end)
        imeBatch { replace(start, end, "") }
    }

    private fun RichTextState.placeCaretIn(content: String) {
        selection = TextRange(annotatedString.text.indexOf(content) + 1)
    }

    /** Backspace with the caret in front of [content], which removes the end of its marker. */
    private fun RichTextState.backspaceBefore(content: String) {
        val start = annotatedString.text.indexOf(content)
        selection = TextRange(start)
        imeBatch { replace(start - 1, start, "") }
    }

    @Test
    fun `removing a nested item pulls its children up one level`() {
        val state = RichTextState()
        state.setHtml("<ul><li>a<ul><li>b<ul><li>c</li><li>d</li></ul></li></ul></li></ul>")
        assertEquals(listOf(1, 2, 3, 3), state.listLevels())

        state.deleteFromEndOf("a", "b")

        assertEquals(listOf(1, 2, 2), state.listLevels())
        assertEquals("• a ◦ c ◦ d", state.annotatedString.text)
    }

    @Test
    fun `removing a numbered nested item rebuilds the markers of its children`() {
        val state = RichTextState()
        state.setHtml("<ol><li>one<ol><li>two<ol><li>three</li><li>four</li></ol></li></ol></li></ol>")
        // The marker the second level shows, read from the loaded list.
        val levelTwoMarker = state.annotatedString.text.substringAfter("one ").substringBefore("two")

        state.deleteFromEndOf("one", "two")

        assertEquals(listOf(1, 2, 2), state.listLevels())
        assertEquals(levelTwoMarker, state.annotatedString.text.substringAfter("one ").substringBefore("three"))
    }

    @Test
    fun `removing several levels keeps the nesting among the items left`() {
        val state = RichTextState()
        state.setHtml(
            "<ul><li>a<ul><li>b<ul><li>c<ul><li>x</li></ul></li>" +
                "<li>y<ul><li>z</li></ul></li></ul></li></ul></li></ul>"
        )
        assertEquals(listOf(1, 2, 3, 4, 3, 4), state.listLevels())

        state.deleteFromEndOf("a", "c")

        assertEquals(listOf(1, 2, 2, 3), state.listLevels())
    }

    @Test
    fun `indenting and backspacing a parent does not push its child deeper each round`() {
        val state = RichTextState()
        state.setHtml("<ul><li>a</li><li>b<ul><li>c</li></ul></li></ul>")
        assertEquals(listOf(1, 1, 2), state.listLevels())

        repeat(4) {
            state.placeCaretIn("b")
            state.increaseListLevel()
            state.backspaceBefore("b")
        }

        assertEquals(listOf(1, 1, 2), state.listLevels())
    }

    @Test
    fun `a gap that was loaded is kept as it is`() {
        val state = RichTextState()
        state.setHtml("<ul><li>x</li><li>a<ul><ul><li>c</li></ul></ul></li></ul>")

        assertEquals(listOf(1, 1, 3), state.listLevels())
        assertEquals(listOf(1, 1, 3), RichTextState().apply { setHtml(state.toHtml()) }.listLevels())
    }
}
