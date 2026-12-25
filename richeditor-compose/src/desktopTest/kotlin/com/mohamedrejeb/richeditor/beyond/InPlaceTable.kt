@file:OptIn(ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.beyond

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.*
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor

/**
 * Tables whose cells are edited where they are, written only with what an app gets from the 1.5 branch. The cell in use is a
 * rich text editor of its own and the others are plain text, as in a spreadsheet, or every cell is an editor.
 */
@Composable
internal fun InPlaceTable(
    table: RichTextTable,
    onTableChange: (RichTextTable) -> Unit,
    textStyle: TextStyle,
    everyCellIsAnEditor: Boolean = false,
    onActiveState: (RichTextState?) -> Unit = {},
    onLeave: (forward: Boolean) -> Unit = {},
) {
    var active by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val latest by rememberUpdatedState(table)
    val rows = listOf(table.header) + table.rows

    fun move(row: Int, column: Int, forward: Boolean) {
        val index = row * table.columnCount + column + if (forward) 1 else -1
        when {
            index < 0 || index >= rows.size * table.columnCount -> { active = null; onActiveState(null); onLeave(forward) }
            else -> active = index / table.columnCount to index % table.columnCount
        }
    }

    Column(Modifier.border(1.dp, Color.Gray)) {
        rows.forEachIndexed { r, cells ->
            Row(Modifier.height(IntrinsicSize.Min)) {
                cells.forEachIndexed { c, cell ->
                    val style = if (r == 0) textStyle.copy(fontWeight = FontWeight.Bold) else textStyle
                    Box(Modifier.weight(1f).fillMaxHeight().border(0.5.dp, Color.LightGray).padding(6.dp)) {
                        if (everyCellIsAnEditor || active == r to c) {
                            CellEditor(
                                cell, style, isActive = active == r to c, Modifier.testTag("cell-$r-$c"),
                                onChange = { onTableChange(latest.with(r, c, it)) },
                                onFocus = { active = r to c; onActiveState(it) },
                                onMove = { move(r, c, it) },
                            )
                        } else {
                            BasicText(cell.text, Modifier.fillMaxWidth().testTag("cell-$r-$c").clickable { active = r to c }, style = style)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CellEditor(
    cell: RichTextTableCell, style: TextStyle, isActive: Boolean, modifier: Modifier,
    onChange: (RichTextTableCell) -> Unit, onFocus: (RichTextState) -> Unit, onMove: (Boolean) -> Unit,
) {
    val state = remember { RichTextState().also { it.setCell(cell) } }
    val focus = remember { FocusRequester() }
    var written by remember { mutableStateOf(cell) }
    LaunchedEffect(isActive) { if (isActive) focus.requestFocus() }
    // An undo in the text around the table gives the cell another content.
    LaunchedEffect(cell) { if (cell != written) { written = cell; state.setCell(cell) } }
    LaunchedEffect(state) {
        snapshotFlow { state.annotatedString }.collect {
            val now = state.toCell()
            if (now != written) { written = now; onChange(now) }
        }
    }
    BasicRichTextEditor(
        state = state,
        modifier = modifier.fillMaxWidth().focusRequester(focus)
            .onFocusChanged { if (it.isFocused) onFocus(state) }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val atStart = state.selection == TextRange(0)
                val atEnd = state.selection == TextRange(state.annotatedString.length)
                when {
                    event.key == Key.Tab -> { onMove(!event.isShiftPressed); true }
                    event.key == Key.Enter -> { onMove(true); true }
                    event.key == Key.DirectionRight && atEnd -> { onMove(true); true }
                    event.key == Key.DirectionLeft && atStart -> { onMove(false); true }
                    else -> false
                }
            },
        textStyle = style,
    )
}

private fun RichTextState.setCell(cell: RichTextTableCell) = setRichTextDocument(RichTextDocument(listOf(RichTextBlock(cell.text, spans = cell.spans))))
private fun RichTextState.toCell(): RichTextTableCell = toRichTextDocument().blocks.first().let { RichTextTableCell(it.text, it.spans) }

private fun RichTextTable.with(row: Int, column: Int, cell: RichTextTableCell): RichTextTable {
    fun List<RichTextTableCell>.changed() = mapIndexed { i, old -> if (i == column) cell else old }
    return RichTextTable(if (row == 0) header.changed() else header, rows.mapIndexed { i, r -> if (i == row - 1) r.changed() else r }, columnAlignments)
}
