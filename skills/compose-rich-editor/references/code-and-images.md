# Code blocks and images

## Code blocks

A fenced Markdown block or an HTML `<pre>` loads as a code block and is colored by its language. Code blocks are experimental API.

```kotlin
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.CodeBlockCopyButton
import com.mohamedrejeb.richeditor.ui.CodeBlockOverflow
import com.mohamedrejeb.richeditor.ui.material3.RichText

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun AnswerBody(markdown: String) {
    val state = rememberRichTextState()
    val codeBackground = MaterialTheme.colorScheme.surfaceVariant

    LaunchedEffect(state, codeBackground) { state.config.codeBlockBackgroundColor = codeBackground }
    LaunchedEffect(state, markdown) { state.setMarkdown(markdown) }

    RichText(
        state = state,
        // The background is as wide as the composable.
        modifier = Modifier.fillMaxWidth(),
        codeBlockAction = { block -> CodeBlockCopyButton(block.code) },
        codeBlockOverflow = CodeBlockOverflow.Scroll,
    )
}
```

- `codeBlockAction` and `codeBlockOverflow` exist on `RichText` and `BasicRichText` only. Editors always wrap and draw no action.
- Before 1.4, a block with `CodeBlockOverflow.Scroll` draws neither `state.highlights` nor styles set on the code. Do not add links or mentions to the code of such a block: taps do not find them.
- Before 1.5, no call creates a code block in the editor. A loaded block can be edited. A list call, such as `toggleUnorderedList()`, turns the line at the caret into a list item and splits the block.
- Change token colors with `config.codeBlockColors = CodeBlockColors.Default.copy(keyword = SpanStyle(...))`. The parameters are `keyword`, `string`, `number`, `comment`, `annotation` and `other`. The default colors and the translucent default background are readable in light and dark themes.
- For a language without built-in coloring, set `config.codeBlockTokenizer` to one remembered or top-level `CodeTokenizer`.
- Built-in languages: Kotlin, Java, JavaScript, TypeScript, Python, Swift, Go, Rust, C, C++, C#, Dart, Shell, SQL, JSON, YAML.

To show only code, use `BasicCodeText`. It needs no state:

```kotlin
import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.highlight.CodeLanguage
import com.mohamedrejeb.richeditor.ui.BasicCodeText

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun Snippet(code: String, fileName: String) {
    BasicCodeText(code = code, language = CodeLanguage.fromFileName(fileName))
}
```

## Images

Images need an `ImageLoader`. The default one loads nothing, so without this step no image appears. With Coil 3, add `richeditor-compose-coil3` and a Coil network artifact, such as `io.coil-kt.coil3:coil-network-ktor3`, then:

```kotlin
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.coil3.Coil3ImageLoader
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichText

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun Article(html: String) {
    val state = rememberRichTextState()
    LaunchedEffect(html) { state.setHtml(html) }

    RichText(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        imageLoader = Coil3ImageLoader,
    )
}
```

To set it for a whole screen, provide `LocalImageLoader` with `CompositionLocalProvider`.

- Images are drawn in `RichText` and, since 1.4.0, in `RichTextViewer`. An editor reserves their space and does not draw them, except as blocks, see below.
- Images come from `<img>` in HTML or `![alt](url)` in Markdown. To add one to existing content, use `insertHtml` with an `<img>` tag.
- An image wider than the container is scaled down.
- Before 1.4, an HTML round trip loses image sizes on most targets, and `toHtml()` does not write `alt`. The restore of `rememberRichTextState` uses HTML and has the same limits. With those versions, use JSON to keep sizes and descriptions.

## Blocks inside an editor (since 1.5.0)

An editor can show tables, images, formulas and the app's own blocks as composables. A block of the app is a code block with a language that the app names, and its code holds the data. Set `config.embeddedBlocks` before loading the content.

```kotlin
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.EmbeddedBlocks
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun BlockEditor(markdown: String) {
    val state = remember(markdown) {
        RichTextState().apply {
            config.embeddedBlocks = EmbeddedBlocks(tables = true, images = true, codeLanguages = setOf("counter"))
            setMarkdown(markdown)
        }
    }

    RichTextEditor(
        state = state,
        blocks = {
            // ```counter in Markdown. Read the code defensively, it can come from a paste.
            codeBlock("counter") { block, onCodeChange ->
                val count = block.code.toIntOrNull() ?: 0
                Button(onClick = { onCodeChange("${count + 1}") }, enabled = isEditable) { Text("$count") }
            }
        },
    )
}
```

- The entries are `divider`, `image`, `table`, `math`, `codeBlock` and `taskCheckbox`. A kind without an entry has a default look. `DefaultContent()` draws it inside an entry.
- The Material 3 editors open a table dialog on a tap. In the other editors, open `RichTextTableEditorDialog` or an editor of your own from a `table` entry.
- To edit cells in place, put a `BasicRichTextEditor` with a state of its own and `singleParagraph = true` in the cell that is in use, and `BasicRichText` in the others. Pass a new `RichTextTable` to `onTableChange` when the cell differs from the table. Give the toolbar the state of the focused cell. [InPlaceTable.kt](https://github.com/MohamedRejeb/compose-rich-editor/blob/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common/editorblocks/InPlaceTable.kt) in the sample app is a complete one to copy.
- The library draws no formulas or diagrams. Any composable renderer fits into `math { }` and `codeBlock("mermaid") { }`, in an editor and in `RichTextViewer`. The sample app uses `io.github.huarangmeng:latex-renderer` with `latex-fonts-katex`, and `io.github.huarangmeng:diagram-render`. Give the drawing a `contentDescription`.
- A block is one character, `U+FFFC`, in `annotatedString.text`. Saved HTML, Markdown and JSON do not have it.
- Images between words, in the first line of a list item and in headings are still not drawn in an editor.
