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
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.fromMarkdown
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewer

// What an AI model could answer.
private val answerMarkdown = """
    ## Pick a sorting function

    `sortedBy` returns a **new list** and keeps the order of equal items.

    It takes \(O(n \log n)\) steps, as the docs [1](cite:kotlin-docs) say.

    1. Choose the key

        ```kotlin
        val sorted = users.sortedBy { it.name }
        ```

    2. Check the result
        - Equal names stay in order

    > [!WARNING]
    > The whole list is copied, which takes memory for a large one.

    | Function | Result | Time |
    | :--- | :--- | ---: |
    | sortedBy | A new list | O(n log n) |
    | sortBy | Sorts in place | O(n log n) |

    - [x] Read the docs
    - [ ] Measure it

    ---

    \[
    T(n) = O(n \log n)
    \]

    ```flow
    users -> sort -> list
    ```
""".trimIndent()

@OptIn(ExperimentalRichTextApi::class)
private val answer = RichTextDocument.fromMarkdown(answerMarkdown)

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun ViewerSampleScreen(navigateBack: () -> Unit) {
    SampleScaffold(
        title = "Document viewer",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("The document is read from Markdown. Each block is a composable. The second panel replaces the code blocks, with a diagram for one language, and the formula and the citation in the text.")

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
