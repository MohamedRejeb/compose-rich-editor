# Upgrading to 1.3

1.3 moves the editor to the state-based `BasicTextField`, adds code blocks with syntax
highlighting, highlights, and new list and heading options, and fixes a number of editing and
import bugs. No stable public API was removed. This page lists what behaves differently from 1.2.

## Requirements

1.3 is built with Kotlin 2.4.20 and Compose Multiplatform 1.12.1.

## URLs turn into links while typing

A word that starts with `http://`, `https://` or `www.` becomes a link once a space or Enter is
typed after it, and a paste whose whole text is such a URL is inserted as a link. The link is its
own undo step. To keep the 1.2 behaviour:

```kotlin
richTextState.config.autoLinkEnabled = false
```

See [Links](links.md).

## Code blocks

Fenced Markdown code and HTML `<pre>` now load as code blocks and round trip through Markdown,
HTML and JSON. See [Code Blocks](code_blocks.md).

- Code pasted as `<pre>` (for example from an IDE) becomes a plain code block and no longer
  keeps the colours and font size it was copied with.
- A JSON document that holds a code block cannot be read by a version before 1.3.
- An editor that leaves `RichTextFeature.CodeBlock` out of `RichTextConfig.features` loads and
  pastes a code block as plain paragraphs.
- A long code line wraps by default. `codeBlockOverflow = CodeBlockOverflow.Scroll` on a
  read-only `RichText` makes each block scroll sideways instead.

## Lists

- A numbered item created right after a bullet of the same level starts at `1.`. In 1.2 it
  continued the count of the list above the bullet, while the exported HTML started at 1.
- Leaving a list with Enter on an empty item restarts the numbered items below it at `1.`.
- Backspace on the marker of a nested item moves the items nested under it up with it.
- HTML import: a list whose items wrap their content in a paragraph (`<li><p>text</p></li>`)
  stays a list, and a `<br>` inside a numbered item stays in that item.
- Markdown import: an empty list item is kept.

See [Ordered/Unordered lists](ordered_unordered_lists.md).

## Mentions and other atomic spans

A token, or a span with a custom atomic style, is now edited as one unit:

- Backspace or Delete removes the whole token.
- The caret does not rest inside a token, and a selection that cuts through one grows to cover it.
- `removeTextRange`, `replaceTextRange` and `addTextAtIndex` follow the same rule: a range that
  cuts into a token is widened to the whole token, and text aimed inside one is inserted at its
  nearer edge.

See [Mentions & Triggers](mentions_and_triggers.md).

## Document model

`RichTextBlockType.ListItem` (experimental) has a new `listStyleType` property. Source that
builds or copies it keeps compiling. A library compiled against 1.2 that calls its constructor or
`copy` must be compiled again.

## New options in `RichTextConfig`

| Property | Default | What it does |
|---|---|---|
| `autoLinkEnabled` | `true` | Turns a typed or pasted URL into a link |
| `listTypingShortcutsEnabled` | `true` | Keeps or turns off the `- `, `* ` and `1. ` shortcuts without removing lists |
| `headingTypingShortcutsEnabled` | `false` | `# ` to `###### ` at the start of a paragraph sets the heading level |
| `inlineTypingShortcutsEnabled` | `false` | Markdown marks such as `**bold**` format the text between them |
| `listMarkerStyle` | empty | Styles list bullets and numbers on their own |
| `headingTextStyles` | empty | Sets the typography of each heading level |
| `preserveSelectionOnFocusLoss` | `false` | Keeps the selection when the editor loses focus |
| `features` | all | Limits what the editor accepts, loads and pastes |
| `codeBlockBackgroundColor`, `codeBlockShape`, `codeBlockTextStyle`, `codeBlockColors`, `codeBlockTokenizer` | see [Code Blocks](code_blocks.md) | How code blocks are drawn and coloured |
