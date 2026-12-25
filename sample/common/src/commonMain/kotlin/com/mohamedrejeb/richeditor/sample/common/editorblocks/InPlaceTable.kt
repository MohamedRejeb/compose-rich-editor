package com.mohamedrejeb.richeditor.sample.common.editorblocks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichText
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import kotlinx.coroutines.delay

private data class CellPosition(val row: Int, val column: Int)

/**
 * A table whose cells are edited where they are. Use it as the `table` entry of an editor.
 *
 * Only the cell in use is an editor, the others are plain rich text, so a long table stays quick. Row 0 is the header.
 *
 * @param onFocusedCellChange gets the state of the cell in use, so a toolbar can work on it, and null when the caret
 * leaves the table.
 * @param onLeave called when Tab or Enter goes on from the last cell, or an arrow key goes out of the table.
 */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun InPlaceTable(
    table: RichTextTable,
    onTableChange: (RichTextTable) -> Unit,
    isEditable: Boolean,
    textStyle: TextStyle,
    onFocusedCellChange: (RichTextState?) -> Unit,
    onLeave: (forward: Boolean) -> Unit,
    borderColor: Color = MaterialTheme.colorScheme.outline,
    headerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
) {
    var active by remember { mutableStateOf<CellPosition?>(null) }
    val rows = listOf(table.header) + table.rows
    val current = active?.takeIf { isEditable && it.row < rows.size && it.column < table.columnCount }

    // The buttons stay for a moment after the cell lost the focus. Without that, a press below the table moves what is
    // pressed up before the finger is lifted, and the tap is lost.
    var hasButtons by remember { mutableStateOf(false) }
    LaunchedEffect(current == null) {
        if (current == null) delay(300)
        hasButtons = current != null
    }

    // The changes of a cell and the buttons always start from the newest table.
    val latestTable by rememberUpdatedState(table)
    val latestOnTableChange by rememberUpdatedState(onTableChange)

    fun move(from: CellPosition, forward: Boolean) {
        val index = from.row * table.columnCount + from.column + if (forward) 1 else -1
        if (index in 0 until rows.size * table.columnCount) {
            active = CellPosition(index / table.columnCount, index % table.columnCount)
        } else {
            active = null
            onLeave(forward)
        }
    }

    Column {
        Column(Modifier.border(1.dp, borderColor)) {
            rows.forEachIndexed { row, cells ->
                Row(
                    Modifier
                        .height(IntrinsicSize.Min)
                        .background(if (row == 0) headerColor else Color.Transparent),
                ) {
                    cells.forEachIndexed { column, cell ->
                        val position = CellPosition(row, column)
                        key(column) {
                            Cell(
                                cell = cell,
                                description = if (row == 0) "Header ${column + 1}" else "Row $row, column ${column + 1}",
                                isActive = current == position,
                                isEditable = isEditable,
                                textStyle = textStyle.copy(
                                    fontWeight = if (row == 0) FontWeight.Bold else textStyle.fontWeight,
                                    textAlign = table.columnAlignments[column],
                                ),
                                onCellChange = { latestOnTableChange(latestTable.withCell(position, it)) },
                                onActivate = { active = position },
                                onFocusChange = { state ->
                                    onFocusedCellChange(state)
                                    if (state == null && active == position) active = null
                                },
                                onMove = { forward -> move(position, forward) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .border(0.5.dp, borderColor),
                            )
                        }
                    }
                }
            }
        }
        if (hasButtons) {
            TableButtons(table, current) { changed, next ->
                active = next
                onTableChange(changed)
            }
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun Cell(
    cell: RichTextTableCell,
    description: String,
    isActive: Boolean,
    isEditable: Boolean,
    textStyle: TextStyle,
    onCellChange: (RichTextTableCell) -> Unit,
    onActivate: () -> Unit,
    onFocusChange: (RichTextState?) -> Unit,
    onMove: (forward: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = remember { RichTextState().apply { setCell(cell) } }

    // What the state holds, as the table knows it. Undo in the text around the table changes the cell from outside.
    var known by remember { mutableStateOf(cell) }
    LaunchedEffect(cell) {
        if (cell != known) {
            known = cell
            state.setCell(cell)
        }
    }

    Box(modifier) {
        if (isActive) {
            val focusRequester = remember { FocusRequester() }
            val latestOnCellChange by rememberUpdatedState(onCellChange)
            val latestOnFocusChange by rememberUpdatedState(onFocusChange)
            var hasFocus by remember { mutableStateOf(false) }

            LaunchedEffect(state) {
                state.selection = TextRange(state.annotatedString.length)
                focusRequester.requestFocus()
                snapshotFlow { state.annotatedString }.collect {
                    val edited = state.toCell()
                    if (edited != known) {
                        known = edited
                        latestOnCellChange(edited)
                    }
                }
            }
            DisposableEffect(Unit) {
                onDispose { if (hasFocus) latestOnFocusChange(null) }
            }

            BasicRichTextEditor(
                state = state,
                // Enter goes to the next cell, also on a phone's keyboard, and a paste stays one line.
                singleParagraph = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                keyboardActions = KeyboardActions(onNext = { onMove(true) }),
                textStyle = textStyle,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                contentPadding = PaddingValues(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged {
                        if (it.isFocused == hasFocus) return@onFocusChanged
                        hasFocus = it.isFocused
                        onFocusChange(if (it.isFocused) state else null)
                    }
                    .onPreviewKeyEvent { event -> state.moveOnKey(event, onMove) }
                    .semantics { contentDescription = description },
            )
        } else {
            BasicRichText(
                state = state,
                style = textStyle,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .clickable(enabled = isEditable, onClickLabel = "Edit", onClick = onActivate)
                    .padding(8.dp),
            )
        }
    }
}

/** Tab and Enter go to the next cell, an arrow key does so at the end of the text. */
private fun RichTextState.moveOnKey(event: KeyEvent, onMove: (forward: Boolean) -> Unit): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val forward = when (event.key) {
        Key.Tab -> !event.isShiftPressed
        Key.Enter, Key.NumPadEnter -> true
        Key.DirectionRight -> if (selection == TextRange(annotatedString.length)) true else return false
        Key.DirectionLeft -> if (selection == TextRange.Zero) false else return false
        else -> return false
    }
    onMove(forward)
    return true
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun TableButtons(
    table: RichTextTable,
    active: CellPosition?,
    onChange: (table: RichTextTable, active: CellPosition?) -> Unit,
) {
    @Composable
    fun Action(label: String, enabled: Boolean = true, onClick: () -> Unit) {
        // A button that takes the focus would end the editing of the cell.
        TextButton(onClick, Modifier.focusProperties { canFocus = false }, enabled && active != null) {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }

    val (row, column) = active ?: CellPosition(0, 0)
    Row {
        Action("+ Row") { onChange(table.withRowBelow(row), CellPosition(row + 1, 0)) }
        Action("+ Column") { onChange(table.withColumnAfter(column), CellPosition(row, column + 1)) }
        // The header stays, since Markdown has no table without one.
        Action("- Row", enabled = row > 0) { onChange(table.withoutRow(row), null) }
        Action("- Column", enabled = table.columnCount > 1) { onChange(table.withoutColumn(column), null) }
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextState.setCell(cell: RichTextTableCell) {
    setRichTextDocument(RichTextDocument(listOf(RichTextBlock(text = cell.text, spans = cell.spans))))
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextState.toCell(): RichTextTableCell =
    toRichTextDocument().blocks.firstOrNull()?.let { RichTextTableCell(it.text, it.spans) } ?: RichTextTableCell("")

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextTable.withCell(position: CellPosition, cell: RichTextTableCell): RichTextTable {
    fun List<RichTextTableCell>.changed() = mapIndexed { column, old -> if (column == position.column) cell else old }
    return RichTextTable(
        header = if (position.row == 0) header.changed() else header,
        rows = rows.mapIndexed { index, row -> if (index == position.row - 1) row.changed() else row },
        columnAlignments = columnAlignments,
    )
}

/** [row] counts the header, so it is also the place of the new row among the rows below the header. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextTable.withRowBelow(row: Int): RichTextTable =
    RichTextTable(header, rows.toMutableList().apply { add(row, emptyList()) }, columnAlignments)

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextTable.withoutRow(row: Int): RichTextTable =
    RichTextTable(header, rows.filterIndexed { index, _ -> index != row - 1 }, columnAlignments)

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextTable.withColumnAfter(column: Int): RichTextTable {
    fun <T> List<T>.added(item: T) = toMutableList().apply { add(column + 1, item) }
    return RichTextTable(
        header = header.added(RichTextTableCell("")),
        rows = rows.map { it.added(RichTextTableCell("")) },
        columnAlignments = columnAlignments.added(columnAlignments[column]),
    )
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextTable.withoutColumn(column: Int): RichTextTable {
    fun <T> List<T>.removed() = filterIndexed { index, _ -> index != column }
    return RichTextTable(header.removed(), rows.map { it.removed() }, columnAlignments.removed())
}
