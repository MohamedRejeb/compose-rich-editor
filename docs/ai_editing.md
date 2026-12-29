# AI editing

An AI model can write a part of the text again, right in the editor: "improve this paragraph", "make it shorter", "continue writing". The new text appears while it is written, with a mark behind it, and stays a suggestion until the user accepts or rejects it.

!!! note
    This is new in 1.5 and marked `@ExperimentalRichTextApi`.

The [AI chat sample](https://github.com/MohamedRejeb/compose-rich-editor/tree/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common/aichat) uses it to edit an answer, with a stand-in for the model.

## Suggest a text

`suggestMarkdown` replaces a range, by default the selection, with Markdown. Give it a `Flow<String>` when the text arrives in pieces, or a `String` when you have all of it. `suggestedEdit` is not null until the user has decided:

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun AiEditor(askModel: (prompt: String) -> Flow<String>) {
    // The button works on the selection, so keep it when the editor loses the focus.
    val state = rememberRichTextState { config.preserveSelectionOnFocusLoss = true }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var hasFailed by remember { mutableStateOf(false) }

    fun improve() {
        val text = state.toMarkdown(state.selection)
        hasFailed = false
        job = scope.launch {
            try {
                state.suggestMarkdown(askModel("Improve this text. Answer with Markdown only.\n\n$text"))
            } catch (e: Throwable) { // Not only Exception: on web, a failed request can be an Error.
                // Stopped, which is not a failure. A timeout in the flow is one.
                ensureActive()
                hasFailed = true
            }
        }
    }

    // The editor keeps the focus, so the user can go on typing.
    val noFocus = Modifier.focusProperties { canFocus = false }

    Column {
        RichTextEditor(state = state)
        if (hasFailed) Text("The connection was lost.")

        val edit = state.suggestedEdit
        when {
            edit == null -> Button(onClick = ::improve, enabled = !state.selection.collapsed, modifier = noFocus) { Text("Improve") }
            edit.isStreaming -> TextButton(onClick = { job?.cancel() }, modifier = noFocus) { Text("Stop") }
            else -> Row {
                TextButton(onClick = edit::reject, modifier = noFocus) { Text("Reject") }
                Button(onClick = edit::accept, modifier = noFocus) { Text("Accept") }
            }
        }
    }
}
```

With a collapsed range the text is only added, for example to continue writing at the caret: `state.suggestMarkdown(answer, textRange = TextRange(position))`.

Call `suggestMarkdown`, `accept` and `reject` on the main thread. `rememberCoroutineScope` and `viewModelScope` do that already. The flow itself can do its work on another thread with `flowOn`.

## What the user can do

| When | What happens |
|---|---|
| The text is arriving | The user can scroll, select and copy, but not type. An undo rejects the edit. |
| Accept | The new text stays. The whole edit is one undo step, however many pieces it came in. |
| Reject, or undo | The original text, its formatting and the selection are back. No undo step is left. With `historyLimit = 0` there is no undo, so show a button for `reject`. |
| The user types before deciding | The new text is accepted first, as an undo step of its own. |
| Another text is suggested | The one before is accepted first. There is one suggestion at a time. |

Turn off your toolbar buttons while `suggestedEdit?.isStreaming` is true. A change that your app makes at that moment keeps what has arrived and stops the rest.

## Stop and errors

- **Stop** by cancelling the job. What has arrived stays and waits for the user.
- **Errors** of the flow are thrown by `suggestMarkdown`. What has arrived stays then too. When nothing had arrived, the original text is untouched and `suggestedEdit` is null.
- **Accept and reject** also work while the text is arriving. They stop the flow, and `suggestMarkdown` returns as usual.

## Lists, code and tables

The new text takes the place of the old one:

- In a **list item**, one line of plain text stays an item with the same marker and level.
- In a **heading**, a line of plain text stays a heading of that level. A paragraph keeps its alignment.
- In a **code block**, the answer is code and is not read as Markdown. A model often wraps code in a fence with a sentence around it: only the code in the fence is used. When the range is a whole block, an answer with a fence takes its place as Markdown, with the language of the fence and the text around it.
- In a **table cell**, the answer is put on one line, and a `|` in it is escaped.

Tables and formulas show their source in the editor, see [Tables](tables.md) and [Formulas](formulas.md).

## Links and images

An answer is text from outside of your app, and a text that somebody else wrote can lead the model to add links or images. The editor shows only a placeholder for an image and opens no links, so the user can miss an address when accepting. Leave `RichTextFeature.Image` out of `config.features` when you don't need images, and see [Before you ship](ai_chat.md#before-you-ship) for how to check addresses where the document is shown.

## Save and export

The new text is a part of the document as soon as it is shown, so `toMarkdown()`, `toHtml()` and `toRichTextDocument()` have it before the user has accepted it. If your app saves by itself, wait until `suggestedEdit` is null. Observe it too, because accepting does not change `annotatedString`:

```kotlin
snapshotFlow { state.annotatedString to (state.suggestedEdit != null) }
    .collectLatest { (_, isWaiting) ->
        if (isWaiting) return@collectLatest
        delay(500)
        save(state.toHtml())
    }
```

`RichTextState.Saver`, which `rememberRichTextState` uses, saves the original.

To compare the two versions, for example in a preview of your own, `suggestedEdit` has `originalDocument` and `markdown`.

## The mark

The mark is a light green background. Change it with a `SpanStyle`:

```kotlin
state.config.suggestedEditStyle = SpanStyle(background = MaterialTheme.colorScheme.tertiaryContainer)
```

It is only drawn. It is not in the document or in any export.

## Reference

| API | Description |
|---|---|
| `RichTextState.suggestMarkdown(markdown: Flow<String>, textRange)` | Replaces the range with a text that arrives in pieces. Returns when the flow has ended. |
| `RichTextState.suggestMarkdown(markdown: String, textRange)` | The same for a whole text. |
| `RichTextState.suggestedEdit` | The edit that waits for the user, or null. |
| `RichTextSuggestedEdit.accept()`, `reject()` | Keeps the new text, or brings back the original. |
| `RichTextSuggestedEdit.isStreaming` | Whether more text is expected. |
| `RichTextSuggestedEdit.textRange` | Where the new text is, in `state.annotatedString`. |
| `RichTextSuggestedEdit.originalDocument`, `markdown` | What it replaces, and the Markdown received so far. |
| `RichTextConfig.suggestedEditStyle` | How the new text is marked. |
