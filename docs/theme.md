# Theme and look

How links, lists, headings, code, quotes and dividers look is not part of the content. There are two ways to set it.

## A style for each composable

Since version 1.5, texts and editors take a `RichTextStyle`, the same type that the [document viewer](viewer.md) takes. It is experimental.

```kotlin
@OptIn(ExperimentalRichTextApi::class)
@Composable
fun Post(state: RichTextState) {
    RichText(state = state, style = RichTextDefaults.style())
}
```

`RichTextDefaults.style()` is in `com.mohamedrejeb.richeditor.ui.material3` and follows the `MaterialTheme`, also when it changes. Change what you need with `copy`:

```kotlin
val defaults = RichTextDefaults.style()
val style = defaults.copy(
    links = TextLinkStyles(SpanStyle(color = Color.Magenta)),
    list = defaults.list.copy(markerStyle = SpanStyle(color = Color.Magenta)),
    inlineCode = defaults.inlineCode.copy(borderColor = Color.Gray),
)
RichTextEditor(state = state, style = style)
```

- The style belongs to the composable. A preview and an editor can show the same state, each in its own style and text size.
- A new style changes nothing in the state: not the content, not the undo history and not what the user is typing.
- With a style, the look in `state.config` has no effect on that composable. Settings of the behavior, such as `autoLinkEnabled`, and the list markers in `unorderedListStyleType` and `orderedListStyleType` still come from `state.config`.
- The style of the text itself is the parameter `textStyle`.

These composables have an overload with `style`:

| Design system | Text | Editor |
|---|---|---|
| Material 3 | `RichText` | `RichTextEditor`, `OutlinedRichTextEditor` |
| Material 2 | `RichText` | `OutlinedRichTextEditor` |
| None | `BasicRichText` | `BasicRichTextEditor` |

Without Material 3, start from `RichTextStyle()`, whose colors work on a light and on a dark background. `ExpandableRichText` has no such overload yet and takes the look in `state.config`.

### Which part works where

| Part of `RichTextStyle` | Text | Editor | Viewer |
|---|---|---|---|
| `headings`, `links`, `inlineCode`, `quote`, `dividerColor` | Yes | Yes | Yes |
| `links` while hovered, focused or pressed | No | No | Yes |
| `quote.alerts` | Color only | Color only | Yes |
| `list.indent`, `list.markerStyle` | Yes | Yes | Yes |
| `list.markerStyleBehavior`, `list.markerAlignment` | Yes | Yes | No |
| `blockSpacing`, `list.itemSpacing` | No | No | Yes |
| `codeBlock.background`, `shape`, `textStyle`, `colors`, `tokenizer` | Yes | Yes | Yes |
| `codeBlock.overflow` | Yes | No, code wraps | Yes |
| `codeBlock.contentPadding`, `codeBlock.showCopyButton` | No | No | Yes |
| `table` | [Embedded blocks](editor_blocks.md) | [Embedded blocks](editor_blocks.md) | Yes |

## Colors in the state

`state.config` has the same settings for everything that shows the state. A theme that changes needs an effect:

```kotlin
val linkColor = MaterialTheme.colorScheme.primary
LaunchedEffect(state, linkColor) {
    state.config.linkColor = linkColor
}
```

[Custom span styles](custom_span_styles.md) and [triggers](mentions_and_triggers.md) get a `RichTextConfig` to read colors from. In a composable with a `style`, it has the colors of that style.
