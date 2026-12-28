# Upgrading to 1.4

1.4 adds [`RichTextViewer`](viewer.md), a viewer that shows a document block by block and Markdown from an AI model
while it is written. The editor now keeps tasks, quotes, dividers, tables and formulas, and a new Markdown reader and
writer fixes many texts that did not load back. No stable public API was removed. This page lists what behaves
differently from 1.3.

## Requirements

1.4 is built with Kotlin 2.4.20 and Compose Multiplatform 1.12.1, as 1.3 is.

## Before you update

- **Apps that share stored JSON.** Content with tasks, quotes, dividers, tables, formulas or blocks inside list items is
  written as [JSON version 3](#json), which 1.3 rejects. Update every app that reads it first.
- **Apps that share Markdown.** `toMarkdown()` now [escapes text that looks like Markdown](#markdown), and 1.3 shows
  those escapes as they are.
- **Editors that should stay simple.** Tasks, quotes, dividers, tables and formulas are on by default. Remove what you
  do not want from [`config.features`](features.md).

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

`RichTextDocument.fromMarkdown` and `toMarkdown` read and write a document as Markdown, and `fromJson` and `toJson` of
`richeditor-compose-json` as JSON. They work without an editor and keep tables, quotes, tasks, formulas and dividers. Markdown has no form
for colors, sizes and alignment.

## Markdown

Markdown import reads backslash escapes and entities, and export writes them. See
[Escapes and entities](markdown_import_export.md#escapes-and-entities).

- `toMarkdown()` returns plain text as text, also when a user typed it or `setText` set it: `**a**` is exported as `\*\*a\*\*`. If your app relied on getting
  the typed Markdown back, use `toText()`, and turn off `config.listTypingShortcutsEnabled`: with it, a typed `- ` starts a list,
  whose items `toText()` writes with `•`.
- Markdown that 1.3 saved can load differently. 1.3 did not escape, so a saved `C:\_tmp` is now read as `C:_tmp`, and
  `&amp;` as `&`, in text and in the addresses of links and images. Convert such content once, for example by loading it with 1.3 and storing it as JSON.
- At the end of bold, italic or struck text, `*` and `~` are written as entities, such as `**5&#42;**`.
- A web address in plain text that needs an escape is written as `https\://x.y/a\*b\*`. It loads as text and not as a link.
  Addresses that need no escape are written as before, and a link is still written as `[label](address)`.
- 1.3 shows the escapes that 1.4 writes as they are, so update every app that reads the content first.
- Text below a `<br>` line is read as Markdown. 1.3 read it as HTML and showed its Markdown as text. With HTML
  such as a link, `<code>` or a `style` in it, it is still read as HTML.
- The address in `[a](<b c>)` is read as `b c`, without its angle brackets. The label in `[https://a.b](https://c.d)` is no longer a
  second link inside the link, and `_` in `a _b` is no longer shown as `*`.
- Spaces at the start of a paragraph are not exported where import would read them as code, and spaces, `<`, `>`,
  `` ` ``, `$` and parentheses other than a single pair in an address are written as entities.

```kotlin
// The user typed **a** in an editor without formatting
state.toMarkdown() // 1.3: **a**   1.4: \*\*a\*\*
state.toText()     // **a**
```

`setMarkdown` and the `insertMarkdown` functions read at most 100 levels of nested quotes, list items, formatting and
tags, as HTML import does. Deeper text, images and code are kept, without the formatting, links and list levels past the limit.
Content that nests thousands of levels crashed before.

A single `*` behind a space no longer closes italics when text follows it directly: `*args and *more` and `*italic *text` stay text. Spaces next to
`*` and `~` in code, link addresses and plain text such as `cp ~/a ~/b` stay where they are, where 1.3 moved them.

Export writes some formatting in another way:

- The markers of a style are written once when a span and a span inside it both have it, or two spans in a row: `**abc**`, where 1.3
  wrote `**a**b**c**`.
- Text of normal weight inside a bold span is not bold, and upright text inside italics is not italic: `**a**b**c**`, where 1.3
  wrote `**abc**`.
- Code with bold text in it is code all over, `` `a`**`b`** ``, where 1.3 wrote `` `a`**b** ``.
- Styles over the same text are written in one order, `**[x](u)**`, also when the bold was inside the link. Where a letter touches the
  link or the underline, they are inside of it: `a[**x**](u)` and `a<u>**x**</u>b`.
- Two links in a row with the same address are one.
- Bold and italic text in front of text that is only italic now loads back.
- A line end in the description of an image or the label of a mention is written as a space.
- A `*`, `_`, `~` or `!` next to text in another color or size is only escaped where it has to be.
- A `[` or `]` without its other half in formatted text is escaped: `**a \[b**`.
- Code with backticks in it is written between more of them, and import reads such code without its outer backticks.
- Below a `<br>` line, a `<` that could start a tag is written as `&lt;`. When a tag other than `<u>` and `<br>` is in code or a label, an empty line
  goes below the `<br>` instead, or other apps would read it as HTML. Import adds no paragraph for that line,
  except in rare cases with an empty heading below it.
- The language of a code block is written only up to a line end or a backtick in it.

In return, a few texts do not load back that did in 1.3: with punctuation at the edge of a style that touches a letter or another
style, see [Notes](markdown_import_export.md#notes). More texts load back now than before.

Formatting with a comment or an element without a closing tag in it, such as `<img>` or `<hr>`, now ends at its closing marker. In
`<u>a <img src="b.png"> c</u> d`, `d` was underlined too. `<br/>` in a line now breaks it, like `<br>`.

Export writes the spaces at the edges of underlined text inside `<u>`, where 1.3 moved them out, and import keeps every
space just inside `<u>` and `</u>`, where 1.3 read one. At the start and end of a paragraph import still drops them. Bold, italic and struck text still move them out, because Markdown reads no marker next to a space.

Import reads more of what Markdown can hold:

- An underlined heading, a text with a line of `===` or `---` below it, is a heading.
- Links and images by reference, such as `[text][1]` and `![text][1]` with `[1]: https://example.com` on a line of its own, are read. The line with the
  address is no longer shown. When no link uses it, it stays as text in the editor, and `RichTextDocument.fromMarkdown` leaves it out.
- `<https://example.com>` and `<me@example.com>` are links. 1.3 dropped the address and showed `<>`.
- Bold, italic and struck text, links, and tags such as `<u>` go on over a line end. 1.3 formatted only the first of the lines.
- A backtick without a second one stays in the text.
- A list item that starts with another list, a quote or code is kept as an empty item. An item with only `<br>` is one empty item.
- A list item that starts with `[x]` or `[ ]` and no space behind it, such as `- [x](https://example.com)`, is an item. 1.3 read it as a
  paragraph that starts with `-`.
- A table is a table. Without tables in the features, its rows have ` | ` between their cells.
- Text between two `<br>` lines, and in front of a `<br>` in an HTML block such as `<p>a<br>b</p>`, is kept. 1.3 dropped it.
- Lines of only spaces, at the start of a text or next to empty lines, count as one empty line.
- An empty list item or heading next to empty paragraphs loads as it was saved. `toMarkdown` no longer adds a `<br>` for an
  empty heading, and writes a line of only spaces below an empty paragraph as `<br>`.
- `toMarkdown` writes a carriage return alone in code as a line end, which it is in Markdown.
- HTML on lines of its own, such as `<p>a</p>`, no longer adds an empty paragraph above it, and a tag alone, such as `<b>` or `</div>`,
  adds none. `<p></p>` and `<br/>` still do.
- A custom span in Markdown is not on code, images and mentions inside it.
- The later lines of a quote in a list item no longer start with a `>`.
- Addresses by reference are repeated up to 100,000 characters in all, or the length of the text when that is more. Links past that stay text.

Export indents a code block above a nested list item like that item, so that the item stays in the list. In 1.3 it came back
as text. Items below a number of three or more digits are indented by its width, for the same reason.

## JSON

`CURRENT_JSON_SCHEMA_VERSION` is 3. A document that uses the new content is written as version 3,
which a version before 1.4 rejects with `UnsupportedRichTextJsonVersionException`. Every other
document is written as before, except for links around an image, a mention or code.

An image, a mention or code inside a link is written with the link next to it, and loads with it. 1.3 lost the link of
such content in JSON. It reads the new JSON, but shows code in a link as only a link.

To show the new content, use [`RichTextViewer`](viewer.md). The editor holds all of it. `setJson` and `setRichTextDocument`
load a block of an unknown type as a paragraph with its text, and `toJson` and `toRichTextDocument` give the block back until
its text or formatting is edited. See [Limitations](rich_text_document.md#limitations).

The span kind `"math"` now belongs to the library. Registering a custom span style with that kind
throws an `IllegalArgumentException`. Use a kind with a namespace, such as `"app:math"`. A custom
`"math"` mark in stored JSON or HTML no longer reaches your style: the editor drops it on load and
keeps its text. Rename it before you load the content: `"k":"math"` marks that have `attrs` in JSON,
and `data-richeditor-kind="math"` in HTML.

`setJson` throws `MalformedRichTextJsonException` for JSON nested more than 120 deep, or with an unknown block or mark
more than 100 deep. Before, such JSON loaded up to about a thousand levels and overflowed the stack past that. See
[JSON](json_import_export.md#stability-guarantees).

## Tasks in the editor

- A list item with a checkbox now loads as a task from HTML and Markdown, and is exported as one. In
  1.3 the checkbox was dropped. See [Task Lists](task_lists.md).
- Typing `[ ] ` or `[x] ` in an empty paragraph or list item starts a task. Turn off
  `config.listTypingShortcutsEnabled` to keep the typed text, together with the other list shortcuts.
- A tap or a click without Shift on the checkbox checks or unchecks the task, unless the editor is read-only or disabled.
- A task is not a bullet item: `isUnorderedList` is false for it, `removeUnorderedList` leaves it, and
  `toggleUnorderedList` turns it into a bullet item. Use `isTaskList`, `removeTaskList` and `toggleTaskList`.
- `toText` has the checkbox where it had a bullet, and behind the number of a numbered item: `☐`, or `☑` for a checked
  item (`☒` on iOS and macOS).
- JSON with a task has version 3, which 1.3 rejects. A user can now make one by typing. When apps on 1.3 read
  the same JSON, remove tasks from the features until all of them are on 1.4.
- An editor without tasks removes them from the features:

```kotlin
state.config.features = RichTextFeature.All - RichTextFeature.TaskList
```

## Quotes in the editor

- A `<blockquote>` in HTML, a `>` quote in Markdown and a quote in JSON or a `RichTextDocument` now load as a quote with
  a bar, and every export except `toText()` writes it. In 1.3 its paragraphs loaded without the quote. See [Quotes](quotes.md).
- An alert in HTML, `<div class="markdown-alert markdown-alert-note">`, or in Markdown, `> [!NOTE]`, loads as an alert. Its title is no longer
  text when it is the default one, such as `Note`. `toHtml` writes the title again, so 1.3 shows it as a paragraph.
  `toMarkdown` writes `[!NOTE]`, and `toText` does not have it any more. 1.3 shows `[!NOTE]` in Markdown as text.
- `toMarkdown` writes an empty line below a quote, or the text there would be a part of it. `setMarkdown` reads the empty lines
  right above and below a quote as syntax, and an empty paragraph there is written as `<br>`. In 1.3 they were empty paragraphs. Without quotes in the features they still are.
- `Enter` on an empty line of a quote leaves it, and `Backspace` at its start takes the first paragraph out.
- An ordered list starts again at the edges of a quote, and goes on around a quote in one of its items. In 1.3 the
  item below such a quote could start at 1 again.
- JSON with a quote has version 3, which 1.3 rejects. Loading HTML with a quote and saving JSON is enough to get one.
  When apps on 1.3 read the same JSON, remove quotes from the features until all of them are on 1.4.
- An editor without quotes removes them from the features:

```kotlin
state.config.features = RichTextFeature.All - RichTextFeature.Quote
```

## Dividers in the editor

- An `<hr>` in HTML, a `---` line in Markdown, and a divider in JSON or a `RichTextDocument` now load as a line and are
  exported as one. In 1.3 an `<hr>` and a `---` line loaded as an empty line. See [Dividers](dividers.md).
- `toMarkdown()` writes a divider as `---`, and as `***` right below a line of text.
- The text of a divider is `---`: `annotatedString.text` and `toText()` have it.
- A word that a keyboard composes right beside a divider, as for Japanese, is on the line of the divider until it is finished. Every export already has it on a
  line of its own.
- JSON with a divider has version 3, which 1.3 rejects. When apps on 1.3 read the same JSON, remove dividers from the
  features until all of them are on 1.4.
- An editor without dividers removes them from the features. Then an `<hr>` or a `---` line is removed, also the empty line that 1.3
  had for it, and numbered lists above and below it become one list. This is also so for an app that already sets its
  own `config.features`:

```kotlin
state.config.features = RichTextFeature.All - RichTextFeature.Divider
```

## Formulas in the editor

- `$x$`, `\(x\)`, `$$` blocks, `\[` blocks and `math` code blocks in Markdown, and formulas in JSON or a `RichTextDocument`, now load as formulas. The editor
  shows their source in the font of code, and every export writes them as formulas. In 1.3 `setMarkdown` dropped the dollar signs of `$x$` and read
  the lines of a `$$` block as text. See [Formulas](formulas.md).
- The text of the editor and `toText()` have the dollar signs: `$x$`, and lines with `$$` around a formula on a line of its own, also when it
  was written on one line.
- Text with one `$` in front of a word and one behind a word, such as `$5 or 7$`, is a formula, and formatting in it becomes its source.
  `$5 and $10` stays text. Write `\$` for a dollar sign that is always text.
- `$$x$$` with text on the same line is a formula in the text, and `toMarkdown` writes it as `$x$`. 1.3 kept both dollar signs.
- `setMarkdown` reads the empty lines around a formula on a line of its own as syntax. In 1.3 they were empty paragraphs.
  `toMarkdown` writes an empty paragraph there as `<br>`.
- Text that a user typed between two `$$` is written without an escape, as in 1.3, so `setMarkdown` now loads it as a formula. A typed `$x$` is
  escaped and stays text.
- A `math` code block in Markdown was a code block in 1.3 and is a formula now, which `toMarkdown` writes with `$$` when it can. In HTML and
  JSON such a code block stays one. A `codeBlockAction` still gets it with the language `math`, and also gets
  the `$$` blocks. A `codeBlockTokenizer` gets the lines with `$$` as well.
- An element with a `data-latex` attribute in HTML loads as a formula, and the text in it is ignored, except on an `<img>`. In 1.3 that text was loaded. Without the
  feature the LaTeX source is loaded as text.
- JSON with a formula has version 3, which 1.3 rejects. When apps on 1.3 read the same JSON, remove formulas from the
  features until all of them are on 1.4. `setMarkdown` then reads them as 1.3 did:

```kotlin
state.config.features = RichTextFeature.All - RichTextFeature.Math
```

## Tables in the editor

- A table in HTML, Markdown, JSON or a `RichTextDocument` now loads as a table. The editor shows its Markdown source in the font of code, and
  every export writes a table. In 1.3 the cells of a row were one paragraph of text in Markdown, and the text of all cells in HTML. See [Tables](tables.md).
- The text of the editor and `toText()` have the Markdown of the table, with its bars and the line of dashes.
- `setMarkdown` reads the empty lines around a table as syntax. In 1.3 they were empty paragraphs. `toMarkdown` writes an empty paragraph
  there as `<br>`.
- A table in HTML that only places content, as in many emails, loads as its content, as in 1.3. See [HTML](tables.md#html) for how it is told apart.
- `RichText` shows the source of a table too. To show cells and lines, use [`RichTextViewer`](viewer.md). To show the text of the rows, remove tables from the features.
- A `codeBlockAction` and a `codeBlockTokenizer` also get tables, with the language `markdown`.
- JSON with a table has version 3, which 1.3 rejects. Loading or pasting HTML with one and saving JSON is enough to get one. When apps on 1.3 read
  the same JSON, remove tables from the features until all of them are on 1.4:

```kotlin
state.config.features = RichTextFeature.All - RichTextFeature.Table
```

## Blocks inside list items

- A second paragraph, a heading below the text of the item, text below an empty `<br>` line, a code block, a quote or a divider inside an `<li>`, indented below an item or behind a `<br>` in it in Markdown, or with a `listDepth` in JSON
  or a `RichTextDocument`, now stays in its item. It is drawn under the text of the item, and the numbers go on below it. In 1.3
  such a block left the list. See [Lists](ordered_unordered_lists.md#more-than-one-block-in-an-item).
- `toHtml` writes these blocks inside the `<li>`, and `toMarkdown` indents them below the item.
- A line right below an item in Markdown stays a paragraph below the list, as in 1.3, when it is not indented as far as the text of
  the item. 1.3 did not indent such a line, but it did write spaces that a paragraph
  started with. So a paragraph right below a list that 1.3 saved with at least as many spaces in front as the marker takes, two
  after `- ` and two or three after `1. `, now loads into the item, also with an empty
  line in between.
- JSON with a block in an item has version 3, which 1.3 rejects. Loading HTML or Markdown with one and saving JSON is enough to get one. The exports of a range also write a line below a `<br>` of an item as such a block.
  Editing the lines below a `<br>` of an item can also make one, for example with `Enter`, by emptying a line, by pasting several paragraphs, or
  with a new level or kind for the item.
  No feature turns this off, so update every app that reads the JSON first.
- `setOrderedListStyleType` and `setUnorderedListStyleType` also change the items below a `<br>` line or a block in an item, because these are one list.
  In 1.3 they stopped there.
- A line below a `<br>` of a nested item that is turned into a list item gets the level of that item. In 1.3 it went to the first level.
- `RichTextState.copy()` keeps a line below a `<br>` of an item in that item. In 1.3 the line was a paragraph below the list in the copy.
- An `<li>` with only code in it is an empty item with the code below it. 1.3 dropped the item.
- `Enter` in a line below a `<br>` of an item, and a new level or kind for that item, keep the lines below the `<br>` in the item,
  so the numbers go on. In 1.3 those lines left the list and the numbers started again.
- List items in HTML, JSON or a `RichTextDocument` are nested 100 deep at most, as in Markdown.

## Sizes that cannot be drawn

A negative line height or a huge font size in a document could crash the app, while loading or later in
layout. `setHtml`, `setMarkdown`, `setJson`, `setRichTextDocument` and the functions that insert HTML or
Markdown now ignore such a value:

| Value | Ignored |
| --- | --- |
| Font size | below 0, or over 1000 sp, also when nested relative sizes multiply to it |
| Line height | below 0, over 10 when relative (`em`, or without a unit), or over 1000 sp |
| Letter spacing, text indent | over 1000 sp |
| Shadow | offset or blur over 1000 pixels |
| Baseline shift | over 10 times the font size |
| Font weight in a `RichTextDocument` | below 1, or over 1000 |

An ignored value is gone from the next `toHtml` or `toJson`, also when 1.3 could draw it, such as
`line-height:16` where `16px` was meant. `rememberRichTextState` saves the content as HTML, so a size over a
limit that your app sets itself is gone after a restore. Keep the original document if such a value
matters to you.

A very large image is [drawn smaller](images.md#very-large-images). Its size in the document does not change.

`toJson` leaves out a size, or a shadow or baseline shift, with a number that is not finite, such as `Float.NaN`, and keeps the
text. In 1.3 it threw a `SerializationException`.

## HTML

- `toHtml` writes the size of a heading inside a list item as an inline style and its weight as `<b>`, so it still
  looks like a heading when the HTML is loaded. In 1.3 it came back as plain text. The level itself is still not in
  the HTML. See [Headings](headings.md#html).
- `toHtml` writes image sizes as whole pixels, leaves out an unknown size, and writes `alt`. `setHtml` also
  reads sizes such as `600.0` and `600px`.
- HTML that ends inside a closing tag, such as `text</b `, loads without the tag and what follows it. In 1.3 it threw an exception.
  A few other broken texts that threw, such as `<script></script></1 x`, load as their source.
- `setHtml` nests inline tags 100 deep. Deeper text and images are kept, deeper formatting is dropped. See
  [Notes](html_import_export.md#notes).
- A `<mark>` with its own color now keeps it, and `toHtml` writes it as
  `<mark data-color="#rrggbb" style="background-color: #rrggbb">`. In 1.3 it became yellow.
- In CSS colors, forms such as `rgb(187,247,208)`, `rgb(187 247 208 / 50%)` and
  `#bbf7d080` are read as written. In 1.3 the first two became another, dark color, and the last one lost its
  transparency. Forms that are not read, such as `hsl()`, give no color.
- A `text-shadow` with spaces in its color, such as `1px 1px 2px rgba(0, 0, 0, 0.5)`, is read. `toHtml` writes it like
  that and 1.3 dropped it, so text now keeps its shadow when saved HTML is loaded. HTML copied from web pages can bring
  shadows too.
- Sizes without a leading zero are read as written, such as `font-size: .9em`. In 1.3 the dot was dropped, which made that
  `9em`. Sizes with an exponent, such as `1.0E-4px`, are read as written too, not as `-4px`.

## Code blocks

- Code is laid out left to right in every app. In a right to left app, the code block action is now in the
  top right corner. A text direction set on a line of a code block no longer changes how it is drawn.
- The rows of a first or last line of a block that wraps are 1.5 times the font size apart, and there is
  less room at that edge of the block. In 1.3 the rows were 1.75 times the font size apart, and 2.1 times in
  a block of one line. A new state has the height of 1.3 for one frame.
- A block with `CodeBlockOverflow.Scroll` draws `highlights` and the styles set on its code.

## Roman list numbers

`OrderedListStyleType.LowerRoman` and `UpperRoman` write a number over 3999 as a decimal, `4000`, as
browsers do. In 1.3 a number got one `M` per thousand, so a list could start with a marker of millions of
characters.

## List numbers after an edit

- When a list function, Enter or Backspace changes an item, the items below are numbered as `toHtml` writes
  them. Before, some kept their old number in the editor, and `toMarkdown` and the JSON wrote it. An item made
  by typing `1. ` or `- ` still leaves the numbers below as they are.
- When a numbered item is turned off or its marker is deleted, an item below that was loaded with its own
  number, such as `5.`, keeps it. Leaving the list with Enter still starts the items below at `1.`.
- `Enter` above a nested list that was loaded with its own start number keeps that number. Before, the nested list started at 1.
- Emptying a `<br>` line of an item does not change the numbers below. Before, they started again at `1.`.
- Deleting a character inside the number of an empty or very short item, such as the dot of `10.`, no longer crashes.
  In a nested item, with or without text, such an edit leaves the caret in the item. Before, it could land in front of
  the marker.

## Undo

`insertHtml`, `insertMarkdown` and their `AfterSelection` forms are one undo step per call. In 1.3
they recorded nothing, and the next undo also discarded what they inserted. An app that inserts a
streamed answer chunk by chunk now fills the undo stack. Create a state that only displays content
with `historyLimit = 0`, or show the answer with [`RichTextViewer`](viewer.md#ai-answers). A state restored by `rememberRichTextState` keeps its `historyLimit`.
See [Limits](rich_text_state.md#limits).

## Editor

- `onDone` in `KeyboardActions` runs in a single line editor that sets no `imeAction`, as it did in
  1.2. Like every such callback it replaces the default, so the keyboard no longer hides by itself.
- `TriggerSuggestions` shows results that load after the query opened. `suggestions` can run several
  times for one query, so start the loading outside it. A `key(results) { ... }` around the call is
  no longer needed.
- A trigger no longer opens inside a code block.
- `addLink` with the caret behind an image or a mention puts the link in the same paragraph, and deleting text next to code in a link keeps the link.
- When `config.codeBlockTokenizer` throws an exception, it is printed and the library colours the
  block. In 1.3 the exception reached the caller and left the state half updated.
- `removeCodeSpan`, `toggleCodeSpan` and `removeRichSpan` also remove inline code or a custom style from a part that is bold,
  colored or has another text style, and they keep the link around it. In 1.3 that part kept the code, and other text lost
  its link with it. A link inside inline code still keeps the code. `clearRichSpans` removes the link too.
- The background of inline code that wraps in a list item or a quote starts at the text and no longer covers the
  indent. The boxes of `getBoundingBoxes` leave the indent out too, except the one box around several whole paragraphs
  (`flattenForFullParagraphs`). Right to left paragraphs are as before. Remove code in a custom span that corrects for the
  indent.
- Editors on one state use the text layout of the focused one. See
  [One state in several places](rich_text_state.md#one-state-in-several-places).
- Text typed with a style switched off, inside a part of a link that has the style, stays in the link. In 1.3 the
  text and the rest of the link after it lost the link. `clearRichSpans()` on only that text takes it out of the
  link, also on a bold part of a link, where 1.3 did nothing. `removeLink()` removes the whole link. To type outside the
  link, also call `clearRichSpans()` before typing.
- The filled Material 3 `RichTextEditor` shows code block backgrounds, the boxes around inline code, and what a custom span style draws in
  `drawCustomStyle`. In 1.3 its container covered them. An own `decorationBox` with a background no longer covers them either. To keep the look of 1.3, make their colors in `config` transparent.
- What the editor draws behind the text follows the text, also beside a leading icon. In 1.3 it was drawn at the `contentPadding`, wherever the
  decoration box put the text. Remove a correction for a leading icon or an own decoration box from `drawCustomStyle`, or the style is
  drawn in the wrong place. Its `size` is the text area with the `contentPadding`, no longer the whole field with its icons and label, and
  its `startPadding` is the distance to the text from the left, also from right to left. In an editor that scrolls, what it draws outside the
  text area is cut off.

```kotlin
// 1.3: moved by hand to the text behind a leading icon
val left = startPadding + leadingIconWidth + box.left

// 1.4
val left = startPadding + box.left
```

- The block of `rememberRichTextState { }` also runs when the state is restored, for example after a rotation. The saved content then takes the
  place of its content. Settings, triggers and custom span styles set in the block are kept, which 1.3 lost. Move out of the block what must
  run only once. Content loaded in the block is parsed again on each restore. See [What `rememberRichTextState` keeps](rich_text_state.md#what-rememberrichtextstate-keeps).

```kotlin
// 1.3: a setting in the block is lost after a rotation, so it needs an effect too
val state = rememberRichTextState { setHtml(html) }
LaunchedEffect(state) { state.config.autoLinkEnabled = false }

// 1.4
val state = rememberRichTextState {
    config.autoLinkEnabled = false
    setHtml(html)
}
```

- A list item whose text runs against the layout direction, such as Arabic in a left to right app, has the same indent as the items around it.
  In 1.3 its marker counted as wide as its text, and the item lost its indent.
- `insertMarkdown` and `insertHtml` in front of an image, and `Enter` behind one, no longer add a second image. Text typed next to
  an image in a link no longer crashes, and goes beside the link at its edges.
- An editor in a parent that asks for its height first, such as a `Row` with `height(IntrinsicSize.Min)`, no longer lays out forever.
- On web, Ctrl or Cmd with C, X and V keep the formatting and the line breaks in an editor that can be edited. In 1.3 they
  copied and pasted plain text there. To keep plain text, set the experimental
  `config.richClipboardEnabled = false`. A paste that would make the text longer than `maxLength` is ignored, also from
  the menu of the browser, and plain text pasted from there over a selection takes its style and is one undo step.
- On web, the caret stays in its place when code changes the text around it. In 1.3 it could jump to the end.
- `RichText` and `BasicRichText` no longer open `javascript:`, `vbscript:` and `data:` links, and no longer pass them to
  the `UriHandler`. In 1.3 a tap handed them to the system. They still look like links and stay in the document. An app that
  handled such links in its own `UriHandler` can give them a scheme of its own, such as `myapp:`.
