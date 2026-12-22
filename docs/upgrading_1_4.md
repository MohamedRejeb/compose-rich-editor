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

Markdown import reads backslash escapes and entities, and export writes them. See
[Escapes and entities](markdown_import_export.md#escapes-and-entities).

- `toMarkdown()` returns plain text as text, also when a user typed it or `setText` set it: `**a**` is exported as `\*\*a\*\*`. If your app relied on getting
  the typed Markdown back, use `toText()`, and turn off `config.listTypingShortcutsEnabled`: with it, a typed `- ` starts a list,
  which `toText()` writes with `•`.
- Markdown that 1.3 saved can load differently. 1.3 did not escape, so a saved `C:\_tmp` is now read as `C:_tmp`, and
  `&amp;` as `&`. Convert such content once, for example by loading it with 1.3 and storing it as JSON.
- 1.3 shows the escapes that 1.4 writes as they are, so update every app that reads the content first.
- Text below a `<br>` line is read as Markdown. 1.3 read it as HTML and showed its Markdown as text. With HTML
  such as a link, `<code>` or a `style` in it, it is still read as HTML.
- Spaces at the start of a paragraph are not exported where import would read them as code, and spaces, `<`, `>`,
  `` ` ``, `$` and unpaired parentheses in an address are written as entities.

```kotlin
// The user typed **a** in an editor without formatting
state.toMarkdown() // 1.3: **a**   1.4: \*\*a\*\*
state.toText()     // **a**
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

## Undo

`insertHtml`, `insertMarkdown` and their `AfterSelection` forms are one undo step per call. In 1.3
they recorded nothing, and the next undo also discarded what they inserted. An app that inserts a
streamed answer chunk by chunk now fills the undo stack. Create a state that only displays content
with `historyLimit = 0`. A state restored by `rememberRichTextState` keeps its `historyLimit`.
See [Limits](rich_text_state.md#limits).

## Editor

- `onDone` in `KeyboardActions` runs in a single line editor that sets no `imeAction`, as it did in
  1.2. Like every such callback it replaces the default, so the keyboard no longer hides by itself.
- `TriggerSuggestions` shows results that load after the query opened. `suggestions` can run several
  times for one query, so start the loading outside it. A `key(results) { ... }` around the call is
  no longer needed.
- A trigger no longer opens inside a code block.
- When `config.codeBlockTokenizer` throws an exception, it is printed and the library colours the
  block. In 1.3 the exception reached the caller and left the state half updated.
- Editors on one state use the text layout of the focused one. See
  [One state in several places](rich_text_state.md#one-state-in-several-places).
