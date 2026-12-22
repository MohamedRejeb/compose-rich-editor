package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A fenced block that is indented under a list item, or sits in a quote, keeps its code exactly
 * as written and loses only the indentation of its own fence.
 *
 * The pass that tidies Markdown before parsing only knew fences indented by up to three spaces
 * and none behind a quote marker, so it rewrote the code of the others (`a * b ** 2` became
 * `a  *b  **2`). The fence's indentation also stayed in front of every code line.
 */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownFencedCodeIndentTest {

    private fun codeLines(markdown: String): List<String> =
        RichTextState().apply { setMarkdown(markdown) }
            .toRichTextDocument().blocks
            .filter { it.type is RichTextBlockType.CodeBlock }
            .map { it.text }

    @Test
    fun `code in a fence indented four spaces under a list item is kept as written`() {
        val lines = codeLines("1. Step:\n\n    ```python\n    return a * b ** 2\n    ```")

        assertEquals(listOf("return a * b ** 2"), lines)
    }

    @Test
    fun `a doc comment in a fence under a nested list item is kept as written`() {
        val lines = codeLines("- a\n  - b\n\n    ```js\n    /** doc */\n    ```")

        assertEquals(listOf("/** doc */"), lines)
    }

    @Test
    fun `code in a fence inside a quote is kept as written`() {
        val lines = codeLines("> ```c\n> int *p = a * b;\n> ```")

        assertEquals(listOf("int *p = a * b;"), lines)
    }

    @Test
    fun `the indentation of a fence under a list item is removed from its code`() {
        val lines = codeLines("1. Step:\n\n    ```python\n    def f():\n        return 1\n    ```")

        assertEquals(listOf("def f():", "    return 1"), lines)
    }

    @Test
    fun `the indentation of a top level fence is removed from its code`() {
        val lines = codeLines("   ```kotlin\n   val a = 1\n     val b = 2\n   ```")

        assertEquals(listOf("val a = 1", "  val b = 2"), lines)
    }

    @Test
    fun `code that is indented less than its fence keeps what it has`() {
        val lines = codeLines("   ```kotlin\n val a = 1\nval b = 2\n   ```")

        assertEquals(listOf("val a = 1", "val b = 2"), lines)
    }

    @Test
    fun `text after a quoted fence is still text`() {
        val state = RichTextState().apply { setMarkdown("> ```c\n> int a;\n> ```\n\nAfter **bold**") }

        assertEquals(listOf("int a;"), state.toRichTextDocument().blocks.filter { it.type is RichTextBlockType.CodeBlock }.map { it.text })
        assertEquals("After bold", state.toRichTextDocument().blocks.last().text)
    }
}
