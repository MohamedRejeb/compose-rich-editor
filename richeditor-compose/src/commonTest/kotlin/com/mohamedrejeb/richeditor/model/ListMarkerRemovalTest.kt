package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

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
