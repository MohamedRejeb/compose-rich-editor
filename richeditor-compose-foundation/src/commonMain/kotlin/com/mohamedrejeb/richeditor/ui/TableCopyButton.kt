package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter

private const val CopyTableDescription: String = "Copy table"

/**
 * A small button that copies [table] to the clipboard as a Markdown table. A viewer draws one below
 * each table unless [TableStyle.showCopyButton] is false. Use it in a `table` entry to place it
 * elsewhere or to translate its description.
 *
 * @param tint the colour of the icon.
 * @param contentDescription what accessibility services call the button. Pass a translated
 * string for other languages.
 * @param onCopied called after the table was copied, to show feedback.
 */
@ExperimentalRichTextApi
@Composable
public fun TableCopyButton(
    table: RichTextTable,
    modifier: Modifier = Modifier,
    tint: Color = CopyButtonTint,
    contentDescription: String = CopyTableDescription,
    onCopied: () -> Unit = {},
) {
    CopyButton(
        text = { MarkdownDocumentWriter.tableLines(table).joinToString("\n") },
        modifier = modifier,
        tint = tint,
        contentDescription = contentDescription,
        onCopied = onCopied,
    )
}
