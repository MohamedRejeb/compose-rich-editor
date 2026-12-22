# Load, save, observe and test content

## Choose a storage format

| Format | Calls | Use it when | What is lost |
|---|---|---|---|
| JSON | `toJson()`, `setJson()` from `richeditor-compose-json` | The editor owns the stored content | Font family. Custom spans without a registered descriptor |
| HTML | `toHtml()`, `setHtml()` | A website, email or server also reads it | Font family. Custom spans without a registered descriptor. Before 1.4 also image sizes and descriptions |
| Markdown | `toMarkdown()`, `setMarkdown()` | The content is Markdown elsewhere | Colors, font sizes, alignment, image sizes, custom spans |
| Plain text | `toText()`, `setText()` | Search, previews | All formatting |

Rules for these formats:

- `toHtml`, `toMarkdown`, `toText` and `toRichTextDocument` take an optional `TextRange`, for example `state.toHtml(state.selection)`.
- In Markdown, `__text__` is bold. Underline is written as `<u>text</u>`.
- Since 1.4.0, `toMarkdown()` escapes text that looks like Markdown: `**a**` typed by the user is exported as `\*\*a\*\*`. To turn a plain text editor's Markdown into formatting, call `setMarkdown(state.toText())`, which replaces the content, and set `config.listTypingShortcutsEnabled = false`, because `toText()` writes list items with `•`. In an editor with formatting, set `config.inlineTypingShortcutsEnabled` (experimental) instead. Before 1.4.0 it is exported as typed, and `setMarkdown` shows escapes such as `\*` as they are written.
- HTML import reads inline `style` attributes. It ignores `<style>` blocks and CSS classes.
- The editor does not support tables, block quotes and task lists. `RichTextDocument` can hold them since 1.4.0, see [upgrading.md](upgrading.md). In HTML and Markdown their text is kept without the structure, and the cells of a table row run together.
- `setJson` throws `MalformedRichTextJsonException` or `UnsupportedRichTextJsonVersionException`. Both are `IllegalArgumentException`. `setHtml` and `setMarkdown` accept most broken markup. Before 1.4, an image with a negative width and height throws `IllegalArgumentException`, and thousands of nested HTML tags overflow the stack. Thousands of nested Markdown quotes overflow it too. For content from other people, limit its length and nesting on your server, and with a version before 1.4 also catch the exception around the call.
- When you stream an answer into a read-only state with `insertMarkdownAfterSelection`, create the state with `historyLimit = 0`. Every insert is an undo step that keeps copies of the document.
- An empty editor does not export an empty HTML string. Use `state.toText().isBlank()` to check for no text.

## Start with content

```kotlin
import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun EditPost(html: String) {
    val state = rememberRichTextState { setHtml(html) }
    RichTextEditor(state = state)
}
```

The block runs once. It does not run again when `html` changes, and it does not run when the state is restored after a configuration change, so the user's edits are kept. For content that arrives later or changes, call the setter in an effect:

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichText

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun PostBody(markdown: String) {
    val state = rememberRichTextState()
    LaunchedEffect(markdown) { state.setMarkdown(markdown) }
    RichText(state = state)
}
```

In a list, give each item its own state and a stable `key`.

## Save while the user types

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

@Composable
fun AutoSave(state: RichTextState, save: suspend (html: String) -> Unit) {
    LaunchedEffect(state) {
        snapshotFlow { state.annotatedString }
            .drop(1) // the content at the start
            .collectLatest {
                delay(500)
                save(state.toHtml())
            }
    }
}
```

- `toHtml()` walks the whole document. Convert after a pause, not on every key press.
- `annotatedString` is the rendered text. A change that does not alter the text or its look, such as `updateLink` with a new URL, does not emit. Save from the action itself in that case.
- This also emits after your own `setHtml`. Do not write the saved value back into the editor on every emission.

## What survives a configuration change

`rememberRichTextState` saves the HTML and the selection. It does not save the undo history, `config`, registered triggers, the `spanStyleRegistry` or `highlights`, and `coalesceWindowMs` goes back to its default. Before 1.4 `historyLimit` does too. Apply those in an effect with the state as its key, so that a restored state gets them again:

```kotlin
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState

@Composable
fun rememberThemedRichTextState(): RichTextState {
    val state = rememberRichTextState()
    val linkColor = MaterialTheme.colorScheme.primary
    LaunchedEffect(state, linkColor) { state.config.linkColor = linkColor }
    return state
}
```

Registering a trigger does not redraw mentions that are already in the content. If a trigger has its own `style`, call `state.invalidateStyles()` (experimental) after `registerTrigger` in the effect. Until then they are drawn in `config.linkColor`.

A custom span style is lost in that restore, because the HTML is read before you can register its descriptor. When the document uses custom spans, keep the `RichTextState` in a `ViewModel`: `RichTextState()` is a public constructor.

## Test without UI

`RichTextState` works in a plain unit test. Compare `toHtml()`, or the document model for a structural check.

```kotlin
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalRichTextApi::class)
class BoldTest {
    @Test
    fun boldsTheSelection() {
        val state = RichTextState().setText("Hello world")
        state.selection = TextRange(0, 5)
        state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))

        val expected = RichTextDocument(
            blocks = listOf(
                RichTextBlock(
                    text = "Hello world",
                    // Mark ranges include their last character.
                    spans = listOf(RichTextSpanMark.Bold(range = 0..4)),
                ),
            ),
        )
        assertEquals(expected, state.toRichTextDocument())
    }
}
```

## Several edits as one undo step

```kotlin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState

@OptIn(ExperimentalRichTextApi::class)
fun colorRanges(state: RichTextState, ranges: List<TextRange>) {
    state.history.group {
        ranges.forEach { state.addSpanStyle(SpanStyle(color = Color.Red), it) }
    }
}
```
