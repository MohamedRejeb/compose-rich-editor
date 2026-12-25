# JSON import/export

The `richeditor-compose-json` module serializes editor content to a stable, versioned JSON format built on the [document model](rich_text_document.md). Unlike HTML or Markdown, the JSON format is lossless for everything the editor supports except a font family, canonical (the same content always produces the same string), and safe to store, compare, and migrate.

## Installation

```kotlin
dependencies {
    implementation("com.mohamedrejeb.richeditor:richeditor-compose-json:1.3.0")
}
```

Use the same version as `richeditor-compose`.

## Basic usage

```kotlin
val state = rememberRichTextState()

// Export
val json: String = state.toJson()

// Import
state.setJson(json)
```

A block of a type from a later version is shown as its text, and `toJson` writes it as it was read until it is edited, see [Limitations](rich_text_document.md#limitations).

To keep edited blocks and unknown marks too, read and write a [document](rich_text_document.md) without an editor. These functions are new in 1.4 and marked `@ExperimentalRichTextApi`:

```kotlin
val document = RichTextDocument.fromJson(json)
val json: String = document.toJson()
```

Both take a `spanStyleRegistry` for [custom span styles](custom_span_styles.md). Without one, `fromJson` reads a custom mark as `Unknown`, which `toJson` writes back as it was, and `toJson` leaves out a `Custom` mark.
`fromJson` throws the same exceptions as `setJson`, see [Error handling](#error-handling).

## Format

The envelope is `{"v": 1, "blocks": [...]}` where `v` is the schema version. The newest version this library reads is exposed as `CURRENT_JSON_SCHEMA_VERSION` (3), so stored documents can be checked for compatibility before calling `setJson`. A document is written with the lowest version that can hold it: `3` when it has a quote, a task, a block inside a list item, a table, a formula, a divider or an unknown block, `2` when it has a code block, `1` otherwise. Example:

```json
{
  "v": 1,
  "blocks": [
    {"id": "b0", "type": "heading", "level": 1, "text": "Title", "spans": []},
    {"id": "b1", "type": "list-item", "ordered": true, "indent": 0, "text": "One", "spans": []},
    {
      "id": "b2",
      "type": "paragraph",
      "align": "center",
      "text": "Hello bold link",
      "spans": [
        {"k": "bold", "r": [6, 9]},
        {"k": "link", "r": [11, 14], "url": "https://example.com"}
      ]
    }
  ]
}
```

Block fields:

| Field | When present | Meaning |
|---|---|---|
| `id` | always | `"b" + index`; accepted and ignored on import |
| `type` | always | `paragraph`, `heading`, `list-item`, `code-block`, `divider`, `table` or `math` |
| `level` | headings | Heading level 1 to 6 |
| `ordered`, `indent`, `start` | list items | Ordered flag, 0-based nesting, numbering restart |
| `listStyle` | list items with a style of their own | CSS `list-style-type` keyword of the item's list (`lower-alpha`, `square`, ...) |
| `language`, `blockStart` | code blocks | The language tag, and `blockStart: true` on a block that starts right below another one, which keeps the two apart (see [Code Blocks](code_blocks.md)). `text` holds all lines of the block with `\n` between them. A `code-block` without `blockStart` continues the one right above it: versions before 1.5 wrote one object for each line, which still loads. A library version from before code blocks rejects a document that contains one as malformed |
| `checked` | tasks | `true` or `false`, on a `list-item` |
| `quote` | quoted blocks | `{"depth": 2, "alert": "note", "start": true}`. A depth of 1, a quote that is not an alert and a `start` of `false` are left out, so a plain quote is `{}` |
| `listDepth` | blocks inside a list item | How many list items the block sits in |
| `header`, `rows`, `columnAligns` | tables | The cells of each row as `{"text", "spans"}`, and one alignment or `null` for each column. `columnAligns` is left out when no column has one |
| `latex` | formulas | The LaTeX source |
| `align`, `dir`, `lineHeight`, `textIndent` | when set | Paragraph style |
| `br` | line-break paragraphs | Paragraph created by `<br>` |
| `text`, `spans` | all but `divider`, `table` and `math` | Content and styling marks |

Each mark is `{"k": kind, "r": [first, last], ...}` with an inclusive range. Kinds: `bold`, `italic`, `underline`, `strike`, `code`, `math`, `link` (`url`), `color` and `highlight` (`argb` as 8-char uppercase hex), `font-size` and `letter-spacing` (`value`, `unit`), `font-weight` (`value`), `baseline-shift` (`value`), `shadow` (`argb`, `x`, `y`, `blur`), `image` (`url`, `width`, `height`, `alt`), `token` (`trigger`, `id`, `label`).

## Stability guarantees

- **Versioned**: every document carries `"v"`. Documents from newer schema versions are rejected with `UnsupportedRichTextJsonVersionException` instead of being decoded lossily. Code blocks are version 2, so a reader from 1.1 or 1.2 rejects a document with a code block by its version, and still reads every document without one. Quotes, tasks, tables, formulas, dividers and blocks inside list items are version 3, which needs 1.4. Code in a link keeps its version: a reader before 1.4 shows it as only a link.
- **Canonical**: the same content always encodes to the same string, so JSON strings can be compared for equality in tests and caches.
- **Idempotent round-trip**: `toJson` after `setJson` returns the identical string for any document made of editor-representable content (everything in the tables above except `Unknown` marks, sizes that cannot be drawn, list levels past 100, a `listDepth` that the editor corrects, and a `math` mark that has only spaces, code, an image or a token in it or overlaps another one). A `listDepth` is corrected when fewer items are open above the block, or when another block of the same quote is outside of the item. It is left out for a `br` line right below the text of an item, which the editor keeps as a line of that item.
- **Unknown blocks are kept, unknown marks are not**: a document from a newer or extended producer decodes without failing. From version 3 on, `setJson` followed by `toJson` writes a block of an unknown type as it was read, see the [limitations of the document model](rich_text_document.md#limitations). The editor drops unknown marks and keeps their text. To keep those, store the original JSON.
- **Custom marks serialize through the registry**: a `RichTextSpanMark.Custom` is encoded as `{"k": kind, "r": [...], "attrs": {...}}` when a descriptor registered on the state's `spanStyleRegistry`, or on the registry passed to `toJson`, opts into the JSON format, and skipped otherwise. On decode, unregistered custom kinds degrade to `Unknown`. See [Custom span styles](custom_span_styles.md).
- **Strict validation**: structurally invalid input (non-finite numbers, out-of-range font weights, malformed `argb`, negative indents) fails fast with `MalformedRichTextJsonException` rather than producing a document that cannot be re-encoded. `start` may be negative, matching the HTML `start` attribute. A size that is valid but cannot be drawn, such as a negative line height or a font size over 1000 sp, does not fail: `setJson` leaves it out, as `setHtml` does.
- **Limited nesting**: JSON with objects and arrays more than 120 deep, or an unknown block or mark more than 100 deep, is malformed. A document that `toJson` wrote is less than 10 deep.
- **v2 compatible**: the envelope, block fields, and the core mark kinds (`bold` through `highlight`) match the upcoming richeditor v2 document format, so stored v1 documents remain readable there.

## Error handling

```kotlin
try {
    state.setJson(json)
} catch (e: MalformedRichTextJsonException) {
    // Structurally invalid input
} catch (e: UnsupportedRichTextJsonVersionException) {
    // Written by a newer library version (e.documentVersion)
}
```

Both extend `IllegalArgumentException`.

## Related

- [Document model](rich_text_document.md)
- [HTML import/export](html_import_export.md)
- [Markdown import/export](markdown_import_export.md)
