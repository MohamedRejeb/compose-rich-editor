package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What a document looks like as Markdown. [MarkdownDocumentRoundTripFuzzTest] checks that it can be read again. */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownDocumentWriterTest {

    private fun written(vararg blocks: RichTextBlock) = MarkdownDocumentWriter.write(RichTextDocument(blocks.toList()))

    private fun item(text: String, indent: Int = 0, ordered: Boolean = false, checked: Boolean? = null, start: Int? = null) =
        RichTextBlock(text, type = RichTextBlockType.ListItem(ordered, indent, startNumber = start, checked = checked))

    @Test
    fun `paragraphs have an empty line between them and lines have none`() {
        assertEquals(
            "# Title\n\na\nb\n\nc\n\n---",
            written(
                RichTextBlock("Title", headingLevel = 1),
                RichTextBlock("a"),
                RichTextBlock("b", isLineBreak = true),
                RichTextBlock("c"),
                RichTextBlock(type = RichTextBlockType.Divider),
            ),
        )
    }

    @Test
    fun `lists and tasks`() {
        assertEquals(
            "- a\n    1. b\n    2. c\n- [x] d\n- [ ] e",
            written(item("a"), item("b", 1, ordered = true), item("c", 1, ordered = true), item("d", checked = true), item("e", checked = false)),
        )
        assertEquals("4. a\n5. b", written(item("a", ordered = true, start = 4), item("b", ordered = true)))
    }

    @Test
    fun `quotes and alerts`() {
        val note = RichTextQuote(depth = 1, alert = RichTextAlert.Note)
        assertEquals(
            "> [!NOTE]\n> a\n>\n> > b\n\nc",
            written(RichTextBlock("a", quote = note), RichTextBlock("b", quote = RichTextQuote(depth = 2)), RichTextBlock("c")),
        )
    }

    @Test
    fun `tables`() {
        val table = RichTextTable(
            header = listOf(RichTextTableCell("$5"), RichTextTableCell("b|c")),
            rows = listOf(listOf(RichTextTableCell("d\ne", listOf(RichTextSpanMark.Bold(0..0))), RichTextTableCell(""))),
            columnAlignments = listOf(TextAlign.Unspecified, TextAlign.End),
        )

        assertEquals("| $5 | b\\|c |\n| --- | ---: |\n| **d**<br>e |  |", written(RichTextBlock(type = RichTextBlockType.Table(table))))
    }

    @Test
    fun `formulas are written with dollar signs`() {
        val inline = RichTextBlock("so x^2.", spans = listOf(RichTextSpanMark.Math(3..5)))

        assertEquals("so \$x^2\$.\n\n$$\ny\n$$", written(inline, RichTextBlock(type = RichTextBlockType.Math("y"))))
        assertEquals("It costs $5 and $10", written(RichTextBlock("It costs $5 and $10")))
    }

    @Test
    fun `names from a document cannot end their line`() {
        val code = RichTextBlock("a\nb", type = RichTextBlockType.CodeBlock(language = "kt\n```\n# x"))
        val quote = RichTextBlock("c\n# d", quote = RichTextQuote(depth = 1, alert = RichTextAlert("x]\n\n# y")))

        assertEquals("```kt\na\nb\n```\n\n> c # d", written(code, quote))
    }

    @Test
    fun `marks nested in each other without end do not overflow the stack`() {
        val count = 5_000
        val marks = List(count) { index ->
            val range = index..2 * count - index
            if (index % 2 == 0) RichTextSpanMark.Italic(range) else RichTextSpanMark.Link(range, "u$index")
        }

        assertTrue(written(RichTextBlock("a".repeat(2 * count + 2), spans = marks)).length < 3 * count)
    }

    @Test
    fun `images and mentions and formulas in each other keep the outer one`() {
        val count = 5_000
        listOf<(IntRange) -> RichTextSpanMark>(
            { RichTextSpanMark.Token(it, trigger = "t", id = "x", label = "y") },
            { RichTextSpanMark.Math(it) },
            { RichTextSpanMark.Image(it, url = "u") },
        ).forEach { mark ->
            val marks = List(count) { mark(it..2 * count - it) }
            val outer = written(RichTextBlock("a".repeat(2 * count + 1), spans = marks.take(1)))

            assertEquals(outer, written(RichTextBlock("a".repeat(2 * count + 1), spans = marks)))
        }
    }

    @Test
    fun `many marks over many lines of a cell are joined before the lines are split`() {
        val count = 10_000
        val cell = RichTextTableCell("a\n".repeat(count) + "a", List(count) { RichTextSpanMark.Bold(0..2 * count) })
        val lines = MarkdownDocumentWriter.tableLines(RichTextTable(header = listOf(cell), rows = emptyList(), columnAlignments = emptyList()))

        assertEquals("| " + List(count + 1) { "**a**" }.joinToString("<br>") + " |", lines.first())
    }

    @Test
    fun `lists deeper than import reads do not get wider lines`() {
        val lines = written(*Array(3_000) { item("a", indent = it) }).lines()

        assertTrue(lines.maxOf { it.length } < 500)
    }

    @Test
    fun `a carriage return cannot end a line`() {
        val table = RichTextTable(
            header = listOf(RichTextTableCell("a\r\r# b"), RichTextTableCell("c\r\nd")),
            rows = emptyList(),
            columnAlignments = emptyList(),
        )

        assertTrue('\r' !in MarkdownDocumentWriter.tableLines(table).joinToString())
        assertTrue('\r' !in written(RichTextBlock("a\r# b"), RichTextBlock("c\rd", type = RichTextBlockType.CodeBlock())))
    }

    @Test
    fun `a formula adds no tag for readers without formulas`() {
        val tag = "<img src=x onerror=y>"
        fun marked(text: String, latex: String) =
            RichTextTableCell(text, listOf(RichTextSpanMark.Math(text.indexOf(latex) until text.indexOf(latex) + latex.length)))
        fun written(text: String, latex: String) = marked(text, latex).let { written(RichTextBlock(it.text, spans = it.spans)) }

        assertEquals("\\(< img src=x onerror=y>\\)", written(tag, latex = tag))
        assertEquals("\\(< img title=\"\\) \">", written("<img title=\" \">", latex = "<img title=\""))
        assertEquals("```math\n$tag\n```", written(RichTextBlock(type = RichTextBlockType.Math(tag))))
        val table = RichTextTable(header = listOf(marked(tag, tag)), rows = emptyList(), columnAlignments = emptyList())
        assertEquals("| \\(< img src=x onerror=y>\\) |", MarkdownDocumentWriter.tableLines(table).first())

        assertEquals("\\(0<x \\le 1\\)", written("0<x \\le 1", latex = "0<x \\le 1"))
        assertEquals("$$\n0<x \\le 1\n$$", written(RichTextBlock(type = RichTextBlockType.Math("0<x \\le 1"))))
    }

    @Test
    fun `a mark over a part of a mention or a formula goes around all of it`() {
        val mention = RichTextSpanMark.Token(2..6, trigger = "t", id = "x", label = "@abcd")
        val whole = written(RichTextBlock("a @abcd", spans = listOf(mention, RichTextSpanMark.Bold(2..6))))

        assertEquals(whole, written(RichTextBlock("a @abcd", spans = listOf(mention, RichTextSpanMark.Bold(2..3)))))
        assertEquals(whole, written(RichTextBlock("a @abcd", spans = listOf(mention, RichTextSpanMark.Bold(5..6)))))
        assertEquals(1, Regex("@abcd").findAll(written(RichTextBlock("a @abcd", spans = listOf(mention, RichTextSpanMark.Bold(0..4))))).count())
        assertEquals("a **\\(x+y\\)**", written(RichTextBlock("a x+y", spans = listOf(RichTextSpanMark.Math(2..4), RichTextSpanMark.Bold(4..4)))))
    }

    @Test
    fun `an alert of another kind is a plain quote`() {
        assertEquals("> a", written(RichTextBlock("a", quote = RichTextQuote(depth = 1, alert = RichTextAlert("info")))))
    }

    @Test
    fun `an empty document is empty`() {
        assertEquals("", MarkdownDocumentWriter.write(RichTextDocument.empty()))
        assertEquals("<br>\n\n<br>", written(RichTextBlock(), RichTextBlock()))
    }
}
