package com.mohamedrejeb.richeditor.sample.common.editorblocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.coil3.Coil3ImageLoader
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.model.EmbeddedBlocks
import com.mohamedrejeb.richeditor.model.LocalImageLoader
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor

private const val PollLanguage = "poll"
private const val ImageUrl = "https://picsum.photos/id/1015/600/300"

private val tripMarkdown = """
# Trip to Tunis

Tap the table to edit it. Tap anything else to select it, and press Backspace to remove it.

| Day | Plan |
| --- | --- |
| Friday | **Medina** and dinner |
| Saturday | Carthage |

Where do we eat?

```$PollLanguage
Couscous: 3
Seafood: 2
Pizza: 1
```

- [x] Book the train
- [ ] Pack

---

![A river between mountains]($ImageUrl)

The cost for each of us:

$$
\frac{total}{people}
$$

See you there.
""".trimIndent()

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun EditorBlocksSampleScreen(navigateBack: () -> Unit) {
    val state = remember {
        RichTextState().apply {
            config.embeddedBlocks = EmbeddedBlocks(
                tables = true,
                images = true,
                math = true,
                codeLanguages = setOf(PollLanguage),
            )
            setMarkdown(tripMarkdown)
        }
    }

    SampleScaffold(
        title = "Editor blocks",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Tables, images, formulas and a poll of this app are composables inside the editor.")

            InsertButtons(state)

            CompositionLocalProvider(LocalImageLoader provides Coil3ImageLoader) {
                RichTextEditor(
                    state = state,
                    blocks = {
                        divider { HorizontalDivider(color = MaterialTheme.colorScheme.outline) }
                        math { formula, onLatexChange -> Formula(formula.latex, isEditable, onLatexChange) }
                        codeBlock(PollLanguage) { block, onCodeChange -> Poll(block.code, isEditable, onCodeChange) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SamplePanel(title = "Saved as Markdown") {
                // Reading the text makes this follow each edit.
                val markdown = remember(state.annotatedString) { state.toMarkdown() }
                Text(markdown, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun InsertButtons(state: RichTextState) {
    // A button that takes the focus would take the selection from the editor.
    val keepFocus = Modifier.focusProperties { canFocus = false }

    FlowRow {
        TextButton(onClick = { state.insertTable(newTable()) }, modifier = keepFocus) { Text("Table") }
        TextButton(onClick = { state.insertCodeBlock("Yes: 0\nNo: 0", PollLanguage) }, modifier = keepFocus) { Text("Poll") }
        TextButton(onClick = { state.insertImage(ImageUrl, description = "A river") }, modifier = keepFocus) { Text("Image") }
        TextButton(onClick = { state.insertMathBlock("a^2 + b^2 = c^2") }, modifier = keepFocus) { Text("Formula") }
        TextButton(onClick = { state.insertDivider() }, modifier = keepFocus) { Text("Divider") }
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun newTable() = RichTextTable(
    header = listOf(RichTextTableCell("Name"), RichTextTableCell("Value")),
    rows = listOf(listOf(RichTextTableCell(""), RichTextTableCell(""))),
)

/** One option on each line, as `name: votes`. A tap votes, which is one undo step of the editor. */
@Composable
private fun Poll(code: String, isEditable: Boolean, onCodeChange: (String) -> Unit) {
    val options = code.lines().filter { it.isNotBlank() }.map { line ->
        line.substringBeforeLast(':').trim() to (line.substringAfterLast(':', "").trim().toIntOrNull() ?: 0)
    }
    val total = options.sumOf { it.second }.coerceAtLeast(1)

    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { index, (name, votes) ->
                val vote = {
                    onCodeChange(
                        options.mapIndexed { at, option -> "${option.first}: ${option.second + if (at == index) 1 else 0}" }
                            .joinToString("\n"),
                    )
                }
                Column(Modifier.fillMaxWidth().clickable(enabled = isEditable, onClick = vote)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        Text(votes.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LinearProgressIndicator(progress = { votes / total.toFloat() }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** The library draws no formulas, so an app puts its LaTeX renderer here. */
@Composable
private fun Formula(latex: String, isEditable: Boolean, onLatexChange: (String) -> Unit) {
    var isEditing by remember { mutableStateOf(false) }
    var edited by remember(latex) { mutableStateOf(latex) }

    if (isEditing && isEditable) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(edited, onValueChange = { edited = it }, modifier = Modifier.weight(1f))
            TextButton(onClick = { isEditing = false; onLatexChange(edited) }) { Text("Done") }
        }
    } else {
        Text(
            text = latex,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            modifier = Modifier.clickable(enabled = isEditable) { isEditing = true }.padding(8.dp),
        )
    }
}
