package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class HtmlTableTest {

    private fun read(html: String) = RichTextState().setHtml(html).toRichTextDocument().blocks

    private fun table(html: String): RichTextTable = (read(html).single().type as RichTextBlockType.Table).table

    private fun texts(html: String) = table(html).let { table -> (listOf(table.header) + table.rows).map { row -> row.map { it.text } } }

    @Test
    fun tablesWithAndWithoutAHeaderAreRead() {
        val expected = listOf(listOf("a", "b"), listOf("c", "d"))
        assertEquals(expected, texts("<table><thead><tr><th>a</th><th>b</th></tr></thead><tbody><tr><td>c</td><td>d</td></tr></tbody></table>"))
        assertEquals(expected, texts("<table>\n <tr>\n <td>a</td>\n <td>b</td>\n </tr>\n <tr><td><p>c</p></td><td><div>d</div></td></tr></table>"))
        assertEquals(expected, texts("<table><tr><td>a<td>b<tr><td>c<td>d</table>"))
        assertEquals(listOf(listOf("a", "b")), texts("<table><tr><th>a</th><th>b</th>"))
    }

    @Test
    fun mergedCellsAreSplit() {
        assertEquals(
            listOf(listOf("a", "", "b"), listOf("c", "d", "e"), listOf("", "f", "g")),
            texts("<table><tr><th colspan=2>a</th><th>b</th></tr><tr><td rowspan=2>c</td><td>d</td><td>e</td></tr><tr><td>f</td><td>g</td></tr></table>"),
        )
        // On the right edge, beyond the last row, and in a row without cells.
        assertEquals(
            listOf(listOf("a", "b"), listOf("c", ""), listOf("d", "")),
            texts("<table><tr><th>a</th><th rowspan=99>b</th></tr><tr><td>c</td></tr><tr></tr><tr><td>d</td></tr></table>"),
        )
    }

    @Test
    fun alignmentComesFromTheCells() {
        val html = "<table><tr><th align=right>a</th><th style=\"text-align: center\">b</th><th>c</th><th>d</th></tr>" +
            "<tr><td>e</td><td>f</td><td><p style=\"text-align: left\">g</p></td><td>h</td></tr></table>"
        assertEquals(listOf(TextAlign.End, TextAlign.Center, TextAlign.Start, TextAlign.Unspecified), table(html).columnAlignments)
    }

    @Test
    fun aCellHasTheTextOfItsBlocks() {
        val cells = table(
            "<table><tr><th style=\"color: #ff0000\">a<br>b</th><th><ul><li>c</li><li>d</li></ul></th>" +
                "<th><pre><code>e\nf</code></pre></th><th><b>g<br>h</b> i</th></tr></table>",
        ).header
        assertEquals(listOf("a\nb", "• c\n• d", "e\nf", "g\nh i"), cells.map { it.text })
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.TextColor(0..2, 0xFFFF0000)), cells[0].spans)
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.CodeSpan(0..2)), cells[2].spans)
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Bold(0..2)), cells[3].spans)
    }

    @Test
    fun aCaptionIsAboveTheTable() {
        val blocks = read("<p>x</p><table><caption>c <b>d</b></caption><tr><th>a</th></tr></table><p>y</p>")
        assertEquals(listOf("x", "c d", "", "y"), blocks.map { it.text })
        assertTrue(blocks[2].type is RichTextBlockType.Table)
    }

    @Test
    fun aTableThatPlacesContentIsNone() {
        fun assertText(html: String, vararg texts: String) {
            val blocks = read(html)
            assertTrue(blocks.none { it.type is RichTextBlockType.Table }, "$blocks")
            assertEquals(texts.toList(), blocks.map { it.text }.filter { it.isNotEmpty() })
        }
        assertText("<table><tr><td><p>a</p></td></tr><tr><td><p>b</p></td></tr></table>", "a", "b")
        assertText("<table role=presentation><tr><td><p>a</p></td><td><p>b</p></td></tr></table>", "a", "b")
        assertText("<table><tr><td><h1>a</h1></td><td><p>b</p></td></tr></table>", "a", "b")
        assertText("<table><tr><td><img src='a.png'></td><td>a</td></tr></table>", "\uFFFCa")
        assertText("<table></table><p>a</p>", "a")
        assertTrue(read("<table><tr><td>a</td></tr></table><table><tr><th>b</th></tr></table>").last().type is RichTextBlockType.Table)
        val nested = read("<table><tr><td><p>a</p><table><tr><th>b</th><th>c</th></tr></table><p>d</p></td><td><p>e</p></td></tr></table>")
        assertEquals(listOf("a", "", "d", "e"), nested.map { it.text })
        assertTrue(nested[1].type is RichTextBlockType.Table)
    }

    @Test
    fun anElementThatIsLeftOpenEndsWithItsCell() {
        assertEquals(
            listOf(listOf("h", "i"), listOf("code", "y")),
            texts("<table><tr><th>h</th><th>i</th></tr><tr><td><pre>code<td>y</table>"),
        )
        val blocks = read("<blockquote><table><caption>c</caption><tr><td><p>x<td><p>y</table>z</blockquote>")
        assertEquals(listOf("c", "", "z"), blocks.map { it.text })
        assertTrue(blocks.all { it.quote?.depth == 1 }, "$blocks")
    }

    @Test
    fun manyMergedCellsAndNestedTablesTakeLittle() {
        assertTrue(read("<table>" + "<tr><td colspan=1000 rowspan=60000>a</td></tr>".repeat(500) + "</table>").size <= 501)
        assertTrue(read("<table><tr><td>".repeat(3000) + "a").any { it.text == "a" })
        // Rows below a cell of a very wide table, each with one that goes on.
        val wide = "<tr>" + "<td>".repeat(20_000) + "<td rowspan=2></tr><tr>" + "<td>".repeat(20_001) + "</tr>"
        assertTrue(read("<table>$wide" + "<tr><td rowspan=2></td></tr><tr></tr>".repeat(5000) + "</table>").size <= 1)
        assertEquals(2, read("<table><tr><th colspan=9999>a</th></tr></table><p>b</p>").size)
    }

    @Test
    fun spacesInACellAreKept() {
        val table = RichTextTable(header = listOf(RichTextTableCell(" a  b\n c ")), rows = emptyList())
        val state = RichTextState().setRichTextDocument(RichTextDocument(listOf(RichTextBlock(type = RichTextBlockType.Table(table)))))
        assertEquals(table, table(state.toHtml()))
    }
}
