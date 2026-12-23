package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Export wrote a code block between list items at the start of the line, which ends the list. A
 * nested item below it was then four spaces of indented code, and came back as text.
 */
class MarkdownListItemAfterCodeTest {

    /** Each paragraph as its level, or `c` for code, and its text. */
    private fun RichTextState.shape(): List<String> = richParagraphList.map { paragraph ->
        val type = paragraph.type
        val prefix = when (type) {
            is CodeBlock -> "c"
            is ConfigurableListLevel -> "${type.level}"
            else -> "-"
        }
        "$prefix ${paragraph.plainText()}"
    }

    private fun assertRoundTrip(markdown: String, shape: List<String>, exported: String, shapeAfter: List<String> = shape) {
        val state = RichTextState().apply { setMarkdown(markdown) }
        assertEquals(shape, state.shape())
        assertEquals(exported, state.toMarkdown())
        assertEquals(shapeAfter, RichTextState().apply { setMarkdown(exported) }.shape())
    }

    @Test
    fun `a nested item after code stays an item`() {
        assertRoundTrip(
            markdown = "- A\n  - B\n\n    ```python\n    def f():\n\n        return 1\n    ```\n  - C",
            shape = listOf("1 A", "2 B", "c def f():", "c ", "c     return 1", "2 C"),
            exported = "- A\n    - B\n\n    ```python\n    def f():\n\n        return 1\n    ```\n\n    - C",
        )
    }

    @Test
    fun `a third level item after code keeps its level`() {
        assertRoundTrip(
            markdown = "- A\n    - B\n        - C\n\n        ```\n        x\n        ```\n\n        - D",
            shape = listOf("1 A", "2 B", "3 C", "c x", "3 D"),
            exported = "- A\n    - B\n        - C\n\n        ```\n        x\n        ```\n\n        - D",
        )
    }

    @Test
    fun `a nested item after code below a number stays an item`() {
        assertRoundTrip(
            markdown = "1. A\n\n    ```\n    x\n    ```\n\n    - B\n2. C",
            shape = listOf("1 A", "c x", "2 B", "1 C"),
            exported = "1. A\n\n    ```\n    x\n    ```\n\n    - B\n2. C",
        )
    }

    @Test
    fun `code in front of a first level item and at the end stays at the start of the line`() {
        assertRoundTrip(
            markdown = "- A\n    - B\n\n```\nx\n```\n\n- C\n\n```\ny\n```",
            shape = listOf("1 A", "2 B", "c x", "1 C", "c y"),
            exported = "- A\n    - B\n\n```\nx\n```\n\n- C\n\n```\ny\n```",
        )
    }

    @Test
    fun `code below text or a heading that ended the list stays code`() {
        assertRoundTrip(
            markdown = "- A\n\n    ```\n    x\n    ```\n\n    text\n\n    ```\n    y\n    ```\n\n    - B",
            shape = listOf("1 A", "c x", "- text", "c y", "2 B"),
            exported = "- A\n\n```\nx\n```\n\ntext\n\n```\ny\n```\n\n- B",
            shapeAfter = listOf("1 A", "c x", "- text", "c y", "1 B"),
        )
        val heading = RichTextState().apply {
            setHtml("<ul><li>A<h3>H</h3><pre>y</pre><ul><li>B</li></ul></li></ul>")
        }
        assertEquals(1, RichTextState().apply { setMarkdown(heading.toMarkdown()) }.shape().count { it == "c y" })
    }

    @Test
    fun `items on the same level below a skipped level stay on the same level`() {
        val state = RichTextState().apply { setHtml("<ul><li>a<ul><ul><li>c</li><li>d</li></ul></ul></li></ul>") }

        assertEquals("- a\n    - c\n    - d", state.toMarkdown())
    }

    @Test
    fun `text that starts with two spaces does not change the list below it`() {
        val state = RichTextState().apply { setMarkdown("title\n  hello\n\n- A\n    - B") }

        assertEquals(listOf("1 A", "2 B"), state.shape().takeLast(2))
        assertEquals(listOf("1 A", "2 B"), RichTextState().apply { setMarkdown(state.toMarkdown()) }.shape().takeLast(2))
        assertEquals("1. a\n\n    b\n    - c", widenListIndentation("1. a\n\n  b\n  - c"))
    }

    @Test
    fun `an item and code below a long number stay in its list`() {
        assertRoundTrip(
            markdown = "100. A\n\n     ```\n     x\n     ```\n\n     - B",
            shape = listOf("1 A", "c x", "2 B"),
            exported = "100. A\n\n     ```\n     x\n     ```\n\n     - B",
        )
    }

    @Test
    fun `code below an item that is a heading and has text below it stays code`() {
        val state = RichTextState().apply { setMarkdown("- # H\n  text\n\n  ```\n  x\n  ```\n  - B") }

        assertEquals(1, state.shape().count { it == "c x" })
        assertEquals(1, RichTextState().apply { setMarkdown(state.toMarkdown()) }.shape().count { it == "c x" })
    }

    @Test
    fun `an empty paragraph between code and a nested item keeps both`() {
        val state = RichTextState().apply { setHtml("<ul><li>A</li></ul><pre>x</pre><p></p><ul><li>B</li></ul>") }
        (state.richParagraphList.last().type as ConfigurableListLevel).level = 2
        val back = RichTextState().apply { setMarkdown(state.toMarkdown()) }

        assertEquals(listOf("1 A", "c x", "2 B"), back.shape().filter { it.length > 2 }, state.toMarkdown())
    }

    @Test
    fun `spaces in front of the text of an item do not move the code below it out`() {
        val state = RichTextState().apply { setMarkdown("10. A\n\n    ```\n    x\n    ```\n\n    - B") }
        state.richParagraphList.first().children.first().text = "  A"

        assertEquals(listOf("1 A", "c x", "2 B"), RichTextState().apply { setMarkdown(state.toMarkdown()) }.shape())
    }

    @Test
    fun `a range that starts at a nested item keeps its items on one level`() {
        val state = RichTextState().apply { setMarkdown("- A\n    - B\n    - C") }
        val start = state.annotatedString.text.indexOf('B')

        assertEquals("- B\n- C", state.toMarkdown(TextRange(start, state.annotatedString.text.length)))
    }
}
