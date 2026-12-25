# Configuration

`state.config` holds the appearance and behavior of one state. It is not part of the document and is never exported. Set it on every state that shows the content, viewers included, and set it in an effect keyed on the state, as shown in [content.md](content.md).

## Limit what an editor accepts

`features` filters typing shortcuts, formatting calls, loads and pastes. Prefer it over hiding toolbar buttons, because a paste can still bring in formatting.

```kotlin
import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun rememberCommentState(): RichTextState = rememberRichTextState().apply {
    config.features = setOf(
        RichTextFeature.Bold,
        RichTextFeature.Italic,
        RichTextFeature.Link,
        RichTextFeature.UnorderedList,
    )
}
```

- Set `features` before loading. Content that is already in the editor is not filtered again.
- `RichTextFeature.All - RichTextFeature.Image` allows everything but images.
- `emptySet()` makes a plain text editor.
- All features: `Bold`, `Italic`, `Underline`, `Strikethrough`, `TextColor`, `Highlight`, `FontSize`, `FontWeight`, `LetterSpacing`, `BaselineShift`, `Shadow`, `Link`, `CodeSpan`, `Image`, `Token`, `CustomSpanStyle`, `OrderedList`, `UnorderedList`, `Heading`, `CodeBlock`, `ParagraphStyle` (alignment, direction, indent and line height). 1.4 adds `TaskList`, `Quote`, `Divider`, `Table` and `Math`.

## Options

Options marked E are experimental.

| Property on `config` | Default | Effect |
|---|---|---|
| `linkColor`, `linkTextDecoration` | blue, underline | Look of links |
| `codeSpanColor`, `codeSpanBackgroundColor`, `codeSpanStrokeColor`, `codeSpanCornerRadius`, `codeSpanStrokeWidth`, `codeSpanPadding` | | Look of inline code |
| `codeBlockBackgroundColor`, `codeBlockShape`, `codeBlockTextStyle`, `codeBlockColors`, `codeBlockTokenizer` (E) | | Look of code blocks |
| `headingTextStyles` (E) | empty map | `TextStyle` for each `HeadingStyle` |
| `listIndent`, `orderedListIndent`, `unorderedListIndent` | `38` | List indent |
| `orderedListStyleType`, `unorderedListStyleType` | by nesting level | Numbers and bullets of every list |
| `listMarkerStyle` (E) | empty | `SpanStyle` of the markers |
| `exitListOnEmptyItem` | `true` | Enter on an empty item leaves the list |
| `quoteTypingShortcutsEnabled` (E) | `false` | `> ` starts a quote, since 1.4.0 |
| `quoteStyle` (E) | grey bar | The bar and text color of quotes, since 1.4.0 |
| `dividerColor` (E) | translucent grey | The line of a divider, since 1.4.0 |
| `listTypingShortcutsEnabled` | `true` | `- `, `* ` and `1. ` start a list, and since 1.4.0 `[ ] ` and `[x] ` a task |
| `headingTypingShortcutsEnabled` (E) | `false` | `# ` to `###### ` start a heading |
| `inlineTypingShortcutsEnabled` (E) | `false` | `**bold**`, `*italic*`, `` `code` ``, `~~strike~~` format while typing |
| `autoLinkEnabled` (E) | `true` | A typed or pasted URL becomes a link |
| `richClipboardEnabled` (E) | `true` | Copy and paste carry formatting |
| `preserveSelectionOnFocusLoss` (E) | `false` | The selection stays when focus moves |

To give one list its own numbering, call `state.setOrderedListStyleType(OrderedListStyleType.LowerAlpha)` (experimental). Unlike the `config` option it is part of the document. The list types are in `com.mohamedrejeb.richeditor.paragraph.type`.

## A look for each composable, since 1.5.0

`RichText`, `RichTextEditor`, `OutlinedRichTextEditor` and the `Basic` ones have an overload with `style: RichTextStyle` (experimental). It replaces the look in `config` for that composable and needs no effect when the theme changes. `style` is the look of links, lists, headings, code, quotes and dividers, and `textStyle` is the style of the text. Behavior options and list style types stay in `config`.

```kotlin
import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichText
import com.mohamedrejeb.richeditor.ui.material3.RichTextDefaults

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun ThemedPost(state: RichTextState) {
    RichText(state = state, style = RichTextDefaults.style())
}
```

## Search highlights

`state.highlights` draws over the text without changing the document or the undo history.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextHighlight
import com.mohamedrejeb.richeditor.model.RichTextState

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun HighlightMatches(state: RichTextState, query: String) {
    val text = state.annotatedString.text

    LaunchedEffect(state, text, query) {
        state.highlights =
            if (query.isEmpty()) emptyList()
            else Regex.fromLiteral(query).findAll(text).map { match ->
                RichTextHighlight(
                    range = TextRange(match.range.first, match.range.last + 1),
                    style = SpanStyle(background = Color.Yellow),
                )
            }.toList()
    }
}
```

Highlights do not move with edits, so compute them again when the text changes.

## Custom spans

For a style `SpanStyle` cannot express, or one that carries app data, implement `RichSpanStyle` and apply it with `addRichSpan`. To keep it in HTML and JSON, register a descriptor before loading content:

```kotlin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.richSpanStyleDescriptor

@OptIn(ExperimentalRichTextApi::class)
data class CommentSpan(val threadId: String) : RichSpanStyle {
    override fun getSpanStyle(config: RichTextConfig): SpanStyle =
        SpanStyle(background = Color(0x33FFC107))
}

@OptIn(ExperimentalRichTextApi::class)
fun newDocumentState(): RichTextState {
    val state = RichTextState()
    state.spanStyleRegistry.register(
        richSpanStyleDescriptor<CommentSpan>(
            kind = "app:comment",
            encode = { mapOf("thread" to it.threadId) },
            decode = { attributes -> attributes["thread"]?.let(::CommentSpan) },
        ),
    )
    return state
}
```

- Give the style value equality (a `data class` does), because neighboring equal spans are merged.
- Put a prefix in `kind`, such as `app:`. Names without one are reserved for the library.
- Markdown does not carry custom spans.
