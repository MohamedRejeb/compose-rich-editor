# Versions and upgrading

## Which version has what

| API | Since |
|---|---|
| Mentions, undo history, headings, `ExpandableRichText`, `insertHtml` and `insertMarkdown` | 1.0.0 |
| `richeditor-compose-json`, `RichTextDocument`, `history.group`, `spanStyleRegistry`, `richClipboardEnabled` | 1.1.0 |
| `config.features`, code blocks, `highlights`, `setAnnotatedString`, `rememberRichTextState { }`, automatic links, Markdown shortcuts for headings and inline text, `headingTextStyles`, `listMarkerStyle`, `preserveSelectionOnFocusLoss` | 1.3.0 |

| Compose Rich Editor | Kotlin | Compose Multiplatform |
|---|---|---|
| 1.3.0 | 2.4.20 | 1.12.1 |
| 1.2.1 | 2.4.10 | 1.12.0 |
| 1.1.0 | 2.4.10 | 1.11.1 |
| 1.0.0 | 2.4.0 | 1.11.1 |

When the project cannot move to the version that has an API, say so. Do not imitate the API with internal classes.

## From 1.2 to 1.3

No stable API was removed. Check these changes in behavior:

- Typed and pasted URLs become links. `config.autoLinkEnabled = false` restores the old behavior.
- Fenced code and `<pre>` load as code blocks. Leave `RichTextFeature.CodeBlock` out of `config.features` to load them as paragraphs.
- JSON that contains a code block cannot be read by a version before 1.3. Update every reader before writers.
- `removeTextRange`, `replaceTextRange` and `addTextAtIndex` treat a mention as one unit.
- A library compiled against 1.2 that constructs or copies `RichTextBlockType.ListItem` must be compiled again.

Details: `https://raw.githubusercontent.com/MohamedRejeb/compose-rich-editor/v1.3.0/docs/upgrading_1_3.md`

## Old names

Tutorials and generated code often use these. They do not compile, or have no effect, in 1.3.0.

| Old | Now |
|---|---|
| `RichTextValue`, `value`, `onValueChange` | `RichTextState`, `state`, observe `annotatedString` |
| `toggleCode()`, `addCode()`, `removeCode()`, `isCode` | `toggleCodeSpan()`, `addCodeSpan()`, `removeCodeSpan()`, `isCodeSpan` |
| `visualTransformation` on the decoration box composables | The overload without it |

`state.setConfig(...)` still works in 1.3.0 but is deprecated, and it clears the undo history. Set the properties on `state.config` instead.
