package com.mohamedrejeb.richeditor.sample.common.aichat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.toMarkdown
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditorDefaults
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** The answer in an editor, where the model can write a part of it again and the user accepts or rejects that. */
@OptIn(ExperimentalRichTextApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun AnswerEditor(
    answer: RichTextDocument,
    model: ChatModel,
    onDone: (markdown: String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberRichTextState {
        setRichTextDocument(answer, selection = TextRange.Zero)
        // The buttons below work on the selection.
        config.preserveSelectionOnFocusLoss = true
    }
    val linkColor = MaterialTheme.colorScheme.primary
    LaunchedEffect(state, linkColor) { state.config.linkColor = linkColor }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var hasFailed by remember { mutableStateOf(false) }

    fun improve() {
        val range = state.selectionOrParagraph()
        val text = state.toRichTextDocument(range).toMarkdown()
        if (text.isBlank()) return
        hasFailed = false
        job = scope.launch {
            try {
                state.suggestMarkdown(model.stream(IMPROVE + text), textRange = range)
            } catch (e: Throwable) { // Not only Exception: on web, a failed request can be an Error.
                ensureActive()
                hasFailed = true
            }
        }
    }

    // The editor keeps the focus, so the user can go on typing.
    val noFocus = Modifier.focusProperties { canFocus = false }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        Row {
            // While text waits for the user, an undo rejects it.
            TextButton(onClick = { state.history.undo() }, enabled = state.history.canUndo, modifier = noFocus) { Text("Undo") }
            TextButton(onClick = { state.history.redo() }, enabled = state.history.canRedo, modifier = noFocus) { Text("Redo") }
        }
        RichTextEditor(
            state = state,
            // Quote bars and code backgrounds are drawn behind the container, so it has no color.
            colors = RichTextEditorDefaults.richTextEditorColors(containerColor = Color.Transparent),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        if (hasFailed) Text("The connection was lost.", color = MaterialTheme.colorScheme.error)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            val edit = state.suggestedEdit
            when {
                edit == null -> {
                    OutlinedButton(onClick = ::improve, modifier = noFocus) {
                        Text(if (state.selection.collapsed) "Improve this paragraph" else "Improve this text")
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.weight(1f)) {
                        TextButton(onClick = onCancel) { Text("Cancel") }
                        Button(onClick = { onDone(state.toRichTextDocument().toMarkdown()) }) { Text("Done") }
                    }
                }

                edit.isStreaming -> {
                    Text("Writing…", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { job?.cancel() }, modifier = noFocus) { Text("Stop") }
                }

                else -> {
                    Text("Keep the new text?", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = edit::reject, modifier = noFocus) { Text("Reject") }
                    Button(onClick = edit::accept, modifier = noFocus) { Text("Accept") }
                }
            }
        }
    }
}

/** The selection, or all of the paragraph the caret is in. */
private fun RichTextState.selectionOrParagraph(): TextRange {
    if (!selection.collapsed) return selection
    val paragraph = annotatedString.paragraphStyles.lastOrNull { it.start <= selection.min } ?: return selection
    return TextRange(paragraph.start, paragraph.end)
}
