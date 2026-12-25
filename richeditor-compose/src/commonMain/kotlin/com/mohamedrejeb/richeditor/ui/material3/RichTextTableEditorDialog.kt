package com.mohamedrejeb.richeditor.ui.material3

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.withColumnInserted
import com.mohamedrejeb.richeditor.document.withColumnRemoved
import com.mohamedrejeb.richeditor.document.withRowInserted
import com.mohamedrejeb.richeditor.document.withRowRemoved
import com.mohamedrejeb.richeditor.document.withCellText
import com.mohamedrejeb.richeditor.ui.EditorBlocksStyle
import com.mohamedrejeb.richeditor.ui.LocalEditorBlocksStyle

private val CellWidth = 120.dp

/**
 * The texts of a [RichTextTableEditorDialog]. Pass translated ones for other languages.
 *
 * @property cellDescription what accessibility services call a cell. Both numbers start at 1, and the header is row 1.
 */
@ExperimentalRichTextApi
@Immutable
public class RichTextTableEditorLabels(
    public val title: String = "Edit table",
    public val save: String = "Save",
    public val cancel: String = "Cancel",
    public val addRow: String = "Add row",
    public val removeRow: String = "Remove row",
    public val addColumn: String = "Add column",
    public val removeColumn: String = "Remove column",
    public val cellDescription: (row: Int, column: Int) -> String = { row, column -> "Row $row, column $column" },
)

/**
 * A simple editor for a [table]: a field for each cell, and buttons to add and remove rows and columns beside the cell in
 * use. A Material 3 editor opens it for a tap on a table, unless the app has a `table` entry of its own. Formatting in
 * the cells is kept, but cannot be changed here.
 *
 * ```kotlin
 * table { table, onTableChange ->
 *     var isOpen by remember { mutableStateOf(false) }
 *     Box(Modifier.clickable { isOpen = true }) { DefaultContent() }
 *     if (isOpen) RichTextTableEditorDialog(table, onTableChange, onDismissRequest = { isOpen = false }, labels = translated)
 * }
 * ```
 *
 * @param onTableChange called once with the new table when the user saves a change.
 * @param onDismissRequest called when the dialog should close, also after it saved.
 */
@ExperimentalRichTextApi
@Composable
public fun RichTextTableEditorDialog(
    table: RichTextTable,
    onTableChange: (RichTextTable) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    labels: RichTextTableEditorLabels = RichTextTableEditorLabels(),
) {
    var edited by remember(table) { mutableStateOf(table) }
    // The cell in use. The header is row 0.
    var row by remember(table) { mutableStateOf(table.rows.size) }
    var column by remember(table) { mutableStateOf(table.columnCount - 1) }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = { Text(labels.title) },
        confirmButton = {
            TextButton(onClick = {
                if (edited != table) onTableChange(edited)
                onDismissRequest()
            }) { Text(labels.save) }
        },
        dismissButton = { TextButton(onClick = onDismissRequest) { Text(labels.cancel) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.horizontalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    (listOf(edited.header) + edited.rows).forEachIndexed { rowIndex, cells ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            cells.forEachIndexed { columnIndex, cell ->
                                key(columnIndex) {
                                    TableCellField(
                                        text = cell.text,
                                        onTextChange = { edited = edited.withCellText(rowIndex, columnIndex, it) },
                                        isHeader = rowIndex == 0,
                                        isInUse = rowIndex == row && columnIndex == column,
                                        description = labels.cellDescription(rowIndex + 1, columnIndex + 1),
                                        onFocus = {
                                            row = rowIndex
                                            column = columnIndex
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                FlowRow(Modifier.padding(top = 8.dp)) {
                    TextButton(onClick = { edited = edited.withRowInserted(row); row++ }) { Text(labels.addRow) }
                    TextButton(
                        onClick = {
                            edited = edited.withRowRemoved(row - 1)
                            row = row.coerceAtMost(edited.rows.size)
                        },
                        // Every table has a header.
                        enabled = row in 1..edited.rows.size,
                    ) { Text(labels.removeRow) }
                    TextButton(onClick = { edited = edited.withColumnInserted(column + 1); column++ }) { Text(labels.addColumn) }
                    TextButton(
                        onClick = {
                            edited = edited.withColumnRemoved(column)
                            column = column.coerceAtMost(edited.columnCount - 1)
                        },
                        enabled = edited.columnCount > 1,
                    ) { Text(labels.removeColumn) }
                }
            }
        },
    )
}

@Composable
private fun TableCellField(
    text: String,
    onTextChange: (String) -> Unit,
    isHeader: Boolean,
    isInUse: Boolean,
    description: String,
    onFocus: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.width(CellWidth).border(1.dp, if (isInUse) colors.primary else colors.outlineVariant, shape)) {
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = LocalContentColor.current,
                fontWeight = if (isHeader) FontWeight.Bold else null,
            ),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier
                .width(CellWidth)
                .padding(8.dp)
                .onFocusChanged { if (it.isFocused) onFocus() }
                .semantics { contentDescription = description },
        )
    }
}

/** The blocks of the editor around this, or of the app, with the look of Material 3 for what is not given. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun materialEditorBlocksStyle(): EditorBlocksStyle {
    val given = LocalEditorBlocksStyle.current
    val style = given.style ?: RichTextViewerDefaults.editorStyle()
    return remember(given, style) {
        EditorBlocksStyle(
            blocks = given.blocks,
            style = style,
            tableEditor = given.tableEditor ?: { table, onTableChange, onDismiss ->
                RichTextTableEditorDialog(table, onTableChange, onDismiss)
            },
            look = given.look,
        )
    }
}
