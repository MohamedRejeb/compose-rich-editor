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
- No call creates a code block in the editor. A loaded block can be edited. A list call, such as `toggleUnorderedList()`, turns the line at the caret into a list item and splits the block.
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

- Images are drawn in `RichText` and, since 1.4.0, in `RichTextViewer`. An editor reserves their space and does not draw them.
- Images come from `<img>` in HTML or `![alt](url)` in Markdown. To add one to existing content, call `state.insertImage(RichSpanStyle.Image(model = url))` (since 1.5.0). Before 1.5, use `insertHtml` with an `<img>` tag.
- To let the user paste, drag or pick images on the keyboard (since 1.5.0, Android only, no effect elsewhere), set `Modifier.imageReceiver { image -> ... }` on the editor. Upload or copy `image.readBytes()` there and return `RichSpanStyle.Image(model = url)`, or null when that fails: exceptions are not caught. Never use the received image's own address as the model, because the permission to read it ends.
- An image wider than the container is scaled down.
- Before 1.4, an HTML round trip loses image sizes on most targets, and `toHtml()` does not write `alt`. The restore of `rememberRichTextState` uses HTML and has the same limits. With those versions, use JSON to keep sizes and descriptions.
