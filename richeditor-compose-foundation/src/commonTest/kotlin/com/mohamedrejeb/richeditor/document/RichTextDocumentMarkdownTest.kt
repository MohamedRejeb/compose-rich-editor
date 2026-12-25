package com.mohamedrejeb.richeditor.document

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class RichTextDocumentMarkdownTest {

    private val answer = """
        ## Plans

        | Plan | Price |
        | --- | ---: |
        | Pro | $20 |

        > [!NOTE]
        > Prices are **per month**.

        - [x] Compare
        - [ ] Buy

        $$
        a^2 + b^2
        $$
    """.trimIndent()

    @Test
    fun `an answer keeps its table alert tasks and formula`() {
        val types = RichTextDocument.fromMarkdown(answer).blocks.map { it.type::class }

        listOf(RichTextBlockType.Table::class, RichTextBlockType.ListItem::class, RichTextBlockType.Math::class)
            .forEach { assertTrue(it in types, "$it") }
        assertEquals(RichTextAlert.Note, RichTextDocument.fromMarkdown(answer).blocks.firstNotNullOf { it.quote }.alert)
    }

    @Test
    fun `Markdown comes back as it was`() {
        assertEquals(answer, RichTextDocument.fromMarkdown(answer).toMarkdown())
    }

    @Test
    fun `empty Markdown is an empty document`() {
        listOf("", "\n\n", "  ").forEach { assertEquals(RichTextDocument.empty(), RichTextDocument.fromMarkdown(it), "\"$it\"") }
        assertEquals("", RichTextDocument.fromMarkdown(RichTextDocument.empty().toMarkdown()).blocks.single().text)
    }

    @Test
    fun `a byte order mark at the start is left out`() {
        assertEquals(RichTextDocument.fromMarkdown("# a"), RichTextDocument.fromMarkdown("\uFEFF# a"))
    }
}
