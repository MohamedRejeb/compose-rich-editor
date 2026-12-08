package com.mohamedrejeb.richeditor.parser.html

import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A list item whose content is wrapped in a block (`<li><p>x</p></li>`, the shape ProseMirror,
 * TipTap and Google Docs export) is still a list item.
 *
 * The block that opens an item's content recycles the item's still empty paragraph. It used to
 * reset that paragraph to a plain one, so the whole list imported as plain paragraphs.
 */
class HtmlLooseListItemImportTest {

    private fun decoded(html: String): RichTextState = RichTextState().apply { setHtml(html) }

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
    fun `paragraph wrapped items stay bullet items`() {
        val state = decoded("<ul><li><p>x</p></li><li><p>y</p></li></ul>")

        assertEquals(listOf("ul1", "ul1"), kinds(state))
        assertEquals("• x • y", state.annotatedString.text)
        assertEquals("<ul><li>x</li><li>y</li></ul>", state.toHtml())
    }

    @Test
    fun `paragraph wrapped items stay numbered items`() {
        val state = decoded("<ol><li><p>x</p></li><li><p>y</p></li></ol>")

        assertEquals(listOf("ol1:1", "ol1:2"), kinds(state))
        assertEquals("1. x 2. y", state.annotatedString.text)
        assertEquals("<ol><li>x</li><li>y</li></ol>", state.toHtml())
    }

    @Test
    fun `a loose list survives the html and markdown round trips`() {
        val state = decoded("<ul><li><p>x</p></li><li><p>y</p></li></ul>")

        assertEquals(listOf("ul1", "ul1"), kinds(decoded(state.toHtml())))
        assertEquals("- x\n- y", state.toMarkdown())
    }

    @Test
    fun `a nested list inside a loose item stays nested`() {
        val state = decoded("<ul><li><p>x</p><ul><li><p>n</p></li></ul></li><li><p>y</p></li></ul>")

        assertEquals(listOf("ul1", "ul2", "ul1"), kinds(state))
        assertEquals(listOf("x", "n", "y"), texts(state))
        assertEquals("<ul><li>x<ul><li>n</li></ul></li><li>y</li></ul>", state.toHtml())
    }

    @Test
    fun `an empty loose item keeps its bullet`() {
        val state = decoded("<ul><li><p></p></li><li><p>y</p></li></ul>")

        assertEquals(listOf("ul1", "ul1"), kinds(state))
        assertEquals(listOf("", "y"), texts(state))
    }

    @Test
    fun `only the first block of an item carries the marker`() {
        val state = decoded("<ul><li><p>x</p><p>y</p></li><li><p>z</p></li></ul>")

        assertEquals(listOf("ul1", "p", "ul1"), kinds(state))
        assertEquals(listOf("x", "y", "z"), texts(state))
    }

    @Test
    fun `a block after inline text in an item does not become an item`() {
        val state = decoded("<ul><li>text<p>para</p></li></ul>")

        assertEquals(listOf("ul1", "p"), kinds(state))
    }

    @Test
    fun `a heading inside an item stays a heading`() {
        val state = decoded("<ul><li><h2>t</h2></li></ul>")

        assertEquals(listOf("p"), kinds(state))
        assertEquals(listOf(HeadingStyle.H2), state.richParagraphList.map { it.headingStyle })
    }
}
