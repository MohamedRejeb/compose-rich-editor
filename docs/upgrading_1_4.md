# Upgrading to 1.4

This page lists what behaves differently from 1.3.

## Document model

`RichTextDocument` can hold quotes, alerts, tasks, tables, formulas, dividers and blocks inside a
list item. See [Document model](rich_text_document.md#block-types). The document API is
experimental, and these changes can need a change in your code:

- `RichTextBlockType`, `RichTextSpanMark` and `RichTextFeature` have new entries, so a `when` over
  one of them needs an `else` branch.
- `RichTextBlock` and `RichTextBlockType.ListItem` have new properties at the end, all with a
  default. A library that was compiled against 1.3 and uses them has to be compiled again.

```kotlin
// 1.3
when (block.type) {
    is RichTextBlockType.Paragraph -> paragraph(block)
    is RichTextBlockType.ListItem -> item(block)
    is RichTextBlockType.CodeBlock -> code(block)
}

// 1.4
when (val type = block.type) {
    is RichTextBlockType.ListItem -> item(block)
    is RichTextBlockType.CodeBlock -> code(block)
    is RichTextBlockType.Table -> table(type.table) // block.text is empty
    is RichTextBlockType.Math -> formula(type.latex) // block.text is empty
    is RichTextBlockType.Divider -> divider()
    else -> paragraph(block)
}
```

## JSON

`CURRENT_JSON_SCHEMA_VERSION` is 3. A document that uses the new content is written as version 3,
which a version before 1.4 rejects with `UnsupportedRichTextJsonVersionException`. Every other
document is written as before.

The editor has no form for the new content yet. `setJson` and `setRichTextDocument` load it as plain
text, and saving the editor writes that text, so `toJson` does not write version 3 yet. See [Limitations](rich_text_document.md#limitations).

The span kind `"math"` now belongs to the library. Registering a custom span style with that kind
throws an `IllegalArgumentException`. Use a kind with a namespace, such as `"app:math"`. A custom
`"math"` mark in stored JSON or HTML no longer reaches your style: the editor drops it on load and
keeps its text. Rename it before you load the content: `"k":"math"` marks that have `attrs` in JSON,
and `data-richeditor-kind="math"` in HTML.

## Sizes that cannot be drawn

A negative line height or a huge font size in a document could crash the app, while loading or later in
layout. `setHtml`, `setMarkdown`, `setJson`, `setRichTextDocument` and the functions that insert HTML or
Markdown now ignore such a value:

| Value | Ignored |
| --- | --- |
| Font size | below 0, or over 1000 sp, also when nested relative sizes multiply to it |
| Line height | below 0, over 10 when relative (`em`, or without a unit), or over 1000 sp |
| Letter spacing, text indent, shadow | over 1000 sp |
| Baseline shift | over 10 times the font size |

An ignored value is gone from the next `toHtml` or `toJson`, also when 1.3 could draw it, such as
`line-height:16` where `16px` was meant. `rememberRichTextState` saves the content as HTML, so a size over a
limit that your app sets itself is gone after a restore. Keep the original document if such a value
matters to you.

A very large image is [drawn smaller](images.md#very-large-images). Its size in the document does not change.
