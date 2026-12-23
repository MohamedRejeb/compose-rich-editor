# Document model

`RichTextDocument` is an immutable, structural snapshot of the editor content. Two states with the same visible content and styling produce equal documents, no matter how the editor represented them internally. A block of an [unknown type](#limitations) also counts with the content that the editor does not show. This makes it the right value for unit test assertions, persistence, diffing, and change observation, and it is the foundation of the [JSON import/export](json_import_export.md) format.

## Basic usage

```kotlin
val state = rememberRichTextState()

// Read an immutable snapshot of the content.
val document: RichTextDocument = state.toRichTextDocument()

// Snapshot only a range.
val selectionDocument = state.toRichTextDocument(state.selection)

// Replace the editor content from a document.
state.setRichTextDocument(document)

// Optionally pass the selection to apply after the load.
state.setRichTextDocument(document, selection = TextRange(0, 5))
```

`setRichTextDocument` clears undo history, matching `setHtml`. Without an explicit `selection` the caret moves to the end. Sizes that cannot be drawn, such as a font size over 1000 sp, are left out, with the [same limits as HTML](html_import_export.md).

A document can also be read and written without an editor, from [Markdown](markdown_import_export.md#documents) and [JSON](json_import_export.md). These functions are new in 1.4 and marked `@ExperimentalRichTextApi`:

```kotlin
val document = RichTextDocument.fromMarkdown("# Title\n\n- [x] Done")
val markdown = document.toMarkdown()

// With richeditor-compose-json
val stored = document.toJson()
val loaded = RichTextDocument.fromJson(stored)
```

## Structure

A document is a list of blocks. A paragraph is one block, and so is a table, a formula on its own line or a divider:

| `RichTextBlock` field | Type | Meaning |
|---|---|---|
| `text` | `String` | Flattened paragraph text. List prefixes are excluded. Each inline image occupies one U+FFFC placeholder character. |
| `type` | `RichTextBlockType` | What the block is, see [Block types](#block-types) |
| `spans` | `List<RichTextSpanMark>` | Styling marks over inclusive character ranges of `text` |
| `headingLevel` | `Int` | 0 for normal text, 1 to 6 for headings |
| `textAlign` | `TextAlign` | Paragraph alignment, `Unspecified` when not set |
| `textDirection` | `TextDirection` | `Ltr`, `Rtl`, `Content`, or `Unspecified` |
| `lineHeight` | `TextUnit` | Line height, `Unspecified` when not set |
| `textIndent` | `TextIndent?` | First and rest line indent, `null` when not set |
| `isLineBreak` | `Boolean` | True for paragraphs created by a `<br>` |
| `quote` | `RichTextQuote?` | The quote or alert the block sits in, `null` outside of one |
| `listDepth` | `Int` | How many list items the block sits in without being an item itself |

### Block types

| `RichTextBlockType` | Content |
|---|---|
| `Paragraph` | Text, a heading when `headingLevel` is set |
| `ListItem(ordered, indent, startNumber, listStyleType, checked)` | A list item. `checked` is `true` or `false` for a task and `null` for an item without a checkbox |
| `CodeBlock(language, isBlockStart)` | One line of code. Consecutive lines form one block |
| `Divider` | A horizontal line |
| `Table(table)` | A `RichTextTable`: a `header`, `rows` and `columnAlignments`. Each cell has a `text` and `spans` of its own |
| `Math(latex)` | The LaTeX source of a formula on its own line, without delimiters |
| `Unknown(type, rawJson)` | A block type from a later version, see [Limitations](#limitations) |

The text and the marks of a `Divider`, `Table` or `Math` block are empty, because the content is in the type. More types can be added in a minor release, so give a `when` over the type an `else` branch.

The list of blocks is flat. A quote with a list in it, or a list item with a code block in it, is several blocks that say where they belong:

```kotlin
RichTextDocument(
    blocks = listOf(
        // > [!NOTE]
        // > Read this first
        RichTextBlock(
            text = "Read this first",
            quote = RichTextQuote(alert = RichTextAlert.Note),
        ),
        // 1. Install it
        RichTextBlock(
            text = "Install it",
            type = RichTextBlockType.ListItem(ordered = true),
        ),
        // The code block of that item. The next item is number 2.
        RichTextBlock(
            text = "brew install app",
            type = RichTextBlockType.CodeBlock(language = "bash"),
            listDepth = 1,
        ),
    ),
)
```

### Marks

Styling is expressed as marks with inclusive ranges:

| Mark | Payload | Produced by |
|---|---|---|
| `Bold` | none | `FontWeight.Bold` |
| `Italic` | none | `FontStyle.Italic` |
| `Underline` | none | `TextDecoration.Underline` |
| `Strikethrough` | none | `TextDecoration.LineThrough` |
| `CodeSpan` | none | `RichSpanStyle.Code` |
| `Link` | `url` | `RichSpanStyle.Link` |
| `TextColor` | `argb` | `SpanStyle.color` |
| `Highlight` | `argb` | `SpanStyle.background` |
| `FontSize` | `size: TextUnit` | `SpanStyle.fontSize` |
| `FontWeight` | `weight: Int` | Non-bold font weights |
| `LetterSpacing` | `size: TextUnit` | `SpanStyle.letterSpacing` |
| `BaselineShift` | `multiplier: Float` | Subscript and superscript |
| `Shadow` | `argb`, `offsetX`, `offsetY`, `blurRadius` | `SpanStyle.shadow` |
| `Image` | `url`, `width`, `height`, `description` | Inline images |
| `Token` | `trigger`, `id`, `label` | Mentions and triggers |
| `Math` | none, the text is the LaTeX source | A formula inside text |
| `Unknown` | `kind`, `rawJson` | Forward compatibility (see JSON docs) |
| `Custom` | `style: RichSpanStyle` | App-defined rich span styles, carried by instance |

The document is canonical: adjacent runs with equal styling merge into a single mark, marks are deterministically ordered, and heading or list visuals never appear as marks (they are carried by `headingLevel` and the block type).

## Character space

Mark ranges are inclusive character ranges over the owning block's `text`, in the same UTF-16 units as `annotatedString.text`. In a document from `toRichTextDocument()` each block is one paragraph, and `toText()` joins paragraphs with `\n`, so for content without list prefixes the block texts joined with `\n` are exactly `toText()` and a mark's global offset is its block-local offset plus the lengths of the preceding blocks and one separator each. List prefixes ("1. ", "• ") exist only in the rendered text, never in block text or mark ranges.

A [divider](dividers.md) is the exception: its block has an empty `text`, but it is the three characters `---` in the text of the editor. A document with a `Table` or `Math` block is different too: such a block has an empty `text`, and the editor shows the lines of its source. A [formula](formulas.md) in a text has a dollar sign on both sides in the editor, but not in the `text` of its block.

## Custom span styles

An app-defined `RichSpanStyle` (any class implementing the interface that is not one of the built-ins) survives the document as `RichTextSpanMark.Custom`, carrying the exact instance that was applied in the editor. Loading a document applies the carried instances back, so custom payloads (for example an app-domain font identity) round-trip without any registration:

```kotlin
class FontRunStyle(
    val slug: String,
    val fontFamily: FontFamily?, // render resource, excluded from equals
) : RichSpanStyle { /* ... */ }

state.addRichSpan(FontRunStyle("amiri", family), TextRange(0, 5))
val custom = state.toRichTextDocument().blocks.first().spans
    .filterIsInstance<RichTextSpanMark.Custom>()
    .first()
// custom.style is the same FontRunStyle instance
```

The style's own `equals` drives the document semantics: adjacent runs whose styles compare equal coalesce into one `Custom` mark, and applying a same-class style over an overlapping range replaces it in the overlap (last write wins). Keep render resources out of `equals` so differently-resolved instances of the same logical style still merge.

If a custom style resolves an external resource lazily (an async-loaded font, for example), call `state.invalidateStyles()` once the resource is available: style lambdas are only re-evaluated on content changes, and `invalidateStyles` re-runs them without touching the content, the selection, or the undo history.

To persist custom styles through JSON and HTML as well, register a descriptor on `state.spanStyleRegistry`; see [Custom span styles](custom_span_styles.md).

When several rich-span marks cover the same characters on load, one wins per segment in this order: `Image`, `Token`, `CodeSpan`, `Custom`. A `Link` stays around an image, a token or code, and wins over a `Custom`.

## Testing your editor

The document's value equality makes editor logic testable in plain unit tests, without composition:

```kotlin
@Test
fun `toolbar bold button bolds the selection`() {
    val state = RichTextState()
    state.setText("Hello world")
    state.selection = TextRange(0, 5)
    state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))

    assertEquals(
        RichTextDocument(
            blocks = listOf(
                RichTextBlock(
                    text = "Hello world",
                    spans = listOf(RichTextSpanMark.Bold(range = 0..4)),
                ),
            ),
        ),
        state.toRichTextDocument(),
    )
}
```

`toRichTextDocument()` is a plain conversion, like `toHtml()`. To observe content changes, observe `annotatedString` (which updates on every edit) and convert:

```kotlin
LaunchedEffect(state) {
    snapshotFlow { state.annotatedString }
        .map { state.toRichTextDocument() }
        .distinctUntilChanged()
        .collect { document -> viewModel.onContentChanged(document) }
}
```

## Limitations

- `RichTextConfig` (link color, list markers, indent widths, and so on) is presentation, not content, and is not part of the document.
- The config's list marker styles are not captured. A list with a style type of its own is: `listStyleType` holds its CSS `list-style-type` keyword (`lower-alpha`, `square`, ...), or `null` when the list follows the config. Custom style types have no keyword and are not captured either. See [Per-List Style Types](ordered_unordered_lists.md#per-list-style-types).
- Inline images whose `model` is not a `String` cannot be represented and are dropped from the snapshot.
- The editor shows an unknown block as a paragraph with its text, or as an empty line when it has none. `toRichTextDocument()` returns the block as it was loaded, in the quote and list item it is in now. After its text or its formatting changes it is a normal paragraph. Undo brings the block back, and so does changing it back to the same text and formatting. What is typed on the line of a block without text goes into a paragraph below it. Such a block is removed with its line. When it is the only line, `clear()` removes it. HTML, Markdown and the clipboard have only the text.
- `Unknown` marks are not applied to a `RichTextState` when a document is loaded, so loading and re-saving JSON through the editor drops them (see the JSON docs).
- `Custom` marks serialize only when a descriptor is registered on the state's `spanStyleRegistry`, or on the registry passed to `toJson`; without one the JSON and HTML codecs skip them. See [Custom span styles](custom_span_styles.md).
- A range snapshot (`toRichTextDocument(range)`) preserves the visible numbering of ordered list items via `startNumber`; clipboard copies intentionally restart numbering at 1.

## Related

- [Document viewer](viewer.md)
- [RichTextState](rich_text_state.md)
- [JSON import/export](json_import_export.md)
- [HTML import/export](html_import_export.md)
