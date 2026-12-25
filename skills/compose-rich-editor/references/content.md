# Load, save, observe and test content

## Choose a storage format

| Format | Calls | Use it when | What is lost |
|---|---|---|---|
| JSON | `toJson()`, `setJson()` from `richeditor-compose-json` | The editor owns the stored content | Font family. Custom spans without a registered descriptor |
| HTML | `toHtml()`, `setHtml()` | A website, email or server also reads it | Font family. Custom spans without a registered descriptor. The level of a heading inside a list item. Before 1.4 also image sizes and descriptions |
| Markdown | `toMarkdown()`, `setMarkdown()` | The content is Markdown elsewhere | Colors, font sizes, alignment, image sizes, custom spans |
| Plain text | `toText()`, `setText()` | Search, previews | All formatting |

Rules for these formats:

- `toHtml`, `toMarkdown`, `toText` and `toRichTextDocument` take an optional `TextRange`, for example `state.toHtml(state.selection)`.
- In Markdown, `__text__` is bold. Underline is written as `<u>text</u>`.
- Since 1.4.0, `toMarkdown()` escapes text that looks like Markdown: `**a**` typed by the user is exported as `\*\*a\*\*`. To turn a plain text editor's Markdown into formatting, call `setMarkdown(state.toText())`, which replaces the content, and set `config.listTypingShortcutsEnabled = false`, because `toText()` writes unordered list items with `•`. In an editor with formatting, set `config.inlineTypingShortcutsEnabled` (experimental) instead. Before 1.4.0 it is exported as typed, and `setMarkdown` shows escapes such as `\*` as they are written.
- HTML import reads inline `style` attributes. It ignores `<style>` blocks and CSS classes.
- The editor supports task lists since 1.4.0, in HTML and Markdown too. It supports quotes and dividers since 1.4.0, in HTML and Markdown too. A divider is the text `---` in `annotatedString.text` and `toText()`. It supports formulas since 1.4.0: `$x$` and `$$` blocks in Markdown and `data-latex` in HTML are shown as their LaTeX source, with the dollar signs in `annotatedString.text` and `toText()`. Insert one with `insertMarkdownAfterSelection`. It supports tables since 1.4.0: a Markdown or HTML table is shown as its Markdown source, with the bars in `annotatedString.text` and `toText()`, and every export writes a table. Edit its text, or insert one with `insertMarkdownAfterSelection`. To show a table with cells and lines, use `RichTextViewer`, see [viewer.md](viewer.md). Before 1.4.0 only the text of a table was kept.
- To read or write a `RichTextDocument` without an editor, since 1.4.0: `RichTextDocument.fromMarkdown(markdown)` and `document.toMarkdown()`, or `RichTextDocument.fromJson(json)` and `document.toJson()` from `richeditor-compose-json`. They keep tables, quotes, alerts, tasks, formulas and dividers. All four are experimental extension functions. Pass `state.spanStyleRegistry` to the JSON ones when the content has custom spans.
- `setJson` and `fromJson` throw `MalformedRichTextJsonException` or `UnsupportedRichTextJsonVersionException`. Both are `IllegalArgumentException`. `setHtml` and `setMarkdown` can throw too, see [Content from other people](#content-from-other-people).
- To show the answer of an AI model while it comes in, use `RichTextViewer(markdown = text, isStreaming = true)` since 1.4.0, see [viewer.md](viewer.md). Before 1.4.0, or when you stream into a read-only state with `insertMarkdownAfterSelection`, create the state with `historyLimit = 0`. Since 1.4.0 every insert is an undo step that keeps copies of the document.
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

The block does not run again when `html` changes. Since 1.4.0 it runs on the new state when the state is restored after a configuration change, and the saved content then replaces its content, so the user's edits and the settings made in the block are both kept. Only set up the state in it. In 1.3 it does not run on a restore, and its settings are lost. For content that arrives later or changes, call the setter in an effect:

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

## Content from other people

`setHtml` and `setMarkdown` accept most broken markup, but not all of it. Before 1.4, a negative line height, a negative image size or a broken character reference throws, with different exception types, and a huge font size, line height, `baseline-shift` or image size loads and then crashes in layout, where the app cannot catch it. Since 1.4 such a value is ignored, and a huge image is drawn smaller. The height of the whole text has no limit in any version: thousands of letters at a large font size still crash in layout. So limit the formats and the length, and before 1.4 also catch around the load:

```kotlin
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState

private const val MaxLength = 100_000

/** Returns false when the content could not be loaded. Do not save the state over the original then. */
@OptIn(ExperimentalRichTextApi::class)
fun RichTextState.loadUntrustedHtml(html: String): Boolean {
    config.features = RichTextFeature.All -
        setOf(
            RichTextFeature.Image,
            RichTextFeature.FontSize,
            RichTextFeature.BaselineShift,
            RichTextFeature.ParagraphStyle,
        )
    return try {
        require(html.length <= MaxLength)
        setHtml(html)
        true
    } catch (_: Exception) {
        setText("This content cannot be shown.")
        false
    }
}
```

- Before 1.4, leaving a feature out does not replace the catch. The value is parsed first, and that is where it throws.
- Before 1.4, this does not stop everything. An ordered list with Roman numbers and a very large `start` or `value` gets a marker of millions of characters, which freezes the app or uses up its memory. Leaving out `OrderedList` does not help. Remove those two attributes on your server. Markdown has the same problem: a nested list uses Roman numbers by default, so `- 999999999. x` gets a marker of a million characters. Limit list numbers to a few digits there.
- When a load throws, the state keeps its old content.
- Before 1.4, thousands of nested HTML tags, or of nested quotes, lists or formatting in Markdown, overflow the stack, and that is not an `Exception`. With those versions, limit nesting on your server.
- A formatted paste is parsed in the same way, and there the app cannot catch. In an editor that must not crash on it, set `state.config.richClipboardEnabled = false` (experimental), which makes copy and paste plain text.
- Links and exported HTML need a check as well, see [SKILL.md](../SKILL.md).

## Insert into existing content

`state.insertHtml(html, position)` inserts at an offset, and `state.insertHtmlAfterSelection(html)` at the caret. `insertMarkdown` and `insertMarkdownAfterSelection` do the same for Markdown.

The first and last block of the snippet merge into the paragraph around the caret. A leading heading then turns into large bold text (since 1.4.0 it stays a heading when the caret is in an empty paragraph), and the text after the caret joins the last list item. To keep the blocks whole, put an empty paragraph on each side:

```kotlin
import com.mohamedrejeb.richeditor.model.RichTextState

fun insertAgenda(state: RichTextState) {
    state.insertHtmlAfterSelection("<p></p><h2>Agenda</h2><ul><li>First topic</li></ul><p></p>")
}
```

Next to an empty line this leaves an extra empty paragraph.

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
- This also emits after your own `setHtml`, and when a color in `config` changes, such as on a theme switch. Compare the HTML with the last saved value before you save, and do not write the saved value back into the editor on every emission.
- When the composable leaves the screen or `state` changes, the pending save is canceled and the last edits are lost. Save once more in the `onDispose` of a `DisposableEffect(state)`, in a scope that outlives the screen.

## What survives a configuration change

`rememberRichTextState` saves the HTML, the selection and, since 1.4.0, the blocks of an unknown type. It does not save the undo history, `config`, registered triggers, the `spanStyleRegistry` or `highlights`. Since 1.4.0, set those in the block of `rememberRichTextState { }`, which runs again before the saved content is loaded. Without the block, `coalesceWindowMs` goes back to its default, and before 1.4 `historyLimit` does too. In 1.3, and for a value that changes, such as a theme color, use an effect with the state as a key:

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

Registering a trigger does not redraw mentions that are already in the content. If a trigger has its own `style`, call `state.invalidateStyles()` (experimental) after `registerTrigger` when you register it in an effect. Until then they are drawn in `config.linkColor`.

A custom span style survives the restore since 1.4.0 when the block registers its descriptor. In 1.3 it is lost, because the HTML is read before you can register it: keep the `RichTextState` in a `ViewModel` there, `RichTextState()` is a public constructor.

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
