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

## Markdown

`setMarkdown` and the `insertMarkdown` functions read at most 100 levels of nested quotes, list items, formatting and
tags, as HTML import does. Deeper text, images and code are kept, without the formatting, links and list levels past the limit.
Content that nests thousands of levels crashed before.

Formatting with an `<img>`, `<hr>`, `<wbr>` or `<input>` in it now ends at its closing marker. In
`<u>a <img src="b.png"> c</u> d`, `d` was underlined too. `<br/>` in a line now breaks it, like `<br>`.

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
