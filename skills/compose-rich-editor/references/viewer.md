# Show a document with RichTextViewer

Since 1.4.0. Everything on this page is experimental and needs `@OptIn(ExperimentalRichTextApi::class)`.

`RichTextViewer` draws a `RichTextDocument`, each block as its own composable. Use it when the content has tables or formulas, which a `RichTextState` shows as their source. For the content of a `RichTextState`, or for `maxLines`, use `RichText`.

```kotlin
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewer
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewerDefaults

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun Answer(document: RichTextDocument, onCitation: (url: String) -> Unit) {
    val defaults = RichTextViewerDefaults.style()
    SelectionContainer {
        RichTextViewer(
            document = document,
            modifier = Modifier.fillMaxWidth(),
            style = defaults.copy(
                blockSpacing = 16.dp,
                quote = defaults.quote.copy(barColor = MaterialTheme.colorScheme.primary),
            ),
        ) {
            // Replaces the code blocks of one language.
            codeBlock("mermaid") { block -> Text("Diagram of ${block.code.lines().size} lines") }
            // Replaces every other code block, around the library's version.
            codeBlock { block ->
                Column {
                    Text(block.language ?: "code")
                    DefaultContent()
                }
            }
            math { formula -> Text(formula.latex) }
            // Formulas between words, and citations: links with a scheme of your own.
            inlineMath { formula -> Text(formula.latex, style = formula.textStyle) }
            link(matches = { it.url.startsWith("cite:") }) { link ->
                Text("[${link.text}]", Modifier.clickable { onCitation(link.url) })
            }
        }
    }
}
```

- The entries are `heading`, `quote`, `codeBlock`, `table`, `image`, `divider` and `math`. The last entry of a kind counts, except that `codeBlock` with a language goes before `codeBlock` without one. `inlineMath` and `link(matches)` replace parts of a text. Their content has any size, sits in the line, must not contain `BoxWithConstraints` or another `SubcomposeLayout` (it crashes in a table cell, under `IntrinsicSize` and in a row that scrolls sideways), cannot be selected, has no `DefaultContent()` and handles its own taps. Without `matches`, `link` replaces every link, so put that entry before the other `link` entries. Text and list items have no entry. An `image` entry is given `image` and `linkUrl`, and has to open the link itself unless it calls `DefaultContent()`.
- Colors and typography are in `RichTextStyle`. `state.config` has no effect.
- The viewer does not scroll and composes every block. Put it in a scrolling parent or a `LazyColumn` item.
- For Markdown, use `RichTextViewer(markdown = text)`, and for an answer of an AI model see below. For a document of your own, read one with `RichTextDocument.fromMarkdown(answer)`, in a composable as `remember(answer) { RichTextDocument.fromMarkdown(answer) }`, or with `RichTextDocument.fromJson(json)` from `richeditor-compose-json`. Read a long text on a background dispatcher. Do not call `fromMarkdown` for every piece of an answer that is still coming in. Import them from `com.mohamedrejeb.richeditor.document` and `com.mohamedrejeb.richeditor.json`: they are extension functions. Do not go through `setMarkdown` or `setJson` and `toRichTextDocument()`, which parses the text for an editor that is not shown.
- There is no formula renderer in the library. Without a `math` or `inlineMath` entry the LaTeX source is shown.
- `javascript:`, `vbscript:` and `data:` links are shown as text. Check other schemes in a custom `UriHandler` for untrusted content, and in a `link` entry before it opens `link.url`, and use an `ImageLoader` that accepts only your own hosts.
- The length of a document and the number of its images are not limited, and a layout that gets too high crashes. Limit both for untrusted content.
- Mentions are drawn but do not react to taps.

## Answers of an AI model, piece by piece

When the app has the whole text so far as a string, this is all it needs: `RichTextViewer(markdown = message.text, isStreaming = message.isGenerating)`. Set `isStreaming` to false when the answer is done or stopped.

To collect a `Flow`, stop, retry or edit an answer, keep a `RichTextStreamState` in the view model. It needs no composable:

```kotlin
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextStreamState
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@OptIn(ExperimentalRichTextApi::class)
class AnswerModel(private val scope: CoroutineScope, private val ask: (String) -> Flow<String>) {
    val answer = RichTextStreamState()
    private var job: Job? = null

    fun send(prompt: String) {
        val previous = job
        previous?.cancel()
        job = scope.launch {
            previous?.join()
            answer.setMarkdown("")
            answer.appendAll(ask(prompt))
        }
    }

    // Finishes the answer. What was cut off is then read as it is, so a `**` without its end shows as text.
    fun stop() {
        job?.cancel()
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun AnswerView(model: AnswerModel) {
    RichTextViewer(state = model.answer) {
        codeBlock("mermaid") { block ->
            if (block.isComplete) Text("Diagram of ${block.code.lines().size} lines") else DefaultContent()
        }
    }
}
```

- `appendAll` calls `finish()` when the flow ends, fails or is cancelled, and throws the exception of the flow. With `append(chunk)`, call `finish()` yourself.
- `state.markdown` is the text as received. `state.document` opens in an editor with `editorState.setRichTextDocument(document)`.
- Do not repair unfinished Markdown yourself. While `isStreaming` is true, open formatting is closed, and links, images, tables and markers that are cut off are handled.
- A `math` entry only gets whole formulas. A `codeBlock` entry gets code that still grows, with `isComplete = false`. It is true once the answer is finished or stopped, also in the middle of a block, so accept code that is cut off.
- Do not capture a value that changes with every piece in the trailing lambda, or every block is composed again.

### A chat screen

- Keep a question and its own `RichTextStreamState` together in one item of a `LazyColumn`, with a stable `key`. Do not share one state between answers.
- Do not scroll to the end with every piece, which moves the text while the user reads. Scroll once, when the question is sent, so that it is at the top, and give the last item `heightIn(min = <height of the list>)` so that it can get there. The answer grows below it. Before the scroll, wait until `listState.layoutInfo.totalItemsCount` has the new item, or `animateScrollToItem` can return without scrolling.
- Read `state.markdown` in a composable only through `remember(state) { derivedStateOf { state.markdown.isEmpty() } }` or in a callback. A direct read composes again for every piece.
- For a copy button, use `state.markdown`. Formulas and links with an entry of their own cannot be selected.
- To save a finished answer, store `state.markdown`. Show a stored one with `RichTextViewer(markdown = text)`, or a very long one with a `RichTextStreamState` kept outside the list and filled with `setMarkdown`.
- For citations, let the model write `[1](cite:some-id)` and look the id up in the sources your app sent. Do not open an address that the model wrote without a check.
- Write the question in a `RichTextEditor` and send `editorState.toMarkdown()`, which escapes typed characters such as `*`. For plain text use a `TextField`.

A complete screen with stop, retry, errors, citations, formulas and diagrams is in the [AI chat sample](https://github.com/MohamedRejeb/compose-rich-editor/tree/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common/aichat).
