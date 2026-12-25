# Build an AI chat

This guide builds a chat with an AI model: the answer appears while it is written, with tables, code and formulas, and the user can stop it or ask again. It uses [`RichTextViewer`](viewer.md) and `RichTextStreamState`.

!!! note
    Both are new in 1.4 and marked `@ExperimentalRichTextApi`.

The [AI chat sample](https://github.com/MohamedRejeb/compose-rich-editor/tree/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common/aichat) is the finished screen, with a stand-in for the model. It runs on every platform.

## 1. Get the answer as a flow

The library only needs the Markdown of the answer in pieces, as a `Flow<String>`. Where it comes from is up to your app. Pieces of any size work, also ones that cut a word or a link in two:

```kotlin
fun interface ChatModel {
    fun stream(prompt: String): Flow<String>
}
```

Call your own server here, and let it call the model. A key inside an app can be read by anyone who has the app.

## 2. Keep the conversation in a view model

Each question gets a `RichTextStreamState` for its answer. `appendAll` collects the flow and finishes the answer when the flow ends, fails or is cancelled:

```kotlin
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextStreamState
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

fun interface ChatModel {
    fun stream(prompt: String): Flow<String>
}

@OptIn(ExperimentalRichTextApi::class)
@Stable
class ChatTurn(val id: Int, val prompt: String) {
    val answer = RichTextStreamState()

    var isAnswering by mutableStateOf(false)
        internal set

    var hasFailed by mutableStateOf(false)
        internal set
}

@OptIn(ExperimentalRichTextApi::class)
class ChatViewModel(private val model: ChatModel) : ViewModel() {
    private val _turns = mutableStateListOf<ChatTurn>()
    val turns: List<ChatTurn> get() = _turns

    private var job: Job? = null

    fun send(prompt: String) {
        val turn = ChatTurn(id = turns.size, prompt = prompt)
        _turns += turn
        answer(turn)
    }

    // Asks the last question again.
    fun retry() {
        turns.lastOrNull()?.let(::answer)
    }

    // Ends the answer. What arrived so far stays.
    fun stop() {
        job?.cancel()
    }

    private fun answer(turn: ChatTurn) {
        val previous = job
        previous?.cancel()
        job = viewModelScope.launch {
            // Its last piece is still being read. Wait, or it could end up in this answer.
            previous?.join()
            turn.hasFailed = false
            turn.isAnswering = true
            try {
                turn.answer.setMarkdown("")
                turn.answer.appendAll(model.stream(turn.prompt))
            } catch (e: Throwable) { // Not only Exception: on web, a failed request can be an Error.
                // Stopped or asked again, which is not a failure. A timeout in the flow is one.
                ensureActive()
                turn.hasFailed = true
            } finally {
                turn.isAnswering = false
            }
        }
    }
}
```

- **Stop** cancels the job. The text that arrived stays, and is then read as it is, so a `**` without its end shows as text.
- **Errors** of the flow are thrown by `appendAll`, after it finished the answer. Call `ensureActive()` first in the `catch`, or stopping looks like an error.
- **Retry** empties the answer with `setMarkdown("")` and collects a new flow.

## 3. Show the conversation

A question and its answer are one item of the list:

```kotlin
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewer
import kotlinx.coroutines.flow.first

@Composable
fun Conversation(viewModel: ChatViewModel, modifier: Modifier = Modifier) {
    val turns = viewModel.turns
    val listState = rememberLazyListState()
    // Saved, so that the list stays where the user left it when the screen comes back.
    var scrolledTurns by rememberSaveable { mutableIntStateOf(0) }

    // A new question goes to the top, and its answer grows below it.
    LaunchedEffect(turns.size) {
        if (scrolledTurns == turns.size) return@LaunchedEffect
        scrolledTurns = turns.size
        if (turns.isEmpty()) return@LaunchedEffect
        // The list may not have measured the new item yet, and then there is nothing to scroll to.
        snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it == turns.size }
        listState.animateScrollToItem(turns.lastIndex)
    }

    BoxWithConstraints(modifier) {
        val viewportHeight = maxHeight
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(turns, key = { _, turn -> turn.id }) { index, turn ->
                val isLast = index == turns.lastIndex
                Turn(
                    turn = turn,
                    onRetry = if (isLast) viewModel::retry else null,
                    // Room below a short answer, so that its question can reach the top.
                    modifier = Modifier.fillMaxWidth().heightIn(min = if (isLast) viewportHeight else 0.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun Turn(turn: ChatTurn, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(turn.prompt)
        SelectionContainer {
            RichTextViewer(state = turn.answer)
        }

        val isWaiting by remember(turn) {
            derivedStateOf { turn.isAnswering && turn.answer.markdown.isEmpty() }
        }
        when {
            isWaiting -> Text("Thinking")
            !turn.isAnswering && onRetry != null -> {
                if (turn.hasFailed) Text("The connection was lost.")
                TextButton(onClick = onRetry) { Text("Retry") }
            }
        }
    }
}
```

Two things keep it calm and fast:

- **Scroll once for each question, not for each piece.** Following the end of the answer moves the text while somebody reads it. Here the question goes to the top and the answer fills the space below. If the list has a `contentPadding`, take its top and bottom off `viewportHeight`.
- **Do not read `answer.markdown` directly in a composable.** It changes with every piece, and everything that reads it composes again. `derivedStateOf` only passes on the moment when the first piece arrives. For the same reason, keep values that change with every piece out of the trailing lambda of `RichTextViewer`.

If your app already keeps the whole answer as a string that grows, you need no stream state: use `RichTextViewer(markdown = text, isStreaming = isGenerating)`.

## 4. Write the question

A `TextField` is enough for plain text. With a `RichTextEditor`, the user can also format the question, and `toMarkdown()` gives the model that formatting:

```kotlin
val prompt = rememberRichTextState()
val canSend by remember(prompt) { derivedStateOf { prompt.annotatedString.text.isNotBlank() } }

RichTextEditor(state = prompt)
if (viewModel.turns.lastOrNull()?.isAnswering == true) {
    Button(onClick = viewModel::stop) { Text("Stop") }
} else {
    Button(
        enabled = canSend,
        onClick = {
            viewModel.send(prompt.toMarkdown())
            prompt.clear()
        },
    ) {
        Text("Send")
    }
}
```

Show such a question with `RichTextViewer(markdown = turn.prompt)`. `toMarkdown()` [escapes](markdown_import_export.md#escapes-and-entities) characters that the user typed as text, such as `*`, so a `Text` would show backslashes.

Set `prompt.config.inlineTypingShortcutsEnabled = true` (experimental, needs `@OptIn(ExperimentalRichTextApi::class)`) to format `**bold**` while it is typed. See [Editor features](features.md).

## 5. Citations, formulas and diagrams

`RichTextViewer` draws everything it knows by itself. Its trailing lambda replaces the parts that belong to your app:

```kotlin
RichTextViewer(state = turn.answer) {
    link(matches = { it.url.startsWith("cite:") }) { link ->
        val source = sources[link.url.removePrefix("cite:")]
        CitationChip(number = link.text, onClick = { if (source != null) openSource(source) })
    }
    inlineMath { formula -> Latex(formula.latex, fontSize = formula.textStyle.fontSize) }
    math { formula -> Latex(formula.latex) }
    codeBlock("mermaid") { block ->
        if (block.isComplete) Diagram(block.code) else DefaultContent()
    }
}
```

`CitationChip`, `Latex` and `Diagram` are your own composables or come from another library.

- **Citations.** Tell the model to write a source as `[1](cite:some-id)`, with the ids of the sources that you gave it. The app looks the id up, so a citation only opens a source that you gave it. The model can still write ordinary links, see [Before you ship](#before-you-ship).
- **Formulas.** `\(...\)`, `\[...\]`, `$...$` and `$$...$$` are read as formulas, see [Formulas](formulas.md). Without an entry their source is shown.
- **Diagrams.** `isComplete` is false while the block is still being written. It is also true when the user stopped the answer in the middle of the block, so the diagram has to accept code that is cut off.

More about these entries is in [Replacing a block](viewer.md#replacing-a-block) and [Replacing formulas and links in text](viewer.md#replacing-formulas-and-links-in-text).

## 6. Copy, save and edit an answer

`answer.markdown` is the text exactly as it was received.

- **Copy.** Offer a button that copies `answer.markdown`. A selection has no formulas or links that your own entries draw.
- **Save.** Store `answer.markdown` when `appendAll` or `finish` has returned, and show it later with `RichTextViewer(markdown = savedText)`. The viewer reads the text during composition, again each time the item scrolls back into view. For very long answers, keep a `RichTextStreamState` for each one in the view model and fill it with `setMarkdown`, which reads in the background.
- **Edit.** `editorState.setRichTextDocument(answer.document)` opens the answer in an editor. There the model can also write a part of it again, and the user accepts or rejects that, see [AI editing](ai_editing.md) (new in 1.5).

## Before you ship

An answer is text from outside of your app, and it can repeat what a web page or a document told the model.

- **Links** open with `LocalUriHandler`. `javascript:`, `vbscript:` and `data:` links are shown as text, but every other scheme opens. Provide a `UriHandler` that only opens `https:`, and that checks the host or shows the address first, because a model can be led to write a link to any site.
- **Images** are not loaded until you provide an [image loader](images.md). An image address can carry data from the chat to somebody else's server without a tap, so load images only from hosts that you know.
- **Length** is not limited. Limit the answer on your server, because a layout that gets too high makes Compose throw.
