package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import kotlin.test.Test

@OptIn(ExperimentalRichTextApi::class)
class TableMarkdownRoundTripTest {

    @Test
    fun `every short mix of tables with other blocks is kept`() {
        val quote = RichTextQuote()
        val ordered = RichTextBlockType.ListItem(ordered = true)
        fun table(vararg cells: String) =
            RichTextBlockType.Table(RichTextTable(cells.map { RichTextTableCell(it) }, listOf(cells.map { RichTextTableCell("${it}2") })))
        checkMixes(
            kinds = listOf(
                RichTextBlock(type = table("x", "y")),
                RichTextBlock(type = table("a\nb")),
                RichTextBlock(type = table("z", ""), listDepth = 1),
                RichTextBlock(type = table("w", "v"), quote = quote),
                RichTextBlock(type = table("u"), quote = quote, listDepth = 1),
                RichTextBlock(type = RichTextBlockType.Math("m")),
                RichTextBlock("f", spans = listOf(RichTextSpanMark.Bold(0..0))),
                RichTextBlock("| g |"),
                RichTextBlock("q", quote = quote),
                RichTextBlock("h", headingLevel = 2),
                RichTextBlock("i", type = ordered),
                RichTextBlock("n", type = ordered.copy(indent = 1)),
                RichTextBlock(type = ordered),
                RichTextBlock("b", listDepth = 1),
                RichTextBlock("c", type = RichTextBlockType.CodeBlock(language = "kt", isBlockStart = true)),
                RichTextBlock(type = RichTextBlockType.Divider),
                RichTextBlock(),
                RichTextBlock(quote = quote),
            ),
            length = 3,
            accepts = { blocks ->
                blocks.first() != RichTextBlock() && blocks.indices.all { index ->
                    val above = blocks.getOrNull(index - 1)
                    (blocks[index].type as? RichTextBlockType.ListItem)?.indent != 1 || above != null &&
                        above.quote?.depth == blocks[index].quote?.depth && (above.type is RichTextBlockType.ListItem || above.listDepth > 0)
                }
            },
        ) { it.text.isNotEmpty() || it.type is RichTextBlockType.Divider || it.type is RichTextBlockType.Math || it.type is RichTextBlockType.Table }
    }
}
