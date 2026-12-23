package com.mohamedrejeb.richeditor.sample.common.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewer

@OptIn(ExperimentalRichTextApi::class)
private fun item(text: String, ordered: Boolean = false, indent: Int = 0, checked: Boolean? = null) =
    RichTextBlock(text = text, type = RichTextBlockType.ListItem(ordered = ordered, indent = indent, checked = checked))

@OptIn(ExperimentalRichTextApi::class)
private fun row(vararg cells: String) = cells.map { RichTextTableCell(it) }

@OptIn(ExperimentalRichTextApi::class)
private val answer = RichTextDocument(
    blocks = listOf(
        RichTextBlock(text = "Pick a sorting function", headingLevel = 2),
        RichTextBlock(
            text = "sortedBy returns a new list and keeps the order of equal items.",
            spans = listOf(RichTextSpanMark.CodeSpan(0..7), RichTextSpanMark.Bold(19..26)),
        ),
        RichTextBlock(
            text = "It takes O(n log n) steps, as the docs 1 say.",
            spans = listOf(RichTextSpanMark.Math(9..18), RichTextSpanMark.Link(39..39, "cite:kotlin-docs")),
        ),
        item("Choose the key", ordered = true),
        RichTextBlock(
            text = "val sorted = users.sortedBy { it.name }",
            type = RichTextBlockType.CodeBlock(language = "kotlin"),
            listDepth = 1,
        ),
        item("Check the result", ordered = true),
        item("Equal names stay in order", indent = 1),
        RichTextBlock(
            text = "The whole list is copied, which takes memory for a large one.",
            quote = RichTextQuote(alert = RichTextAlert.Warning),
        ),
        RichTextBlock(
            type = RichTextBlockType.Table(
                RichTextTable(
                    header = row("Function", "Result", "Time"),
                    rows = listOf(row("sortedBy", "A new list", "O(n log n)"), row("sortBy", "Sorts in place", "O(n log n)")),
                    columnAlignments = listOf(TextAlign.Start, TextAlign.Start, TextAlign.End),
                ),
            ),
        ),
        item("Read the docs", checked = true),
        item("Measure it", checked = false),
        RichTextBlock(type = RichTextBlockType.Divider),
        RichTextBlock(type = RichTextBlockType.Math(latex = "T(n) = O(n \\log n)")),
        RichTextBlock(text = "users -> sort -> list", type = RichTextBlockType.CodeBlock(language = "flow")),
    ),
)

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun ViewerSampleScreen(navigateBack: () -> Unit) {
    SampleScaffold(
        title = "Document viewer",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Each block of a document is a composable. The second panel replaces the code blocks, with a diagram for one language, and the formula and the citation in the text.")

            SamplePanel(title = "RichTextViewer") {
                SelectionContainer { RichTextViewer(document = answer) }
            }

            SamplePanel(title = "With its own blocks") {
                RichTextViewer(document = answer) {
                    inlineMath { formula ->
                        Text(
                            text = formula.latex,
                            style = formula.textStyle.copy(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic),
                        )
                    }
                    link(matches = { it.url.startsWith("cite:") }) { link -> Citation(link.text) }
                    codeBlock("flow") { block -> FlowDiagram(steps = block.code.split(" -> ")) }
                    codeBlock { block ->
                        Column {
                            Text(
                                text = block.language ?: "code",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                            DefaultContent()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Citation(number: String) {
    Text(
        text = number,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .padding(horizontal = 6.dp),
    )
}

@Composable
private fun FlowDiagram(steps: List<String>) {
    Column(modifier = Modifier.fillMaxWidth()) {
        steps.forEachIndexed { index, step ->
            Text(
                text = "${index + 1}  $step",
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .padding(vertical = 2.dp)
                    .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
