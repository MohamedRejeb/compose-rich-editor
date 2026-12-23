# Quotes

A quote is a run of paragraphs with a bar at their start, the `<blockquote>` of HTML. It can hold lists, tasks, headings and code blocks, and it can sit inside another quote. An alert, such as a note or a warning, is a quote with a kind. A quote is part of the content: it is saved in HTML, Markdown, the document model and JSON.

!!! note

    Quotes in the editor need version 1.4. The API is marked `@ExperimentalRichTextApi` and may change in a future release.

## Basic Usage

```kotlin
// Put the selected paragraphs in a quote, or take them out of it.
richTextState.toggleQuote()

// The one-way versions.
richTextState.addQuote()
richTextState.removeQuote()

// For a toolbar: every selected paragraph is in a quote.
val isQuote = richTextState.isQuote
```

The functions act on every paragraph that the selection touches, or on the paragraph of the caret. The paragraphs keep their own type, so a list stays a list inside the quote. Paragraphs below a quote join it, also when it is an alert. `removeQuote` takes the paragraphs out of every quote they are in, and the parts of the quote above and below them stay quotes.

An ordered list starts again at 1 at the edges of a quote, as it does in HTML. It goes on around a quote in one of its items.

## Keyboard and Typing

- `Enter` in a quote starts a new paragraph in the same quote.
- `Enter` on an empty line of a quote leaves the quote, also the quotes around it. In a list, the first `Enter` on an empty item leaves the list and the next one leaves the quote.
- `Backspace` at the start of the first paragraph of a quote takes that paragraph out of it and of the quotes around it. In a list, the first `Backspace` lowers the level of the item or leaves the list.
- A code block goes into a quote and out of it as a whole.
- Text pasted into a quote joins it. A quote in the pasted text stays a quote inside it only when it is deeper than the first pasted paragraph.

With `quoteTypingShortcutsEnabled`, typing `> ` at the start of a paragraph puts it in a quote. It is off by default, and one undo brings the typed marker back:

```kotlin
richTextState.config.quoteTypingShortcutsEnabled = true
```

## Appearance

`config.quoteStyle` takes the same `QuoteStyle` as the [document viewer](viewer.md):

```kotlin
richTextState.config.quoteStyle = QuoteStyle(
    barColor = Color.Gray,
    barWidth = 3.dp,
    contentPadding = 12.dp,
    textColor = Color.DarkGray,
)
```

An alert has the color of its kind on its bar, from `QuoteStyle.alerts`. The editor does not show the title of an alert.

## HTML

A quote exports as a `<blockquote>`, and quotes inside quotes nest. An alert exports as the HTML that GitHub renders for one:

```html
<blockquote><p>A quote</p></blockquote>
<div class="markdown-alert markdown-alert-note"><p class="markdown-alert-title">Note</p><p>A note</p></div>
```

Import reads both forms. The title of an alert is not read as content when it is the default title of one of GitHub's kinds, such as `Note`. Another title stays as a paragraph in the alert, and without the feature every title stays as text. Export writes the default title of the kind above it, and none for a kind that GitHub does not have. Spaces in the name of a kind of your own become hyphens. A numbered list goes on after a quote in one of its items. A quote more than 100 deep is written and read at that depth.

## Markdown

`setMarkdown` and `toMarkdown` keep quotes, the lists and code in them, and alerts:

```kotlin
richTextState.setMarkdown("> [!TIP]\n> Save often.\n\nMore text")
richTextState.toMarkdown() // the same
```

The empty lines around a quote are syntax, not paragraphs. An alert of a kind that Markdown does not know is written as a plain quote. After thousands of lines that are close to 100 quotes deep, or more lines that are less deep, the rest is written without quotes, or the marks in front of each line would be a hundred times the text.

## Document Model and JSON

In the [document model](rich_text_document.md) every block of a quote has a `RichTextQuote`. This is also the way to make an alert or a nested quote from code:

```kotlin
val document = RichTextDocument(
    listOf(
        RichTextBlock("Back up your data.", quote = RichTextQuote(alert = RichTextAlert.Warning)),
        RichTextBlock("A reply", quote = RichTextQuote()),
        RichTextBlock("The text it replies to", quote = RichTextQuote(depth = 2)),
    ),
)
richTextState.setRichTextDocument(document)
```

[JSON](json_import_export.md) writes it as the `quote` field of a block. A document with a quote is written with schema version 3, which versions before 1.4 reject.

## Parameter Reference

| API | Kind | Description |
|---|---|---|
| `toggleQuote()` | function | Puts the selected paragraphs in a quote, or takes them out when the first one is in a quote |
| `addQuote()` | function | Puts the selected paragraphs in a quote. A paragraph that is in one already does not change |
| `removeQuote()` | function | Takes the selected paragraphs out of every quote |
| `isQuote` | state | Whether every selected paragraph is in a quote |
| `config.quoteStyle` | setting | The bar, the room around it and the text color |
| `config.quoteTypingShortcutsEnabled` | setting | Whether typing `> ` starts a quote, `false` by default |
| `RichTextFeature.Quote` | feature | Allows quotes in an editor. See [Editor features](features.md) |

## Restricting the Feature

Without `RichTextFeature.Quote`, quoted paragraphs in loaded or pasted content load without the quote, `addQuote` and `toggleQuote` do not make one, and the typed marker stays text.

```kotlin
richTextState.config.features = RichTextFeature.All - RichTextFeature.Quote
```

## Limitations

- There is no function that makes an alert or adds a level to a quote. Load them from HTML or a document.
- When a quote is the first thing in the editor, `Backspace` leaves it only if the keyboard sends a key event at the start of the text. Some on-screen keyboards may not. A toolbar button with `toggleQuote()` always works.
- `toText()` has the text of a quote without a marker, and neither the kind nor the default title of an alert.
- `ExpandableRichText` and `ExpandableBasicRichText` show the text of a quote without its bar and indent.
- The room for the bar is measured like text, so it grows with the font size that the user sets for the device. The bar keeps its width.

## Related

- [Ordered and Unordered Lists](ordered_unordered_lists.md)
- [Editor features](features.md)
- [Document viewer](viewer.md)
- [HTML Import and Export](html_import_export.md)
- [JSON Import and Export](json_import_export.md)
