# Versions and upgrading

## Which version has what

| API | Since |
|---|---|
| Mentions, undo history, headings, `ExpandableRichText`, `insertHtml` and `insertMarkdown` | 1.0.0 |
| `richeditor-compose-json`, `RichTextDocument`, `history.group`, `spanStyleRegistry`, `richClipboardEnabled` | 1.1.0 |
| `config.features`, code blocks, `highlights`, `setAnnotatedString`, `rememberRichTextState { }`, automatic links, Markdown shortcuts for headings and inline text, `headingTextStyles`, `listMarkerStyle`, `preserveSelectionOnFocusLoss` | 1.3.0 |
| Task lists: `toggleTaskList()`, `isTaskList`, `toggleTaskListItemChecked()` | 1.4.0 |
| Quotes: `toggleQuote()`, `isQuote`, `config.quoteStyle`. HTML, Markdown and JSON keep them | 1.4.0 |
| Dividers: `insertDivider()`, `config.dividerColor`. HTML and Markdown keep them | 1.4.0 |
| Paragraphs, code blocks, quotes and dividers inside a list item stay in it, in HTML, Markdown and JSON | 1.4.0 |
| Formulas. The editor shows their source. HTML, Markdown and JSON keep them | 1.4.0 |
| Tables. The editor shows their Markdown source. HTML, Markdown and JSON keep them | 1.4.0 |
| `RichTextDocument.fromMarkdown` and `toMarkdown`, and `fromJson` and `toJson` in `richeditor-compose-json` | 1.4.0 |
| `RichTextViewer`, `BasicRichTextViewer`, `RichTextStyle`, `TableCopyButton` | 1.4.0 |
| `RichTextStreamState`, and `RichTextViewer(markdown, isStreaming)` for AI answers | 1.4.0 |

| Compose Rich Editor | Kotlin | Compose Multiplatform |
|---|---|---|
| 1.4.0 | 2.4.20 | 1.12.1 |
| 1.3.0 | 2.4.20 | 1.12.1 |
| 1.2.1 | 2.4.10 | 1.12.0 |
| 1.1.0 | 2.4.10 | 1.11.1 |
| 1.0.0 | 2.4.0 | 1.11.1 |

When the project cannot move to the version that has an API, say so. Do not imitate the API with internal classes.

## From 1.4 to 1.5

1.5 is not released yet. So far:

- `annotatedString` has no ranges without any effect, such as an empty `SpanStyle()` on plain text or on a list marker. Do not count `spanStyles` or read them by index. The range of an image or a custom `RichSpanStyle` stays.
- `RichTextViewer` shows a code block or a formula's source of more than 80 lines as several texts of 40 lines. It looks the same and is copied whole. UI tests look for some of its lines with `substring = true` and scroll their parent.

## From 1.3 to 1.4

No stable API was removed. Check these changes in behavior:

- `RichTextBlockType`, `RichTextSpanMark` and `RichTextFeature` have new entries, for tasks, quotes, dividers, tables and formulas. A `when` over one of them needs an `else`.
- `RichTextBlock.text` is empty for `RichTextBlockType.Table`, `Math` and `Divider`. Read a table or a formula from `block.type`.
- `setJson` and `setRichTextDocument` show a block of a type they do not know as a paragraph with its text. `toJson` and `toRichTextDocument` give the block back until its text or formatting is edited. Unknown marks are still dropped.
- List items with a checkbox load as tasks from HTML and Markdown, and typing `[ ] ` starts one. Remove `RichTextFeature.TaskList` from `config.features` when the app does not want tasks.
- `<blockquote>` in HTML and `>` in Markdown load as a quote and are exported as one. `setMarkdown` reads the empty lines around a quote as syntax, and `toMarkdown` writes an empty paragraph there as `<br>`. Remove `RichTextFeature.Quote` from `config.features` when the app does not want quotes, or while apps on 1.3 read its JSON.
- `<hr>` in HTML and a `---` line in Markdown load as a divider and are exported as one, instead of an empty line. `toText()` has `---` for it. Remove `RichTextFeature.Divider` in the same cases.
- `$x$`, `\(x\)`, `$$` blocks and `math` code blocks in Markdown load as formulas, and the editor shows their source with the dollar signs. 1.3 dropped those of `$x$`. Remove `RichTextFeature.Math` from `config.features` when the app does not want formulas, or while apps on 1.3 read its JSON.
- A second paragraph or a code block inside an `<li>`, or indented below an item in Markdown, stays in the item. `isList` is false in it. JSON with one has version 3, which 1.3 rejects, and no feature turns this off.
- Tables in Markdown and HTML load as tables, and the editor shows their Markdown source. Remove `RichTextFeature.Table` from `config.features` when the app does not want them, or while apps on 1.3 read its JSON.
- A custom span with the kind `"math"` throws when it is registered. Rename it to a kind with a prefix, such as `"app:math"`, also in the stored content.
- `toMarkdown()` escapes text that looks like Markdown, and `setMarkdown` reads escapes and entities. An app that expects the typed Markdown back uses `toText()` with `config.listTypingShortcutsEnabled = false`, because `toText()` writes unordered list items with `•`. Markdown saved by 1.3 with a backslash or an entity in its text can load differently: `C:\_tmp` becomes `C:_tmp`. 1.3 shows the escapes as they are written, so update every reader before writers. Text below a `<br>` line is read as Markdown.
- A single `*` behind a space no longer closes italics when text follows it directly: `*args and *more` stays text. `toMarkdown()` writes nested or adjacent spans with the same style as one, `**abc**`, and code with backticks in it between more of them. Code with bold text in it is code all over, normal weight inside bold is not bold, and bold around a link is outside of its brackets, or inside of them where a letter touches the link: `a[**x**](u)`. An underline does the same.
- `setMarkdown` and the `insertMarkdown` functions read underlined headings (`===` or `---` below the text), links by reference and `<https://...>`, and carry bold, italic and struck text over a line end. JSON keeps the link around an image, a mention or code.
- `setMarkdown` and the `insertMarkdown` functions drop formatting, links and list levels past 100 levels of nesting, and keep the text.
- `setJson` throws `MalformedRichTextJsonException` for JSON nested more than 120 deep, or 100 in an unknown block or mark. Before 1.4 very deep JSON overflows the stack, which `catch (e: Exception)` does not catch.
- Loading drops sizes that cannot be drawn, such as a font size over 1000 sp or a relative line height over 10, and a later export does not have them. Keep the original when such a value matters.
- Roman list numbers over 3999 are written as decimals, as in browsers.
- After a list function, Enter or Backspace changes an item, the items below have the numbers that `toHtml` writes, also in Markdown and JSON. An item loaded with its own number keeps it when the item above is turned off.
- A library compiled against 1.3 that constructs or copies `RichTextBlock` or `RichTextBlockType.ListItem` must be compiled again.
- `toHtml` writes the size of a heading inside a list item as a style and its weight as `<b>`. The level is still not in the HTML, so store JSON when it has to stay a heading.
- A `<mark>` with its own color keeps it, and `toHtml` writes it as `<mark data-color="#rrggbb" style="background-color: #rrggbb">`. In 1.3 it became yellow, so a toolbar that compares the background with exactly `Color.Yellow` does not see such a mark.
- CSS colors such as `rgb(187,247,208)` and `rgb(187 247 208 / 50%)` load as written, not as another, dark color, and `#bbf7d080` keeps its transparency. `hsl()` and other forms that are not read give no color. A `text-shadow` with spaces in its color, as `toHtml` writes it, is read and no longer dropped.
- CSS sizes without a leading zero, such as `font-size: .9em`, load as written. 1.3 dropped the dot and made it `9em`.
- `removeCodeSpan`, `toggleCodeSpan` and `removeRichSpan` also remove inline code from bold or colored parts, and keep the link around it. `clearRichSpans` removes both.
- `insertHtml` and `insertMarkdown` add one undo step per call. Show a streamed answer with `RichTextViewer(markdown, isStreaming)`, or create the state that displays it with `historyLimit = 0`.
- `suggestions` of `TriggerSuggestions` can run several times per query. Start the loading outside it, and remove a `key(results)` around the call.
- `onDone` in `KeyboardActions` runs in a single line editor that sets no `imeAction`, and the keyboard then no longer hides by itself.
- `getBoundingBoxes` leaves out the indent of a list item or quote in left to right paragraphs, except in the one box around several whole paragraphs (`flattenForFullParagraphs`). Remove code in a custom span that corrects for the indent.
- Text typed with a style switched off, inside a part of a link that has the style, stays in the link. `clearRichSpans()` on only that text takes it out of the link, and `removeLink()` removes the whole link. To type outside the link, also call `clearRichSpans()` before typing.
- The block of `rememberRichTextState { }` also runs when the state is restored, before the saved content is loaded, so its settings, triggers and custom span styles are kept. Move anything out of it that must run only once.
- The filled Material 3 `RichTextEditor` shows code block backgrounds, the boxes around inline code and what a custom span style draws, which its container covered in 1.3. A transparent `containerColor` set to see them is no longer needed. In a decorated editor, `drawCustomStyle` starts at the text and its `size` is the text area with the `contentPadding`. Remove corrections for a leading icon or the padding of an own `decorationBox`.
- On web, copying, cutting and pasting with the keyboard keep the formatting. In 1.3 an editor that can be edited gave plain text. Set the experimental `config.richClipboardEnabled = false` when the app wants plain text.
- On web, the caret stays in its place when code changes the text around it. In 1.3 it could jump to the end, so a workaround for that can go.
- `RichText` no longer opens `javascript:`, `vbscript:` and `data:` links or passes them to the `UriHandler`. Give links that the app handles itself a scheme of its own.

Details: `https://raw.githubusercontent.com/MohamedRejeb/compose-rich-editor/v1.4.0/docs/upgrading_1_4.md`

## From 1.2 to 1.3

No stable API was removed. Check these changes in behavior:

- Typed and pasted URLs become links. `config.autoLinkEnabled = false` restores the old behavior.
- Fenced code and `<pre>` load as code blocks. Leave `RichTextFeature.CodeBlock` out of `config.features` to load them as paragraphs.
- JSON that contains a code block cannot be read by a version before 1.3. Update every reader before writers.
- `removeTextRange`, `replaceTextRange` and `addTextAtIndex` treat a mention as one unit.
- A library compiled against 1.2 that constructs or copies `RichTextBlockType.ListItem` must be compiled again.

Details: `https://raw.githubusercontent.com/MohamedRejeb/compose-rich-editor/v1.3.0/docs/upgrading_1_3.md`

## Old names

Tutorials and generated code often use these. They do not compile, or have no effect, in 1.4.0.

| Old | Now |
|---|---|
| `RichTextValue`, `value`, `onValueChange` | `RichTextState`, `state`, observe `annotatedString` |
| `toggleCode()`, `addCode()`, `removeCode()`, `isCode` | `toggleCodeSpan()`, `addCodeSpan()`, `removeCodeSpan()`, `isCodeSpan` |
| `visualTransformation` on the decoration box composables | The overload without it |

`state.setConfig(...)` still works in 1.4.0 but is deprecated, and it clears the undo history. Set the properties on `state.config` instead.
