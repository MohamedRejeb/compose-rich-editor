package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ListMarkerRemovalTest {

    private fun RichTextState.delete(start: Int, end: Int) = onTextFieldValueChange(
        TextFieldValue(textFieldValue.text.removeRange(start, end), selection = TextRange(start)),
    )

    @Test
    fun removingAPartOfALongMarkerOfAnEmptyItemLeavesTheList() {
        val state = RichTextState().setHtml("<p>xy</p><ol start=\"10\"><li></li></ol>")
        assertEquals("xy 10. ", state.textFieldValue.text)

        state.selection = TextRange(6)
        state.delete(5, 6)

        assertEquals("xy ", state.textFieldValue.text)
        assertEquals(TextRange(3), state.selection)
    }

    @Test
    fun removingAPartOfTheMarkerOfANestedItemKeepsTheCaretInTheItem() {
        val state = RichTextState().setHtml("<ul><li>k<ol><li>ab</li></ol></li></ul>")
        assertEquals("• k i. ab", state.textFieldValue.text)

        state.selection = TextRange(6)
        state.delete(5, 6)

        assertEquals("• k 1. ab", state.textFieldValue.text)
        assertEquals(TextRange(7), state.selection)
    }

    /** The marker can be the same at both levels, and then the edit changes no text but still the indent. */
    @Test
    fun removingAPartOfTheMarkerOfANestedItemMovesItsIndentToo() {
        val lists = listOf("- [ ] k\n  - [ ] ab", "- k\n  - l\n    - m\n      - ab", "- k\n  - ab", "1. k\n   1. ab")
        for (markdown in lists) {
            val text = RichTextState().setMarkdown(markdown).textFieldValue.text
            val itemStart = text.indexOf("ab")
            val markerStart = text.lastIndexOf(' ', itemStart - 2) + 1
            for (index in markerStart..<itemStart) for (caret in index..index + 1) {
                val state = RichTextState().setMarkdown(markdown)
                val oldStyles = state.annotatedString.paragraphStyles.map { it.item }
                state.selection = TextRange(caret)
                state.delete(index, index + 1)

                val message = "$index of \"$text\", caret at $caret"
                val expected = RichTextState().setHtml(state.toHtml()).annotatedString.paragraphStyles.map { it.item.textIndent }
                val styles = state.annotatedString.paragraphStyles.map { it.item }
                assertEquals(expected, styles.map { it.textIndent }, message)
                assertNotEquals(oldStyles.last().textIndent, styles.last().textIndent, message)
                assertEquals(TextRange(state.textFieldValue.text.indexOf("ab")), state.selection, message)
            }
        }
    }

    /** Every range, for markers of one to five characters and texts of any length. */
    @Test
    fun removingAnyPartOfAMarkerKeepsTheRestOfTheText() {
        val texts = listOf("", "A", "ABC")
        val documents = listOf(1, 8, 10, 100, 1000).flatMap { start ->
            texts.flatMap { text ->
                listOf("", "<p>YZ</p>").flatMap { below ->
                    val list = "<ol start=\"$start\"><li>$text</li><li>$text</li></ol>"
                    listOf("$list$below", "<p>XX</p>$list$below", "<ul><li>K$list</li></ul>$below")
                }
            }
        }
        for (html in documents) {
            val text = RichTextState().setHtml(html).textFieldValue.text
            for (start in text.indices) for (end in start + 1..text.length) {
                val state = RichTextState().setHtml(html)
                state.selection = TextRange(end)
                state.delete(start, end)

                val message = "[$start, $end) of \"$text\""
                val content = text.removeRange(start, end).filter { it.isUpperCase() }
                assertEquals(content, state.textFieldValue.text.filter { it.isUpperCase() }, message)
                assertEquals(state.annotatedString.text, state.textFieldValue.text, message)
            }
        }
    }
}
