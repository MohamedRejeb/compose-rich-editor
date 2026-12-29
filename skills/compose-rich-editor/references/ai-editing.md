# Let an AI model edit the text

Since 1.5.0. Everything on this page is experimental and needs `@OptIn(ExperimentalRichTextApi::class)`.

`state.suggestMarkdown(flow)` replaces the selection with Markdown that arrives in pieces, and marks the new text until the user accepts or rejects it. Do not build this from `insertMarkdown` or `replaceSelectedText`: each call would be its own undo step.

```kotlin
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@OptIn(ExperimentalRichTextApi::class)
class AiEditing(
    private val state: RichTextState,
    private val scope: CoroutineScope, // On the main thread, such as viewModelScope.
    private val askModel: (prompt: String) -> Flow<String>,
) {
    private var job: Job? = null

    var hasFailed by mutableStateOf(false)
        private set

    fun improveSelection() {
        if (state.selection.collapsed) return
        val text = state.toMarkdown(state.selection)
        hasFailed = false
        job = scope.launch {
            try {
                state.suggestMarkdown(askModel("Improve this text. Answer with Markdown only.\n\n$text"))
            } catch (e: Throwable) {
                ensureActive() // Stopped is not a failure.
                hasFailed = true
            }
        }
    }

    // What has arrived stays, and the user still accepts or rejects it.
    fun stop() {
        job?.cancel()
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun SuggestionButtons(state: RichTextState, onStop: () -> Unit) {
    val edit = state.suggestedEdit ?: return
    // The editor keeps the focus, so the user can go on typing.
    val noFocus = Modifier.focusProperties { canFocus = false }
    Row {
        if (edit.isStreaming) {
            TextButton(onClick = onStop, modifier = noFocus) { Text("Stop") }
        } else {
            TextButton(onClick = edit::reject, modifier = noFocus) { Text("Reject") }
            Button(onClick = edit::accept, modifier = noFocus) { Text("Accept") }
        }
    }
}
```

- `suggestMarkdown(markdown: String)` is for a text that is already complete. `textRange` is the second parameter: a collapsed range only adds the text.
- Set `state.config.preserveSelectionOnFocusLoss = true` when a button outside of the editor works on the selection.
- Call it on the main thread. From a background thread the app can crash while the text is drawn.
- Accepting is one undo step. Rejecting or undoing brings back the original content and selection. With `historyLimit = 0` only `reject()` does.
- The user cannot type while `isStreaming` is true. Disable toolbar buttons then too, because a change by the app keeps what has arrived and stops the rest. Typing afterwards accepts the text.
- There is one suggestion at a time. A second one accepts the first.
- Exports have the new text before it is accepted. Skip automatic saving while `state.suggestedEdit != null`. Accepting does not change `annotatedString`, so observe both, or the accepted text is never saved: `snapshotFlow { state.annotatedString to (state.suggestedEdit != null) }`, and skip while the second value is true.
- An answer can contain links and images that a text by somebody else led the model to add. Leave `RichTextFeature.Image` out of `config.features` when images are not needed, and check addresses where the document is shown.
- The mark is `state.config.suggestedEditStyle`, a `SpanStyle`. It is not in the document.
