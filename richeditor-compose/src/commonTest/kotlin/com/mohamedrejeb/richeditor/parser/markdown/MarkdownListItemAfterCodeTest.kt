package com.mohamedrejeb.richeditor.parser.markdown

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

    private fun assertRoundTrip(markdown: String, shape: List<String>, exported: String) {
        val state = RichTextState().apply { setMarkdown(markdown) }
        assertEquals(shape, state.shape())
        assertEquals(exported, state.toMarkdown())
        assertEquals(shape, RichTextState().apply { setMarkdown(exported) }.shape())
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
}
