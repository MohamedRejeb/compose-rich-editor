package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAny
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import com.mohamedrejeb.richeditor.ui.RichTextViewerSlots
import com.mohamedrejeb.richeditor.ui.TableCopyButton
import com.mohamedrejeb.richeditor.ui.TableStyle

private val BorderWidth = 1.dp

/** A column is not made narrower than this, or than its longest word, to fit the table in the viewer. */
private val MinColumnWidth = 96.dp

/** A column of a table that scrolls sideways is not wider than this, and neither is an image in a cell. */
private val MaxColumnWidth = 240.dp

/** The width of a column without any text. */
private val EmptyColumnWidth = 24.dp

@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun ViewerTable(table: RichTextTable, context: ViewerContext) {
    val style = context.style.table
    val room = remember { TableRoom() }
    Column(horizontalAlignment = Alignment.End) {
        TableGrid(
            table = table,
            context = context,
            room = room,
            modifier = Modifier.fitOrFillWidth(room).horizontalScroll(rememberScrollState()),
        )
        if (style.showCopyButton) TableCopyButton(table)
    }
}

/**
 * The width a table has before it scrolls, set each time its height is asked for or measured. A
 * parent that asks for the height does not get the width to the table otherwise: a node that scrolls
 * leaves it out.
 */
private class TableRoom(var width: Int = Constraints.Infinity)

/**
 * Tells content that scrolls sideways how wide the viewer is, which it cannot see itself. When the
 * content does not fit, it is given that width as its minimum, and can wrap its text to meet it.
 */
private fun Modifier.fitOrFillWidth(room: TableRoom): Modifier = layout { measurable, constraints ->
    room.width = constraints.maxWidth
    val fits = measurable.maxIntrinsicWidth(Constraints.Infinity) <= constraints.maxWidth
    val placeable = measurable.measure(
        constraints.copy(minWidth = if (fits) 0 else constraints.maxWidth, minHeight = 0)
    )
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Where the lines between columns and rows are, from the start and the top. */
private class TableLines(val columns: List<Int>, val rows: List<Int>)

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun TableGrid(table: RichTextTable, context: ViewerContext, room: TableRoom, modifier: Modifier) {
    val style = context.style.table
    val headerTextStyle = remember(context.textStyle, style) { context.textStyle.mergeSized(style.headerTextStyle) }
    var lines by remember { mutableStateOf<TableLines?>(null) }
    val imageLimit = with(LocalDensity.current) { MaxColumnWidth.roundToPx() }
    val measurePolicy = remember(table.columnCount) { TableMeasurePolicy(table.columnCount, room) { lines = it } }

    Layout(
        content = {
            (listOf(table.header) + table.rows).forEachIndexed { row, cells ->
                key(row) {
                    TableRowCells(
                        row = TableRow(row, cells, table.columnAlignments),
                        textStyle = if (row == 0) headerTextStyle else context.textStyle,
                        style = context.style,
                        entries = context.inlineEntries,
                        imageLimit = imageLimit,
                    )
                }
            }
        },
        modifier = modifier
            .semantics { collectionInfo = CollectionInfo(rowCount = table.rows.size + 1, columnCount = table.columnCount) }
            .drawBehind { lines?.let { drawTable(it, style) } },
        measurePolicy = measurePolicy,
    )
}

/** What a row shows. It is compared by its content, so a row that stays is not composed again when others are added. */
@OptIn(ExperimentalRichTextApi::class)
@Immutable
private data class TableRow(val index: Int, val cells: List<RichTextTableCell>, val alignments: List<TextAlign>)

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun TableRowCells(row: TableRow, textStyle: TextStyle, style: RichTextStyle, entries: RichTextViewerSlots?, imageLimit: Int) {
    row.cells.forEachIndexed { column, cell ->
        // A short table can be filled up with thousands of empty cells. The first cell of a
        // row gives an empty row its height.
        if (column > 0 && cell.text.isEmpty()) return@forEachIndexed
        Box(
            modifier = Modifier
                .then(CellPosition(row.index, column, hasImage = cell.spans.fastAny { it is RichTextSpanMark.Image }))
                .semantics { collectionItemInfo = CollectionItemInfo(row.index, 1, column, 1) }
                .padding(style.table.cellPadding),
            // The text is as wide as its column, so its alignment shows.
            propagateMinConstraints = true,
        ) {
            ViewerText(
                text = cell.text,
                spans = cell.spans,
                textStyle = textStyle.merge(TextStyle(textAlign = row.alignments[column])),
                style = style,
                entries = entries,
                imageLimit = imageLimit,
            )
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun DrawScope.drawTable(lines: TableLines, style: TableStyle) {
    val border = BorderWidth.toPx()
    drawRect(style.headerBackground, size = Size(size.width, lines.rows[1] + border))
    lines.rows.forEach { y ->
        drawRect(style.borderColor, topLeft = Offset(0f, y.toFloat()), size = Size(size.width, border))
    }
    // Between the horizontal lines, so a translucent colour is not drawn twice where they cross.
    lines.rows.zipWithNext { top, bottom ->
        lines.columns.forEach { start ->
            val x = if (layoutDirection == LayoutDirection.Rtl) size.width - start - border else start.toFloat()
            drawRect(style.borderColor, topLeft = Offset(x, top + border), size = Size(border, bottom - top - border))
        }
    }
}

/** Tells the table where a cell goes, and whether it has an image, which shrinks with its column. */
private data class CellPosition(val row: Int, val column: Int, val hasImage: Boolean) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@CellPosition
}

private val IntrinsicMeasurable.cell: CellPosition get() = parentData as CellPosition

/** Measures the cells of a table with [columnCount] columns. Each has a [CellPosition], and empty ones can be missing. */
private class TableMeasurePolicy(
    private val columnCount: Int,
    private val room: TableRoom,
    private val onLines: (TableLines) -> Unit,
) : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val border = BorderWidth.roundToPx()
        val widths = columnWidths(measurables, viewerWidth = constraints.minWidth)
        val placeables = measurables.map { it.measure(Constraints.fixedWidth(widths[it.cell.column])) }
        val rowHeights = rowHeights(measurables) { placeables[it].height }
        val columnLines = widths.runningFold(0) { start, width -> start + border + width }
        val rowLines = rowHeights.runningFold(0) { top, height -> top + border + height }

        return layout(columnLines.last() + border, rowLines.last() + border) {
            onLines(TableLines(columnLines, rowLines))
            placeables.forEachIndexed { index, placeable ->
                val (row, column) = measurables[index].cell
                placeable.placeRelative(columnLines[column] + border, rowLines[row] + border)
            }
        }
    }

    private inline fun rowHeights(cells: List<IntrinsicMeasurable>, heightOf: (index: Int) -> Int): List<Int> {
        val heights = IntArray(cells.last().cell.row + 1)
        cells.forEachIndexed { index, cell -> heights[cell.cell.row] = maxOf(heights[cell.cell.row], heightOf(index)) }
        return heights.asList()
    }

    /** The widths that show all text on one line, or narrower ones when [viewerWidth] is set and too small. */
    private fun Density.columnWidths(cells: List<IntrinsicMeasurable>, viewerWidth: Int): List<Int> {
        val border = BorderWidth.roundToPx()
        val natural = IntArray(columnCount) { EmptyColumnWidth.roundToPx() }
        cells.forEach { cell ->
            val column = cell.cell.column
            natural[column] = maxOf(natural[column], cell.maxIntrinsicWidth(Constraints.Infinity)).coerceAtMost(MaxContentWidth)
        }
        val narrowest = IntArray(columnCount) { MinColumnWidth.roundToPx() }
        if (viewerWidth > 0) cells.forEach { cell ->
            val column = cell.cell.column
            // The least width of a text is the one of its longest word.
            if (!cell.cell.hasImage) narrowest[column] = maxOf(narrowest[column], cell.minIntrinsicWidth(Constraints.Infinity))
        }
        return fitColumns(
            natural = natural.toList(),
            available = viewerWidth - border * (columnCount + 1),
            minWidths = narrowest.toList(),
            maxWidth = MaxColumnWidth.roundToPx(),
            isLimited = viewerWidth > 0,
        )
    }

    private fun IntrinsicMeasureScope.tableWidth(cells: List<IntrinsicMeasurable>): Int =
        columnWidths(cells, viewerWidth = 0).sum() + BorderWidth.roundToPx() * (columnCount + 1)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        tableWidth(measurables)

    // A table that is too wide scrolls, so it asks for no more than one column.
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        minOf(tableWidth(measurables), MinColumnWidth.roundToPx())

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int {
        val available = if (width == Constraints.Infinity) room.width else width
        val limit = if (tableWidth(measurables) <= available) 0 else available
        val widths = columnWidths(measurables, viewerWidth = limit)
        val rowHeights = rowHeights(measurables) { index ->
            measurables[index].let { it.maxIntrinsicHeight(widths[it.cell.column]) }
        }
        return rowHeights.sum() + BorderWidth.roundToPx() * (rowHeights.size + 1)
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        maxIntrinsicHeight(measurables, width)
}

/**
 * The width of each column. Columns keep their [natural] width when it fits in [available] or there
 * is no limit. Else each one gives up width down to its one of [minWidths], or to [maxWidth] when
 * that is less, the widest the most. When that is still too wide, the table scrolls, with columns of at
 * most [maxWidth].
 */
internal fun fitColumns(
    natural: List<Int>,
    available: Int,
    minWidths: List<Int>,
    maxWidth: Int,
    isLimited: Boolean,
): List<Int> {
    val total = natural.sumOf { it.toLong() }
    if (!isLimited || total <= available) return natural
    val narrowest = natural.zip(minWidths) { full, narrow -> minOf(full, narrow, maxWidth) }
    val spare = available - narrowest.sumOf { it.toLong() }
    if (spare < 0) return natural.map { minOf(it, maxWidth) }
    val wanted = total - narrowest.sumOf { it.toLong() }
    return natural.zip(narrowest) { full, narrow -> narrow + ((full - narrow) * spare / wanted).toInt() }
}
