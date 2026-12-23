package com.mohamedrejeb.richeditor.document

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.restrictedTo
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

@OptIn(ExperimentalRichTextApi::class)
class ContentTypesDocumentTest {

    private fun cell(text: String, vararg spans: RichTextSpanMark) = RichTextTableCell(text, spans.toList())

    private val table = RichTextTable(
        header = listOf(cell("Plan"), cell("Price")),
        rows = listOf(listOf(cell("Pro"), cell("20 a month", RichTextSpanMark.Bold(0..1)))),
        columnAlignments = listOf(TextAlign.Unspecified, TextAlign.End),
    )

    private fun tableBlock(quote: RichTextQuote? = null) =
        RichTextBlock(type = RichTextBlockType.Table(table), quote = quote)

    private fun doc(vararg blocks: RichTextBlock) = RichTextDocument(blocks.toList())

    private fun numbers(document: RichTextDocument): List<Int?> =
        RichTextDocumentDecoder.decode(document).map {
            (it.type as? OrderedList)?.number
        }

    @Test
    fun `short rows and missing alignments are filled up`() {
        val filled = RichTextTable(
            header = listOf(cell("a")),
            rows = listOf(listOf(cell("1"), cell("2")), emptyList()),
            columnAlignments = listOf(TextAlign.Center),
        )

        assertEquals(2, filled.columnCount)
        assertEquals(listOf("a", ""), filled.header.map { it.text })
        assertEquals(listOf(listOf("1", "2"), listOf("", "")), filled.rows.map { row -> row.map { it.text } })
        assertEquals(listOf(TextAlign.Center, TextAlign.Unspecified), filled.columnAlignments)
    }

    @Test
    fun `a table does not change with the lists it was made from`() {
        val row = mutableListOf(cell("1"))
        val rows = mutableListOf<List<RichTextTableCell>>(row)
        val copied = RichTextTable(header = listOf(cell("a")), rows = rows)
        row += cell("2")
        rows.clear()

        assertEquals(listOf(listOf("1")), copied.rows.map { cells -> cells.map { it.text } })
    }

    @Test
    fun `values that make no sense are rejected`() {
        assertFailsWith<IllegalArgumentException> { RichTextTable(header = emptyList(), rows = emptyList()) }
        assertFailsWith<IllegalArgumentException> {
            RichTextTable(listOf(cell("a")), emptyList(), listOf(TextAlign.End, TextAlign.End))
        }
        assertFailsWith<IllegalArgumentException> { cell("ab", RichTextSpanMark.Bold(1..2)) }
        assertFailsWith<IllegalArgumentException> { RichTextQuote(depth = 0) }
        assertFailsWith<IllegalArgumentException> { RichTextAlert(" ") }
        assertFailsWith<IllegalArgumentException> { RichTextBlock(text = "a", listDepth = -1) }
        assertFailsWith<IllegalArgumentException> {
            RichTextBlock(text = "a", type = RichTextBlockType.ListItem(ordered = false), listDepth = 1)
        }
        assertFailsWith<IllegalArgumentException> { RichTextBlock(text = "a", type = RichTextBlockType.Divider) }
        assertFailsWith<IllegalArgumentException> {
            RichTextBlock(type = RichTextBlockType.Math("x"), headingLevel = 1)
        }
    }

    @Test
    fun `a wide row does not make many empty rows take a lot of memory`() {
        val wide = List(1_000) { cell("") }

        assertFailsWith<IllegalArgumentException> { RichTextTable(wide, List(11) { emptyList() }) }
        assertEquals(1_000, RichTextTable(wide, List(10) { emptyList() }).rows.last().size)
    }

    @Test
    fun `filled up cells do not make the text of a table longer`() {
        val wide = RichTextTable(List(1_000) { cell("") }, List(9) { emptyList<RichTextTableCell>() } + listOf(listOf(cell("a"), cell(""), cell("b"))))
        val rows = RichTextBlock(type = RichTextBlockType.Table(wide)).toTextBlocks()

        assertEquals(List(10) { "" } + "a |  | b", rows.map { it.text })
    }

    @Test
    fun `content types are compared by value`() {
        assertEquals(tableBlock(), tableBlock())
        assertEquals(RichTextBlockType.Math("x"), RichTextBlockType.Math("x"))
        assertNotEquals(RichTextBlockType.Math("x"), RichTextBlockType.Math("y"))
        assertEquals(RichTextAlert.Note, RichTextAlert("NOTE"))
        assertNotEquals(RichTextQuote(), RichTextQuote(isQuoteStart = true))
    }

    @Test
    fun `the editor shows a formula as its source and the text of content it has no paragraph for`() {
        val state = RichTextState()
        state.setRichTextDocument(
            doc(
                tableBlock(),
                RichTextBlock(type = RichTextBlockType.Divider),
                RichTextBlock(type = RichTextBlockType.Math("a\n+ b")),
                RichTextBlock(text = "x^2", spans = listOf(RichTextSpanMark.Math(0..2))),
                RichTextBlock(text = "later\nkind", type = RichTextBlockType.Unknown("poll", "{}")),
            ),
        )

        assertEquals("Plan | Price\nPro | 20 a month\n---\n$$\na\n+ b\n$$\n\$x^2$\nlater kind", state.toText())
        val row = state.toRichTextDocument().blocks[1]
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Bold(6..7)), row.spans)
    }

    @Test
    fun `a line break in a cell keeps the row in one paragraph`() {
        val broken = RichTextTable(header = listOf(cell("a\nb"), cell("c", RichTextSpanMark.Italic(0..0))), rows = emptyList())
        val rows = RichTextBlock(type = RichTextBlockType.Table(broken)).toTextBlocks()

        assertEquals(RichTextBlock(text = "a b | c", spans = listOf(RichTextSpanMark.Italic(6..6))), rows.single())
    }

    @Test
    fun `numbering goes on across a block inside a list item`() {
        val item = RichTextBlockType.ListItem(ordered = true)
        fun list(between: RichTextBlock) = doc(RichTextBlock("a", item), between, RichTextBlock("b", item))

        assertEquals(listOf(1, null, 2), numbers(list(RichTextBlock("more", listDepth = 1))))
        assertEquals(listOf(1, null, 1), numbers(list(RichTextBlock("more"))))
    }

    @Test
    fun `a block of an outer item ends the numbering of the inner list`() {
        fun item(indent: Int) = RichTextBlock("i", RichTextBlockType.ListItem(ordered = true, indent = indent))

        assertEquals(
            listOf(1, 1, null, 1, 2),
            numbers(doc(item(0), item(1), RichTextBlock("more", listDepth = 1), item(1), item(0))),
        )
    }

    @Test
    fun `the editor shows the numbers that go on across a block inside a list item`() {
        fun item(indent: Int = 0) = RichTextBlock("i", RichTextBlockType.ListItem(ordered = true, indent = indent))
        fun inside(depth: Int) = RichTextBlock("more", listDepth = depth)
        fun shown(document: RichTextDocument) = RichTextState().setRichTextDocument(document).let { state ->
            state.richParagraphList.map { (it.type as? OrderedList)?.number }
        }

        assertEquals(listOf(1, null, 2, 3), shown(doc(item(), inside(1), item(), item())))
        assertEquals(listOf(1, null, null, 2), shown(doc(item(), inside(1), inside(1), item())))
        assertEquals(listOf(1, 1, null, 2, 2, 1), shown(doc(item(), item(1), inside(2), item(1), item(), item(1))))
        assertEquals(listOf(1, null, 1), shown(doc(item(), inside(0), item())))
        assertEquals(listOf(1, null, null, null, 1), shown(doc(item(), inside(2), inside(0), inside(2), item())))

        val saved = RichTextState().setRichTextDocument(doc(item(), inside(1), item(), item())).toRichTextDocument()
        assertEquals(listOf(1, null, 2, 3), shown(saved))
    }

    @Test
    fun `a disallowed feature leaves the text`() {
        val task = RichTextBlock("t", RichTextBlockType.ListItem(ordered = true, checked = true), quote = RichTextQuote())
        val formula = RichTextBlock("x", spans = listOf(RichTextSpanMark.Math(0..0)))
        val document = doc(task, formula)

        fun without(feature: RichTextFeature) = document.restrictedTo(RichTextFeature.All - feature)

        assertEquals(document, document.restrictedTo(RichTextFeature.All - RichTextFeature.Bold))
        assertEquals(doc(task.copy(quote = null), formula), without(RichTextFeature.Quote))
        assertEquals(
            doc(task.copy(type = RichTextBlockType.ListItem(ordered = true)), formula),
            without(RichTextFeature.TaskList),
        )
        assertEquals(doc(task, RichTextBlock("x")), without(RichTextFeature.Math))
    }

    @Test
    fun `a disallowed table or formula becomes paragraphs in the same quote`() {
        val start = RichTextQuote(isQuoteStart = true)
        val document = doc(tableBlock(quote = start), RichTextBlock(type = RichTextBlockType.Math("a\nb"), listDepth = 1))

        assertEquals(
            doc(
                RichTextBlock("Plan | Price", quote = start),
                RichTextBlock("Pro | 20 a month", quote = RichTextQuote()),
                RichTextBlock("a", listDepth = 1),
                RichTextBlock("b", listDepth = 1),
            ),
            document.restrictedTo(RichTextFeature.All - setOf(RichTextFeature.Table, RichTextFeature.Math, RichTextFeature.Bold)),
        )
    }

    @Test
    fun `a removed first row leaves the start of the quote to the next one`() {
        val image = cell("\uFFFC", RichTextSpanMark.Image(0..0, url = "u"))
        val start = RichTextQuote(isQuoteStart = true)
        val block = RichTextBlock(type = RichTextBlockType.Table(RichTextTable(listOf(image, image), listOf(listOf(cell("a"), image)))), quote = start)

        assertEquals(
            doc(RichTextBlock("a", quote = start)),
            doc(block).restrictedTo(RichTextFeature.All - setOf(RichTextFeature.Table, RichTextFeature.Image)),
        )
    }

    @Test
    fun `a disallowed mark is removed from the cells of a table`() {
        val restricted = doc(tableBlock()).restrictedTo(RichTextFeature.All - RichTextFeature.Bold)

        val kept = (restricted.blocks.single().type as RichTextBlockType.Table).table
        assertEquals(cell("20 a month"), kept.rows.single().last())
        assertEquals(table.columnAlignments, kept.columnAlignments)
    }

    @Test
    fun `an image is removed from a cell and its column stays`() {
        val image = RichTextTable(
            header = listOf(cell("￼", RichTextSpanMark.Image(0..0, url = "u")), cell("b")),
            rows = emptyList(),
        )
        val restricted = doc(RichTextBlock(type = RichTextBlockType.Table(image)))
            .restrictedTo(RichTextFeature.All - RichTextFeature.Image)

        val kept = (restricted.blocks.single().type as RichTextBlockType.Table).table
        assertEquals(listOf("", "b"), kept.header.map { it.text })
    }

    @Test
    fun `removing a divider that starts a quote keeps the two quotes apart`() {
        val quote = RichTextQuote()
        val document = doc(
            RichTextBlock("first", quote = quote),
            RichTextBlock(type = RichTextBlockType.Divider, quote = RichTextQuote(isQuoteStart = true)),
            RichTextBlock("second", quote = quote),
        )

        assertEquals(
            doc(RichTextBlock("first", quote = quote), RichTextBlock("second", quote = RichTextQuote(isQuoteStart = true))),
            document.restrictedTo(RichTextFeature.All - RichTextFeature.Divider),
        )
    }

    @Test
    fun `removing a divider keeps the code blocks and quotes around it apart`() {
        fun without(vararg blocks: RichTextBlock) =
            doc(*blocks).restrictedTo(RichTextFeature.All - RichTextFeature.Divider).blocks
        val divider = RichTextBlock(type = RichTextBlockType.Divider)
        val code = RichTextBlock("c", RichTextBlockType.CodeBlock())
        val quoted = RichTextBlock("q", quote = RichTextQuote())

        assertEquals(listOf(code, code.copy(type = RichTextBlockType.CodeBlock(isBlockStart = true))), without(code, divider, code))
        assertEquals(listOf(quoted, quoted.copy(quote = RichTextQuote(isQuoteStart = true))), without(quoted, divider, quoted))
        val image = code.copy(text = "\uFFFC", spans = listOf(RichTextSpanMark.Image(0..0, url = "u")))
        assertEquals(
            listOf(code, code),
            doc(code, image, code).restrictedTo(RichTextFeature.All - RichTextFeature.Image).blocks,
        )
        assertEquals(listOf(quoted, quoted), without(quoted, divider.copy(quote = RichTextQuote()), quoted))
    }

    @Test
    fun `a document of removed dividers is empty and not invalid`() {
        val document = doc(RichTextBlock(type = RichTextBlockType.Divider))

        assertEquals(RichTextDocument.empty(), document.restrictedTo(emptySet()))
    }
}
