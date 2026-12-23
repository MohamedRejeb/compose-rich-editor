package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

/** When an item joins, leaves or moves in a list, the items below show the numbers the export writes. */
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
    fun `items below an item that leaves with its line break are numbered`() {
        fun state() = RichTextState().apply {
            setHtml("<ol><li>a</li><li>b<br>c</li><li>d</li></ol>")
            selection = TextRange(annotatedString.text.indexOf("b") + 1)
        }

        assertText("1. a b c 1. d", state().apply { toggleOrderedList() })
        assertText("1. a 2. b  c 1. d", state().apply { pressEnterTwice() })
        assertText("1. a i. b c 2. d", state().apply { increaseListLevel() })
    }

    @Test
    fun `an item below keeps its own number unless Enter leaves the list`() {
        assertText("a 5. c 6. d", stateOf("1. a\n5. c\n6. d", caretAfter = "a").apply { toggleOrderedList() })
        assertText("1. a  1. c 2. d", stateOf("1. a\n5. c\n6. d", caretAfter = "a").apply { pressEnterTwice() })
    }

    @Test
    fun `an item moved with its own number does not count for the items below`() {
        val state = RichTextState().setHtml("<ol><li>a</li><li value=\"5\">b</li><li>c</li></ol>")
        state.selection = TextRange(state.annotatedString.text.indexOf("b") + 1)

        state.increaseListLevel()
        assertText("1. a i. b 2. c", state)

        state.decreaseListLevel()
        assertText("1. a 2. b 3. c", state)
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
        assertText(
            "1. a ◦ b i. c 2. d",
            moved("<ol><li>a</li></ol><ul><li>b</li></ul><ol><li>c</li><li>d</li></ol>"),
        )
    }

    @Test
    fun `changing the kind of an item with a line break numbers the items below`() {
        fun state(html: String) = RichTextState().apply {
            setHtml(html)
            selection = TextRange(annotatedString.text.indexOf("b") + 1)
        }

        assertText(
            "1. a • b c 1. d",
            state("<ol><li>a</li><li>b<br>c</li><li>d</li></ol>").apply { toggleUnorderedList() },
        )
        assertText(
            "1. a 2. b c 3. d",
            state("<ol><li>a</li></ol><ul><li>b<br>c</li></ul><ol><li>d</li></ol>").apply { toggleOrderedList() },
        )
    }

    @Test
    fun `Enter in the line after a line break numbers the items below`() {
        fun state(caret: Int) = RichTextState().apply {
            setHtml("<ol><li>a</li><li>b<br>cx</li><li>d</li></ol>")
            val index = annotatedString.text.indexOf("cx") + caret
            val text = annotatedString.text
            onTextFieldValueChange(TextFieldValue(text.replaceRange(index, index, "\n"), TextRange(index + 1)))
        }

        assertText("1. a 2. b c x 3. d", state(caret = 1))
        assertText("1. a 2. b  cx 3. d", state(caret = 0))
    }

    @Test
    fun `Backspace on the marker of a nested item shows the marker of its new level`() {
        val state = RichTextState().setHtml("<ul><li>a<ul><li>b<ol><li>c</li></ol></li></ul></li></ul>")
        assertEquals("• a ◦ b a. c", state.annotatedString.text)
        val text = state.annotatedString.text
        val marker = text.indexOf("a. c")

        state.onTextFieldValueChange(TextFieldValue(text.removeRange(marker, marker + 1), TextRange(marker)))

        assertText("• a ◦ b i. c", state)
    }

    @Test
    fun `the caret and the selection stay on their text when an item changes`() {
        // The item is the tenth or later, so its marker changes its length too.
        val html = "<ol>" + "<li>a</li>".repeat(9) + "<li>cde</li><li>f</li><li></li><li>g</li></ol>"
        val emptyItem = 11
        val actions = listOf<Pair<String, RichTextState.() -> Unit>>(
            "increase" to { increaseListLevel() },
            "increase and decrease" to { increaseListLevel(); decreaseListLevel() },
            "bullet" to { toggleUnorderedList() },
            "bullet and number" to { toggleUnorderedList(); toggleOrderedList() },
            "off" to { toggleOrderedList() },
            "off and on" to { toggleOrderedList(); toggleOrderedList() },
        )

        actions.forEach { (name, action) ->
            // An item in the middle, with the caret or a selection in its text.
            for ((start, end) in listOf(0 to 0, 1 to 1, 3 to 3, 0 to 3, 1 to 2)) {
                val state = RichTextState().setHtml(html)
                val before = state.annotatedString.text.indexOf("cde")
                state.selection = TextRange(before + start, before + end)
                state.action()
                val after = state.annotatedString.text.indexOf("cde")
                assertEquals(TextRange(after + start, after + end), state.selection, "$name $start..$end")
            }

            // The empty item: its text starts before the separator and the marker of the last item.
            val state = RichTextState().setHtml(html)
            state.selection = TextRange(state.richParagraphList[emptyItem].getFirstNonEmptyChild()!!.textRange.min)
            state.action()
            assertEquals(
                TextRange(state.richParagraphList[emptyItem].getFirstNonEmptyChild()!!.textRange.min),
                state.selection,
                "$name on the empty item",
            )
        }
    }

    @Test
    fun `a line of an item typed again keeps the number below`() {
        val state = RichTextState().setHtml("<ol><li>a</li><li>b<br>c</li><li>d</li></ol>")
        val line = state.annotatedString.text.indexOf("c")

        state.removeTextRange(TextRange(line, line + 1))
        assertEquals("1. a 2. b  3. d", state.annotatedString.text)

        state.addTextAfterSelection("e")
        assertEquals("1. a 2. b e 3. d", state.annotatedString.text)
        assertEquals(TextRange(line + 1), state.selection)
    }

    @Test
    fun `the caret stays behind a word typed in an emptied line of an item`() {
        val items = "<ol><li>1</li><li>2<br>c</li><li>3</li></ol>"
        val state = RichTextState().setHtml("<ol><li>a$items</li></ol>")
        val line = state.annotatedString.text.indexOf("c")
        state.removeTextRange(TextRange(line, line + 1))

        state.addTextAfterSelection("suggestion")

        assertEquals("1. a i. 1 ii. 2 suggestion iii. 3", state.annotatedString.text)
        assertEquals(TextRange(line + "suggestion".length), state.selection)
    }
}
