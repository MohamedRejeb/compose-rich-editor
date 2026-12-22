package com.mohamedrejeb.richeditor.document

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState

/** This table as a Markdown table. A line break in a cell becomes a space, because a row is one line. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextTable.toMarkdown(): String {
    val state = RichTextState()
    val alignmentRow = columnAlignments.map { alignment ->
        when (alignment) {
            TextAlign.Start, TextAlign.Left -> ":---"
            TextAlign.Center -> ":---:"
            TextAlign.End, TextAlign.Right -> "---:"
            else -> "---"
        }
    }
    val lines = listOf(header.map { it.toMarkdown(state) }, alignmentRow) +
        rows.map { row -> row.map { it.toMarkdown(state) } }
    return lines.joinToString("\n") { it.joinToString(separator = " | ", prefix = "| ", postfix = " |") }
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextTableCell.toMarkdown(state: RichTextState): String {
    if (text.isEmpty()) return ""
    state.setRichTextDocument(RichTextDocument(listOf(RichTextBlock(text = text, spans = spans))))
    return state.toMarkdown().trim().replace("|", "\\|").replace(LineBreaks, " ")
}

private val LineBreaks = Regex("[\\r\\n]+")
