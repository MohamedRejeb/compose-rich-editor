package com.mohamedrejeb.richeditor.document

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class RichTextTableEditsTest {
    private val table = RichTextTable(
        header = cells("a", "b"),
        rows = listOf(cells("1", "2"), cells("3", "4")),
        columnAlignments = listOf(TextAlign.Start, TextAlign.End),
    )

    private fun cells(vararg texts: String) = texts.map { RichTextTableCell(it) }

    private fun RichTextTable.texts() = (listOf(header) + rows).map { row -> row.map { it.text } }

    @Test
    fun rowsAreAddedAndRemovedAtEveryPlace() {
        assertEquals(listOf(listOf("a", "b"), listOf("", ""), listOf("1", "2"), listOf("3", "4")), table.withRowInserted(0).texts())
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2"), listOf("3", "4"), listOf("", "")), table.withRowInserted(2).texts())
        assertEquals(listOf(listOf("a", "b"), listOf("3", "4")), table.withRowRemoved(0).texts())
        for (index in 0..2) assertEquals(table, table.withRowInserted(index).withRowRemoved(index))
    }

    @Test
    fun columnsKeepTheirAlignment() {
        val wider = table.withColumnInserted(1)
        assertEquals(listOf(listOf("a", "", "b"), listOf("1", "", "2"), listOf("3", "", "4")), wider.texts())
        assertEquals(listOf(TextAlign.Start, TextAlign.Unspecified, TextAlign.End), wider.columnAlignments)
        for (index in 0..2) assertEquals(table, table.withColumnInserted(index).withColumnRemoved(index))
        assertEquals(listOf(TextAlign.End), table.withColumnRemoved(0).columnAlignments)
    }

    @Test
    fun aCellIsChangedInTheHeaderAndInARow() {
        assertEquals(listOf(listOf("a", "x"), listOf("1", "2"), listOf("3", "4")), table.withCellText(0, 1, "x").texts())
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2"), listOf("x", "4")), table.withCellText(2, 0, "x").texts())
    }

    private fun boldAfter(text: String): String? {
        val cell = RichTextTableCell("one two three", listOf(RichTextSpanMark.Bold(4..6))).withText(text)
        return cell.spans.singleOrNull()?.let { cell.text.substring(it.range.first, it.range.last + 1) }
    }

    @Test
    fun aMarkStaysOnItsText() {
        assertEquals("two", boldAfter("zero one two three"))
        assertEquals("two", boldAfter("one two"))
        assertEquals("two", boldAfter("two three"))
        assertEquals("twXo", boldAfter("one twXo three"))
        assertEquals("twoX", boldAfter("one twoX three"))
        assertEquals("two", boldAfter("one Xtwo three"))
        assertEquals("to", boldAfter("one to three"))
        assertEquals("tw", boldAfter("one twee"))
        assertEquals(null, boldAfter("one "))
        // The first letter could be the one that was there.
        assertEquals("t", boldAfter("one three"))
        assertEquals(null, boldAfter(""))
    }

    @Test
    fun textAfterALinkIsNotPartOfIt() {
        val cell = RichTextTableCell("site", listOf(RichTextSpanMark.Link(0..3, "https://example.com")))
        assertEquals(0..3, cell.withText("sites").spans.single().range)
        assertEquals(0..4, cell.withText("siXte").spans.single().range)
    }

    @Test
    fun aFormulaThatIsChangedInsideIsText() {
        val cell = RichTextTableCell("a x^2 b", listOf(RichTextSpanMark.Math(2..4)))
        assertEquals(3..5, cell.withText("aa x^2 b").spans.single().range)
        assertTrue(cell.withText("a x^3 b").spans.isEmpty())
        assertTrue(cell.withText("a xy^2 b").spans.isEmpty())
    }

    @Test
    fun marksStayInsideTheTextAfterAnyEdit() {
        repeat(3000) { seed ->
            val random = Random(seed)
            var cell = RichTextTableCell(
                "aabbaabb",
                List(3) { val start = random.nextInt(8); RichTextSpanMark.Bold(start..random.nextInt(start, 8)) },
            )
            repeat(6) {
                val start = random.nextInt(cell.text.length + 1)
                val end = random.nextInt(start, cell.text.length + 1)
                // The constructor refuses a mark outside of the text.
                cell = cell.withText(cell.text.replaceRange(start, end, listOf("", "a", "bb", "abab").random(random)))
            }
        }
    }
}
