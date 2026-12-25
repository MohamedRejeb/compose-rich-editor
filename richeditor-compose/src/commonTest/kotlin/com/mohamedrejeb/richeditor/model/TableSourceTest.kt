package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The editor shows a table as its Markdown source. */
@OptIn(ExperimentalRichTextApi::class)
class TableSourceTest {

    private fun document(vararg blocks: RichTextBlock) = RichTextDocument(blocks.toList())

    private fun text(text: String, vararg spans: RichTextSpanMark) = RichTextBlock(text = text, spans = spans.toList())

    private fun cell(text: String, vararg spans: RichTextSpanMark) = RichTextTableCell(text, spans.toList())

    private fun table(
        vararg rows: List<RichTextTableCell>,
        alignments: List<TextAlign> = emptyList(),
        quote: RichTextQuote? = null,
        listDepth: Int = 0,
    ) = RichTextBlock(type = RichTextBlockType.Table(RichTextTable(rows.first(), rows.drop(1), alignments)), quote = quote, listDepth = listDepth)

    private fun cells(vararg texts: String) = texts.map { cell(it) }

    private val RichTextState.tables get() = toRichTextDocument().blocks.mapNotNull { (it.type as? RichTextBlockType.Table)?.table }

    private fun RichTextTable.texts() = (listOf(header) + rows).map { row -> row.map { it.text } }

    private fun assertKept(document: RichTextDocument) {
        val state = RichTextState().setRichTextDocument(document)
        assertEquals(document, state.toRichTextDocument(), "document")
        assertEquals(document, RichTextState().setHtml(state.toHtml()).toRichTextDocument(), "HTML: ${state.toHtml()}")
        assertEquals(document, RichTextState().setMarkdown(state.toMarkdown()).toRichTextDocument(), "Markdown: ${state.toMarkdown()}")
        assertEquals(document, state.copy().toRichTextDocument(), "copy")
    }

    private fun RichTextState.type(text: String, at: Int, replacing: Int = 0) {
        val old = textFieldValue.text
        onTextFieldValueChange(TextFieldValue(old.replaceRange(at, at + replacing, text), selection = TextRange(at + text.length)))
    }

    @Test
    fun codeBelowATableOrAFormulaIsNotAPartOfIt() {
        listOf(table(cells("a"), cells("1")), RichTextBlock(type = RichTextBlockType.Math("x"))).forEach { above ->
            val code = RichTextBlock(text = "val a", type = RichTextBlockType.CodeBlock("kotlin"))
            val state = RichTextState().setRichTextDocument(document(above, code, code.copy(text = "val b")))
            val blocks = state.toRichTextDocument().blocks
            assertEquals(above.type, blocks.first().type)
            assertEquals(listOf("val a", "val b"), blocks.drop(1).map { it.text })
            assertEquals(listOf(true, false), blocks.drop(1).map { (it.type as RichTextBlockType.CodeBlock).isBlockStart })
        }
    }

    @Test
    fun tablesAreKept() {
        assertKept(document(table(cells("a", "b"), cells("c", "d"))))
        assertKept(document(table(cells("a"))))
        assertKept(document(table(cells("a", ""), cells("", "d"), alignments = listOf(TextAlign.Start, TextAlign.End))))
        assertKept(document(table(cells("", ""), cells("", ""), alignments = listOf(TextAlign.Center))))
        assertKept(document(text("above"), table(cells("a", "b")), text("below")))
        assertKept(document(table(cells("a", "b")), table(cells("c", "d"))))
        assertKept(document(text(""), table(cells("a", "b")), text("")))
        assertKept(document(table(cells("a | b", "c\\"), cells("<b> & \"'", "1. x"))))
        assertKept(document(table(cells("a\nb", "c"))))
        assertKept(document(table(cells("a\n", "\nb", "\n\n"))))
        assertKept(document(table(cells("a", "b"), quote = RichTextQuote()), text("below")))
        assertKept(document(RichTextBlock("i", type = RichTextBlockType.ListItem(ordered = false)), table(cells("a", "b"), listDepth = 1)))
    }

    @Test
    fun formattedCellsAreKept() {
        assertKept(document(table(listOf(cell("a b", RichTextSpanMark.Bold(0..0)), cell("c", RichTextSpanMark.CodeSpan(0..0))))))
        assertKept(document(table(listOf(cell("a\nb", RichTextSpanMark.Bold(0..0)), cell("x", RichTextSpanMark.Math(0..0))))))
        assertKept(document(table(listOf(cell("see", RichTextSpanMark.Link(0..2, "https://a.b/?c|d")), cell("e", RichTextSpanMark.Italic(0..0), RichTextSpanMark.Strikethrough(0..0))))))
        assertKept(document(table(listOf(cell("\uFFFC", RichTextSpanMark.Image(0..0, "https://a.b/c.png", description = "d")), cell("a|b", RichTextSpanMark.CodeSpan(0..2))))))
    }

    @Test
    fun aMarkOverTwoLinesOfACellIsKept() {
        val table = document(table(listOf(cell("a\nb", RichTextSpanMark.Bold(0..2)))))
        val state = RichTextState().setRichTextDocument(table)
        assertEquals(table, state.toRichTextDocument())
        assertEquals(table, RichTextState().setHtml(state.toHtml()).toRichTextDocument())
        assertEquals("| **a**<br>**b** |\n| --- |", state.toMarkdown())
    }

    @Test
    fun theSourceIsShown() {
        val state = RichTextState().setRichTextDocument(document(table(cells("a", "b"), cells("c", "d"), alignments = listOf(TextAlign.End))))
        assertEquals("| a | b |\n| ---: | --- |\n| c | d |", state.toText())
        assertEquals("markdown", state.renderedCodeBlocks.single().language)
    }

    @Test
    fun aChangedCellLeavesTheOthersAlone() {
        val red = RichTextSpanMark.TextColor(0..0, 0xFFFF0000)
        val state = RichTextState().setRichTextDocument(document(table(listOf(cell("a", red), cell("b", red)), listOf(cell("c", red), cell("d", red)))))
        // Typed behind the d, then a line below it.
        val end = state.textFieldValue.text.indexOf('d') + 1
        state.type("**e**", at = end)
        assertEquals(document(table(listOf(cell("a", red), cell("b", red)), listOf(cell("c", red), cell("de", RichTextSpanMark.Bold(1..1))))), state.toRichTextDocument())
        state.type("", at = end, replacing = 5)
        assertEquals(red, state.tables.single().rows[0][1].spans.single())
        state.type("\n| x | y |", at = state.textFieldValue.text.length)
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d"), listOf("x", "y")), state.tables.single().texts())
        assertEquals(listOf(red), state.tables.single().rows[0][0].spans)
        assertEquals(listOf(red), state.tables.single().header[1].spans)
    }

    @Test
    fun aRowBeingTypedKeepsTheTable() {
        val state = RichTextState().setMarkdown("| a | b |\n| --- | --- |\n| c | d |")
        var at = state.textFieldValue.text.length
        for (char in "\n| e | f | g |") {
            state.type("$char", at = at++)
            val texts = state.tables.single().texts()
            assertEquals(listOf("a", "b"), texts[0].take(2))
            assertEquals(listOf("c", "d"), texts[1].take(2))
        }
        assertEquals(listOf(listOf("a", "b", ""), listOf("c", "d", ""), listOf("e", "f", "g")), state.tables.single().texts())
    }

    @Test
    fun everyEditOfACellIsRead() {
        val source = "| a | b\\|c |\n| :-- | --- |\n| `d` |  |\n| **e** | f |"
        val shown = RichTextState().setMarkdown(source).textFieldValue.text
        val lines = shown.length
        for (at in 0..lines) for (typed in listOf("x", "|", "\\", "`", "\n")) {
            val state = RichTextState().setMarkdown(source)
            state.type(typed, at)
            val document = state.toRichTextDocument()
            val words = document.blocks.joinToString(" ") { block ->
                (block.type as? RichTextBlockType.Table)?.table?.texts()?.flatten()?.joinToString(" ") ?: block.text
            }
            for (letter in "abcdef") assertTrue(letter in words, "'$typed' at $at lost $letter: $document")
            assertEquals(document, RichTextState().setRichTextDocument(document).toRichTextDocument())
        }
    }

    @Test
    fun textAroundATableIsNoMarkdown() {
        val state = RichTextState().setMarkdown("| a | b |\n| --- | --- |\n| c | d |")
        state.type("*x*\n", at = 0)
        state.type("\n**y**", at = state.textFieldValue.text.length)
        assertEquals(document(text("*x*"), table(cells("a", "b"), cells("c", "d")), text("**y**")), state.toRichTextDocument())
    }

    @Test
    fun aTableWithoutItsLineOfDashesIsText() {
        val state = RichTextState().setMarkdown("| a | b |\n| --- | --- |\n| c | d |")
        val start = state.textFieldValue.text.indexOf("| ---")
        state.type("", at = start, replacing = 14)
        assertEquals(document(text("| a | b |"), text("| c | d |")), state.toRichTextDocument())
        assertEquals(state.toRichTextDocument(), RichTextState().setMarkdown(state.toMarkdown()).toRichTextDocument())
    }

    @Test
    fun aVeryWideRowDoesNotFillUpTheMemory() {
        val state = RichTextState().setMarkdown("| a |\n| --- |" + "\n| b |".repeat(50))
        state.type("\n" + "|".repeat(1000), at = state.textFieldValue.text.length)
        assertEquals(0, state.tables.size)
        assertEquals(53, state.toRichTextDocument().blocks.size)
    }

    @Test
    fun withoutTheFeatureTheRowsAreText() {
        fun state() = RichTextState().also { it.config.features = RichTextFeature.All - RichTextFeature.Table }
        val expected = document(text("a | b"), text("c | d"))
        assertEquals(expected, state().setMarkdown("| a | b |\n| --- | --- |\n| c | d |").toRichTextDocument())
        assertEquals(expected, state().setRichTextDocument(document(table(cells("a", "b"), cells("c", "d")))).toRichTextDocument())
        val html = "<table><tr><th>a</th><th>b</th></tr></table>"
        assertEquals(document(text("ab")), state().setHtml(html).toRichTextDocument())
    }

    @Test
    fun aChangedTableHasOnlyWhatTheFeaturesAllow() {
        val state = RichTextState().also { it.config.features = RichTextFeature.All - RichTextFeature.Bold }
        state.setMarkdown("| a | b |\n| --- | --- |")
        state.type("**c** ", at = 2)
        assertEquals(document(table(cells("c a", "b"))), state.toRichTextDocument())
    }

    @Test
    fun aCopyOrAnExportOfARangeLeavesTheFeaturesOfAChangedTable() {
        val state = RichTextState().also { it.config.features = RichTextFeature.All - RichTextFeature.Bold }
        state.setMarkdown("| a | b |\n| --- | --- |")
        state.type("**c** ", at = 2)
        val expected = document(table(cells("c a", "b")))
        val range = TextRange(0, state.textFieldValue.text.length)
        assertEquals(expected, state.toRichTextDocument(range))
        assertTrue("<b>" !in state.toHtml(range))
        val copy = state.copy()
        assertEquals(expected, copy.toRichTextDocument())
        copy.config.features = RichTextFeature.All
        copy.type("d", at = 2)
        assertEquals(expected, state.toRichTextDocument())
        assertTrue("<b>" !in state.toHtml())
    }

    @Test
    fun aFormulaDoesNotReachIntoTheNextCell() {
        val state = RichTextState().setMarkdown("| a | b | c |\n| --- | --- | --- |\n| d | e | f |")
        val at = state.textFieldValue.text.indexOf("d")
        state.type("\\(d | e\\)", at, replacing = 5)
        assertEquals(document(table(cells("a", "b", "c"), cells("(d", "e)", "f"))), state.toRichTextDocument())
        assertEquals(state.toRichTextDocument(), RichTextState().setMarkdown(state.toMarkdown()).toRichTextDocument())
    }

    @Test
    fun aRowKeepsItsOwnColorsWhenOthersAreAddedAndRemoved() {
        fun row(name: String, status: String, color: Long) = listOf(cell(name), cell(status, RichTextSpanMark.TextColor(status.indices, color)))
        val header = cells("n", "s")
        val red = 0xFFFF0000
        val green = 0xFF00FF00
        val state = RichTextState().setRichTextDocument(document(table(header, row("x", "Done", green), row("y", "Done", red), row("z", "Open", green))))
        state.type("", at = state.textFieldValue.text.indexOf("| x"), replacing = "| x | Done | ".length)
        state.type("\n| w | Done |", at = state.textFieldValue.text.length)
        val rows = state.tables.single().rows
        assertEquals(listOf(row("y", "Done", red), row("z", "Open", green), cells("w", "Done")), rows)
        state.type("k", at = state.textFieldValue.text.indexOf("y"))
        // It is not known which row this one was, so it has no color rather than the one of another row.
        assertEquals(listOf(cells("ky", "Done"), row("z", "Open", green), cells("w", "Done")), state.tables.single().rows)
    }

    @Test
    fun rowsWithTheSameTextKeepTheirOwnColors() {
        fun row(text: String, color: Long) = listOf(cell(text, RichTextSpanMark.TextColor(text.indices, color)), cell("x", RichTextSpanMark.TextColor(0..0, color)))
        val colors = listOf(0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFF123456)
        val rows = listOf("Done", "Open", "Done", "Late").zip(colors) { text, color -> row(text, color) }
        fun state() = RichTextState().setRichTextDocument(document(table(cells("h", "i"), *rows.toTypedArray())))
        fun RichTextState.colors() = tables.single().rows.map { row -> (row[1].spans.singleOrNull() as? RichTextSpanMark.TextColor)?.argb }

        val edited = state()
        edited.type("!", at = edited.textFieldValue.text.indexOf("Done"))
        edited.type("!", at = edited.textFieldValue.text.indexOf("Late"))
        assertEquals<List<Long?>>(colors, edited.colors())

        val removed = state()
        removed.type("", at = removed.textFieldValue.text.indexOf("| Done"), replacing = "| Done | x | ".length)
        removed.type("!", at = removed.textFieldValue.text.indexOf("Late"))
        assertEquals<List<Long?>>(colors.drop(1), removed.colors())

        val added = state()
        added.type("| n | x |\n", at = added.textFieldValue.text.indexOf("| Done"))
        added.type("!", at = added.textFieldValue.text.indexOf("Late"))
        assertEquals(listOf(null) + colors, added.colors())

        val moved = RichTextState().setRichTextDocument(document(table(cells("h", "i"), rows[1], rows[0], rows[2])))
        moved.type("", at = moved.textFieldValue.text.indexOf("| Open"), replacing = "| Open | x | ".length)
        moved.type("\n| n | x |", at = moved.textFieldValue.text.length)
        assertEquals(listOf(colors[0], colors[2], null), moved.colors())
    }

    @Test
    fun aTableStaysWhenTheFeatureIsTurnedOff() {
        val state = RichTextState().setMarkdown("| a | b |\n| --- | --- |")
        state.config.features = RichTextFeature.All - RichTextFeature.Table
        state.type("**c** ", at = 2)
        assertEquals(document(table(listOf(cell("c a", RichTextSpanMark.Bold(0..0)), cell("b")))), state.toRichTextDocument())
    }

    @Test
    fun aTableWithManyEmptyCellsIsKept() {
        val header = List(100) { cell("a") }
        val sparse = document(table(header, *Array(100) { if (it % 2 == 0) cells("b") else cells("") }))
        assertKept(sparse)
        assertTrue(RichTextState().setRichTextDocument(sparse).toHtml().length < 15_000)
        assertKept(document(table(header, *Array(110) { List(100) { cell("") } })))
    }

    @Test
    fun manyMarksOverManyLinesOfACellAreWrittenOnce() {
        val text = "a\n".repeat(3000)
        val marks = List(3000) { RichTextSpanMark.Bold(text.indices) }
        val state = RichTextState().setRichTextDocument(document(table(listOf(RichTextTableCell(text, marks)))))
        assertEquals(3000, state.toHtml().split("<b>").size - 1)
    }

    @Test
    fun randomEditsAreSaved() {
        repeat(500) { seed ->
            val random = Random(seed)
            val state = RichTextState().setMarkdown(
                "p\n\n| a | **b** |\n| --- | :-: |\n| c<br>d | `e\\|f` |\n\n1. i\n\n    | g | h |\n    | --- | --- |\n\n> | j |\n> | --- |\n> | ${'$'}k${'$'} |\n\nq",
            )
            if (seed % 2 == 1) state.setHtml(state.toHtml())
            repeat(8) {
                val text = state.textFieldValue.text
                val at = random.nextInt(text.length + 1)
                when (random.nextInt(4)) {
                    0, 1 -> state.type(listOf("|", "x", " ", "-", "\n", "*", "<", ":").random(random), at)
                    2 -> state.type("", at, replacing = minOf(text.length - at, 1 + random.nextInt(4)))
                    else -> state.insertHtml("<p>r</p><table><tr><th>s</th><th>t</th></tr></table>", at)
                }
            }
            val document = state.toRichTextDocument()
            assertEquals(document, RichTextState().setRichTextDocument(document).toRichTextDocument(), "document, seed $seed")
            fun shape(state: RichTextState) = state.toRichTextDocument().blocks.joinToString("\n") { block ->
                val table = (block.type as? RichTextBlockType.Table)?.table
                "${block.quote?.depth ?: 0} ${block.listDepth} " + (table?.let { "${it.texts()} ${it.columnAlignments}" } ?: block.text)
            }
            assertEquals(shape(state), shape(RichTextState().setHtml(state.toHtml())), "HTML, seed $seed\n${state.toHtml()}")
            // Markdown keeps no spaces in a row and no empty paragraphs, and a formula can get a space.
            fun words(state: RichTextState) = shape(state).lines()
                .filter { it.substringAfter(' ').substringAfter(' ').isNotBlank() }
                .joinToString("\n") { it.replace(" ", "") }
            assertEquals(words(state), words(RichTextState().setMarkdown(state.toMarkdown())), "Markdown, seed $seed\n${state.toMarkdown()}")
        }
    }
}
