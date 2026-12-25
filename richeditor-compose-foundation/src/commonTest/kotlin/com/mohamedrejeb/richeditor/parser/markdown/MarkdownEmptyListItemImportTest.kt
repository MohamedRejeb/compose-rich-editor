package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * An empty list item is still an item.
 *
 * The line end after an empty item was dropped as a repeated blank line, so the next item was
 * written into the empty item's paragraph and the empty item disappeared.
 */
class MarkdownEmptyListItemImportTest {

    private fun decoded(markdown: String): RichTextState = RichTextState().apply { setMarkdown(markdown) }

    private fun flatten(span: RichSpan): String =
        span.text + span.children.joinToString("") { flatten(it) }

    private fun texts(state: RichTextState): List<String> =
        state.richParagraphList.map { paragraph -> paragraph.children.joinToString("") { flatten(it) } }

    /** `ul1` and `ol1:2` are list items (level, then number); `p` is a plain paragraph. */
    private fun kinds(state: RichTextState): List<String> =
        state.richParagraphList.map { paragraph ->
            when (val type = paragraph.type) {
                is OrderedList -> "ol${type.level}:${type.number}"
                is UnorderedList -> "ul${type.level}"
                else -> "p"
            }
        }

    @Test
    fun `an empty first bullet item is kept`() {
        val state = decoded("- \n- b\n- c")

        assertEquals(listOf("ul1", "ul1", "ul1"), kinds(state))
        assertEquals(listOf("", "b", "c"), texts(state))
    }

    @Test
    fun `an empty first numbered item is kept`() {
        val state = decoded("1. \n2. b\n3. c")

        assertEquals(listOf("ol1:1", "ol1:2", "ol1:3"), kinds(state))
        assertEquals(listOf("", "b", "c"), texts(state))
    }

    @Test
    fun `two empty items in a row are both kept`() {
        val state = decoded("- a\n- \n- \n- d")

        assertEquals(listOf("ul1", "ul1", "ul1", "ul1"), kinds(state))
        assertEquals(listOf("a", "", "", "d"), texts(state))
    }

    @Test
    fun `a leading empty item survives the markdown round trip`() {
        val state = decoded("- \n- b\n- c")

        val reloaded = decoded(state.toMarkdown())

        assertEquals(kinds(state), kinds(reloaded))
        assertEquals(texts(state), texts(reloaded))
    }

    @Test
    fun `an item whose text starts on the next line is still one item`() {
        val state = decoded("- \n  foo")

        assertEquals(listOf("ul1"), kinds(state))
        assertEquals(listOf("foo"), texts(state))
    }
}
