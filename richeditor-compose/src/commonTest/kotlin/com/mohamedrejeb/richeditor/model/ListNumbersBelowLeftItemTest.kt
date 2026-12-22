package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

/** When an item leaves its list, or moves a level deeper, the items below show the numbers the export writes. */
class ListNumbersBelowLeftItemTest {

    private fun stateOf(markdown: String, caretAfter: String): RichTextState =
        RichTextState().apply {
            setMarkdown(markdown)
            selection = TextRange(annotatedString.text.indexOf(caretAfter) + caretAfter.length)
        }

    private fun RichTextState.pressEnterTwice() = repeat(2) {
        val text = annotatedString.text
        val caret = selection.min
        onTextFieldValueChange(
            TextFieldValue(text.replaceRange(caret, caret, "\n"), TextRange(caret + 1)),
        )
    }

    private fun assertText(expected: String, state: RichTextState) {
        assertEquals(expected, state.annotatedString.text)
        assertEquals(expected, RichTextState().setHtml(state.toHtml()).annotatedString.text)
    }

    @Test
    fun `removing a numbered item numbers each level below on its own`() {
        val state = stateOf("1. a\n2. b\n    1. c\n    2. d\n3. e", caretAfter = "b")

        state.toggleOrderedList()

        assertText("1. a b i. c ii. d 1. e", state)
    }

    @Test
    fun `removing a bullet item numbers the items below`() {
        val state = stateOf("1. a\n    - x\n2. b\n3. c", caretAfter = "x")

        state.toggleUnorderedList()

        assertText("1. a x 1. b 2. c", state)
    }

    @Test
    fun `leaving the list with Enter numbers the outer items below`() {
        val state = stateOf("1. a\n    1. b\n    2. c\n2. d", caretAfter = "b")

        state.pressEnterTwice()

        assertText("1. a i. b  i. c 1. d", state)
    }

    @Test
    fun `items moved a level deeper do not count for the items below`() {
        val state = stateOf("1. a\n2. b\n3. c\n4. d", caretAfter = "a")
        val text = state.annotatedString.text
        state.selection = TextRange(text.indexOf("b"), text.indexOf("c") + 1)

        state.increaseListLevel()

        assertText("1. a i. b ii. c 2. d", state)
    }

    @Test
    fun `items below an item with a line break are numbered too`() {
        fun state() = RichTextState().apply {
            setHtml("<ol><li>a</li><li>b<br>c</li><li>d</li></ol>")
            selection = TextRange(annotatedString.text.indexOf("a") + 1)
        }

        assertText("a 1. b c 2. d", state().apply { toggleOrderedList() })
        assertText("1. a  1. b c 2. d", state().apply { pressEnterTwice() })
    }

    @Test
    fun `an item below keeps the number it was given`() {
        val state = stateOf("1. a\n5. c", caretAfter = "a")

        state.pressEnterTwice()

        assertText("1. a  5. c", state)
    }

    @Test
    fun `moving a bullet and a numbered item deeper numbers the item below`() {
        fun moved(html: String): RichTextState = RichTextState().apply {
            setHtml(html)
            val text = annotatedString.text
            selection = TextRange(text.indexOf("b"), text.indexOf("c") + 1)
            increaseListLevel()
        }

        assertText(
            "• a ◦ b i. c 1. d",
            moved("<ul><li>a</li><li>b</li></ul><ol><li>c</li><li>d</li></ol>"),
        )
        assertEquals(
            "1. a ◦ b i. c 2. d",
            moved("<ol><li>a</li></ol><ul><li>b</li></ul><ol><li>c</li><li>d</li></ol>").annotatedString.text,
        )
    }
}
