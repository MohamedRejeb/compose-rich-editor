package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A `<br>` inside a list item keeps the line in the item. The line is a plain paragraph flagged
 * as a line break continuation and written back inside the item's `<li>`.
 *
 * Renumbering an ordered item used to cut its lines loose, and the line reset the counters, so
 * the line left the list and the next item restarted at 1.
 */
class HtmlLineBreakInListItemTest {

    private fun decoded(html: String): RichTextState = RichTextState().apply { setHtml(html) }

    /** `ul1` and `ol1:2` are list items (level, then number); `p` is a plain paragraph. */
    private fun kinds(state: RichTextState): List<String> =
        state.richParagraphList.map { paragraph ->
            when (val type = paragraph.type) {
                is OrderedList -> "ol${type.level}:${type.number}"
                is UnorderedList -> "ul${type.level}"
                else -> "p"
            }
        }

    private fun continuations(state: RichTextState): List<Boolean> =
        state.richParagraphList.map { it.isFromLineBreak }

    private fun numbers(state: RichTextState): List<Int> =
        state.richParagraphList.mapNotNull { (it.type as? OrderedList)?.number }

    @Test
    fun `the line after a break stays in its ordered item`() {
        val html = "<ol><li>a<br>b</li><li>c</li></ol>"
        val state = decoded(html)

        assertEquals("1. a b 2. c", state.annotatedString.text)
        assertEquals(listOf("ol1:1", "p", "ol1:2"), kinds(state))
        assertEquals(listOf(false, true, false), continuations(state))
        assertEquals(html, state.toHtml())
    }

    @Test
    fun `a break in a nested item keeps both levels counting`() {
        val html = "<ol><li>a<ol><li>x<br>y</li><li>z</li></ol></li><li>c</li></ol>"
        val state = decoded(html)

        assertEquals(listOf("ol1:1", "ol2:1", "p", "ol2:2", "ol1:2"), kinds(state))
        assertEquals(html, state.toHtml())
    }

    @Test
    fun `a break at the start of an item leaves an empty first line`() {
        val html = "<ol><li><br>b</li><li>c</li></ol>"
        val state = decoded(html)

        assertEquals(listOf("ol1:1", "p", "ol1:2"), kinds(state))
        assertEquals(listOf(false, true, false), continuations(state))
        assertEquals(html, state.toHtml())
    }

    @Test
    fun `deleting on the continuation line keeps the numbering`() {
        val state = decoded("<ol><li>a<br>bb</li><li>c</li></ol>")
        val text = state.annotatedString.text
        val index = text.indexOf("bb")

        state.onTextFieldValueChange(
            TextFieldValue(text.removeRange(index, index + 1), TextRange(index)),
        )

        assertEquals("1. a b 2. c", state.annotatedString.text)
        assertEquals("<ol><li>a<br>b</li><li>c</li></ol>", state.toHtml())
    }

    @Test
    fun `a new item above the continuation line renumbers the items below`() {
        val state = decoded("<ol><li>a<br>b</li><li>c</li></ol>")
        val text = state.annotatedString.text
        val caret = text.indexOf('a') + 1

        state.onTextFieldValueChange(
            TextFieldValue(text.substring(0, caret) + '\n' + text.substring(caret), TextRange(caret + 1)),
        )

        assertEquals(listOf(1, 2, 3), numbers(state))
    }

    @Test
    fun `a trailing break in an ordered item adds nothing`() {
        val state = decoded("<ol><li>a<br></li><li>c</li></ol>")

        assertEquals(listOf("ol1:1", "ol1:2"), kinds(state))
        assertEquals("<ol><li>a</li><li>c</li></ol>", state.toHtml())
    }
}
