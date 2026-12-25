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
import com.mohamedrejeb.richeditor.model.withRange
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

        val code = RichTextBlock("` $tag", spans = listOf(RichTextSpanMark.Math(0..0), RichTextSpanMark.CodeSpan(2..tag.length + 1)))
        assertEquals("$\\lq$ `$tag`", written(code))
        val cells = listOf(marked("`", "`"), RichTextTableCell(tag, listOf(RichTextSpanMark.CodeSpan(tag.indices))))
        val codeTable = RichTextTable(header = cells, rows = emptyList(), columnAlignments = emptyList())
        assertEquals("| $\\lq$ | `$tag` |", MarkdownDocumentWriter.tableLines(codeTable).first())
        assertEquals("\\(`\\)", written("`", latex = "`"))

        assertEquals("\\(! [a] (https://b.c)\\)", written("![a](https://b.c)", latex = "![a](https://b.c)"))
        assertTrue(written("![a](https://b.c)", latex = "![a").startsWith("\\(! [a\\)"))
        assertEquals("```math\n[a](https://b.c)\n```", written(RichTextBlock(type = RichTextBlockType.Math("[a](https://b.c)"))))
        assertEquals("```math\n![a](https://b.c)\n```", written(RichTextBlock(type = RichTextBlockType.Math("![a](https://b.c)"))))

        // LaTeX draws the same with the space, and a reader of documents gets the lines of a block as they are.
        assertEquals("\\(0< x \\le 1\\)", written("0<x \\le 1", latex = "0<x \\le 1"))
        assertEquals("\\(0<1\\)", written("0<1", latex = "0<1"))
        // Not a tag for CommonMark, but for other readers.
        assertEquals("\\(< x_y onfocus=z>\\)", written("<x_y onfocus=z>", latex = "<x_y onfocus=z>"))
        assertEquals("\\(< x\u00A0a onfocus=z>\\)", written("<x\u00A0a onfocus=z>", latex = "<x\u00A0a onfocus=z>"))
        assertEquals("```math\n0<x \\le 1\n```", written(RichTextBlock(type = RichTextBlockType.Math("0<x \\le 1"))))
        assertEquals("```math\n- <details open\n```", written(RichTextBlock(type = RichTextBlockType.Math("- <details open"))))

        // The end of the tag can be in another cell.
        val open = "<img src=x title=\""
        val twoCells = RichTextTable(header = listOf(marked(open, open), RichTextTableCell("\">")), rows = emptyList(), columnAlignments = emptyList())
        assertEquals("| \\(< img src=x title=\"\\) | \"> |", MarkdownDocumentWriter.tableLines(twoCells).first())
    }

    @Test
    fun `a fence in a formula does not free the code below it`() {
        listOf("```" to "````", "~~~" to "```").forEach { (latex, fence) ->
            val blocks = listOf(RichTextBlock(type = RichTextBlockType.Math(latex)), RichTextBlock("<img>", type = RichTextBlockType.CodeBlock(null)))

            assertEquals("${fence}math\n$latex\n$fence\n\n```\n<img>\n```", written(*blocks.toTypedArray()))
        }
    }

    @Test
    fun `an accent in a formula stays next to code`() {
        val block = RichTextBlock("\\`a x", spans = listOf(RichTextSpanMark.Math(0..2), RichTextSpanMark.CodeSpan(4..4)))
        assertEquals("\\(\\`a\\) `x`", written(block))

        val other = RichTextBlock("\\\\`a x", spans = listOf(RichTextSpanMark.Math(0..3), RichTextSpanMark.CodeSpan(5..5)))
        assertEquals("\$\\\\\\lq a\$ `x`", written(other))
    }

    @Test
    fun `formatting of a link or an underline in a word loads back`() {
        val sides = listOf("", "a", "\u770B", "(", " ", ".")
        val inner = 0..0
        val containers = listOf<List<RichTextSpanMark>>(
            listOf(RichTextSpanMark.Link(inner, "u")),
            listOf(RichTextSpanMark.Underline(inner)),
            listOf(RichTextSpanMark.Underline(inner), RichTextSpanMark.Link(inner, "u")),
        )
        val styles = listOf(RichTextSpanMark.Bold(inner), RichTextSpanMark.Italic(inner), RichTextSpanMark.Strikethrough(inner))
        for (before in sides) for (after in sides) for (container in containers) for (selected in 1 until 8) {
            val start = before.length
            val marks = styles.filterIndexed { index, _ -> selected shr index and 1 == 1 } + container
            // A space next to the paragraph's edge is dropped.
            val block = RichTextBlock(
                text = "($before" + "x" + "$after)",
                spans = marks.map { it.withRange(start + 1..start + 1) },
            )
            val markdown = written(block)
            val read = MarkdownDocumentReader.read(markdown).blocks.single()

            assertEquals(block.text, read.text, markdown)
            assertEquals(block.spans.map { it.toString() }.toSet(), read.spans.map { it.toString() }.toSet(), markdown)
        }
    }

    @Test
    fun `code with a backslash in front of a bar cannot end its cell`() {
        fun cell(text: String) = RichTextTableCell(text, listOf(RichTextSpanMark.CodeSpan(text.indices)))
        val table = RichTextTable(header = listOf(cell("\\|<img src=x>"), cell("a|b")), rows = emptyList(), columnAlignments = emptyList())

        assertEquals("| \\\\\\|\\<img src=x> | `a\\|b` |", MarkdownDocumentWriter.tableLines(table).first())
    }

    @Test
    fun `a norm in a formula cannot end its cell`() {
        fun cell(latex: String) = RichTextTableCell(latex, listOf(RichTextSpanMark.Math(latex.indices)))
        val table = RichTextTable(header = listOf(cell("\\|x\\|"), cell("|x|")), rows = emptyList(), columnAlignments = emptyList())

        assertEquals("| \$\\Vert x\\Vert\$ | \$\\|x\\|\$ |", MarkdownDocumentWriter.tableLines(table).first())
        assertEquals("\$\\|x\\|\$", written(RichTextBlock("\\|x\\|", spans = listOf(RichTextSpanMark.Math(0..4)))))
    }

    @Test
    fun `nothing below an empty line is in an HTML block`() {
        val blocks = listOf("\uFEFF", "", "<img>").mapIndexed { index, text -> RichTextBlock(text, isLineBreak = index > 0) }

        assertEquals("<br>\n\n<br>\n\n\\<img>", written(*blocks.toTypedArray()))
        val code = blocks.dropLast(1) + RichTextBlock("<img>", spans = listOf(RichTextSpanMark.CodeSpan(0..4)), isLineBreak = true)
        assertEquals("<br>\n\n<br>\n\n`<img>`", written(*code.toTypedArray()))
        val text = listOf("a", "", "<img>").mapIndexed { index, text -> RichTextBlock(text, isLineBreak = index > 0) }
        assertEquals("a\n<br>\n&lt;img>", written(*text.toTypedArray()))
    }

    @Test
    fun `a weight in a heading does not cut its code`() {
        val block = RichTextBlock(
            text = "ab",
            spans = listOf(RichTextSpanMark.CodeSpan(0..1), RichTextSpanMark.FontWeight(1..1, 600)),
            headingLevel = 2,
        )

        assertEquals("## `ab`", written(block))
    }

    @Test
    fun `a formula of only spaces is text`() {
        assertEquals("a   b", written(RichTextBlock("a   b", spans = listOf(RichTextSpanMark.Math(2..2)))))
    }

    @Test
    fun `items that skip a list level are next to each other`() {
        assertEquals("- a\n- b\n    - c", written(item("a", 1), item("b", 1), item("c", 3)))
        assertEquals("- a\n    - b\n    - c\n- d", written(item("a", 0), item("b", 2), item("c", 2), item("d", 0)))
    }

    @Test
    fun `a bracket in front of an image is text`() {
        val image = RichTextSpanMark.Image(1..1, url = "u", description = "a")

        assertEquals("\\<![a](u)", written(RichTextBlock("<\uFFFC", spans = listOf(image))))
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

    @Test
    fun `a long address over many lines of a cell is not repeated without end`() {
        val count = 10_000
        val url = "https://a.b/" + "c".repeat(10_000)
        fun row(mark: RichTextSpanMark): String {
            val cell = RichTextTableCell("a\n".repeat(count) + "a", listOf(mark))
            return MarkdownDocumentWriter.tableLines(RichTextTable(header = listOf(cell), rows = emptyList(), columnAlignments = emptyList())).first()
        }

        val link = row(RichTextSpanMark.Link(0..2 * count, url))
        assertTrue(link.length < 300_000, "${link.length}")
        assertTrue(link.startsWith("| [a]($url)<br>[a]($url)<br>") && link.endsWith("<br>a<br>a |"))
        assertTrue(row(RichTextSpanMark.Token(0..2 * count, trigger = "t", id = url, label = "b")).length < 100_000)
        assertEquals("| " + List(count + 1) { "[a](u)" }.joinToString("<br>") + " |", row(RichTextSpanMark.Link(0..2 * count, "u")))
    }

    @Test
    fun `many short lines deep in lists and quotes stay small`() {
        val items = List(99) { item("a", indent = it, ordered = true, start = 999_999_999) }
        val lines = 50_000
        val formula = RichTextBlock(
            type = RichTextBlockType.Math("\n".repeat(lines)),
            listDepth = 99,
            quote = RichTextQuote(depth = 100),
        )

        val markdown = MarkdownDocumentWriter.write(RichTextDocument(items + formula + RichTextBlock("b", listDepth = 99)))

        assertTrue(markdown.length < 1_000_000, "${markdown.length}")
        assertTrue(markdown.endsWith("\n\nb"))
    }

    @Test
    fun `spaces at the edges are dropped before the text is escaped`() {
        assertEquals("\\- a", written(RichTextBlock("\u00A0- a")))
        assertEquals("\\# **a**", written(RichTextBlock("\u00A0# a", spans = listOf(RichTextSpanMark.Bold(3..3)))))
        assertEquals("\\> a", written(RichTextBlock("\u00A0> a")))
        assertEquals("a\\\\\nb", written(RichTextBlock("a\\ "), RichTextBlock("b", isLineBreak = true)))
        val table = RichTextTable(header = listOf(RichTextTableCell("a\\ \nb")), rows = emptyList(), columnAlignments = emptyList())
        assertEquals("| a\\\\<br>b |", MarkdownDocumentWriter.tableLines(table).first())
    }

    @Test
    fun `code has no formula in it`() {
        listOf(0..1, 3..5, 9..10).forEach { formula ->
            val block = RichTextBlock("abcx+ydefgh", spans = listOf(RichTextSpanMark.CodeSpan(0..10), RichTextSpanMark.Math(formula)))
            assertEquals("`abcx+ydefgh`", written(block), "$formula")
        }
        assertEquals("a \\( x\\) b", written(RichTextBlock("a  x b", spans = listOf(RichTextSpanMark.Math(2..3)))))
    }

    @Test
    fun `a description cannot end its line`() {
        val image = RichTextSpanMark.Image(0..0, "u", description = "a\n\n[b]: c\r# d")
        assertEquals(1, written(RichTextBlock("\uFFFC", spans = listOf(image))).lines().size)
    }

    @Test
    fun `many cells and rows stay small`() {
        val cell = RichTextTableCell("a\n".repeat(180), listOf(RichTextSpanMark.Link(0..359, "u".repeat(550))))
        val links = RichTextTable(header = listOf(cell), rows = List(500) { listOf(cell) }, columnAlignments = emptyList())
        assertTrue(MarkdownDocumentWriter.tableLines(links).sumOf { it.length } < 1_500_000)

        val rows = RichTextTable(header = listOf(RichTextTableCell("")), rows = List(20_000) { listOf(RichTextTableCell("")) }, columnAlignments = emptyList())
        val deep = RichTextBlock(type = RichTextBlockType.Table(rows), listDepth = 99, quote = RichTextQuote(depth = 100))
        val items = List(99) { item("a", indent = it, ordered = true, start = 999_999_999) }
        assertTrue(MarkdownDocumentWriter.write(RichTextDocument(items + deep)).length < 1_500_000)
    }

    @Test
    fun `a style on a space in code does not cut the code`() {
        val block = RichTextBlock("a b c", spans = listOf(RichTextSpanMark.CodeSpan(0..4), RichTextSpanMark.Bold(1..1)))
        assertEquals("`a b c`", written(block))
    }

    @Test
    fun `an empty line in a paragraph stays in it`() {
        assertEquals("a\n<br>\nb", written(RichTextBlock("a"), RichTextBlock(isLineBreak = true), RichTextBlock("b", isLineBreak = true)))
        val heading = listOf("a", "", "b").mapIndexed { index, text -> RichTextBlock(text, headingLevel = 1, isLineBreak = index > 0) }
        assertEquals("# a<br><br>b", MarkdownDocumentWriter.write(RichTextDocument(heading)))
        assertEquals(heading, MarkdownDocumentReader.read("# a<br><br>b").blocks)
    }
}
