# Dividers

A divider is a line across the text between two paragraphs, the `<hr>` of HTML. It is part of the content: it is saved in HTML, the document model and JSON.

!!! note

    Dividers in the editor need version 1.4. The API is marked `@ExperimentalRichTextApi` and may change in a future release.

## Basic Usage

```kotlin
// Adds a divider after the selection. The caret goes to the line below it.
richTextState.insertDivider()
```

At the start of a paragraph the divider goes above it. In the middle it splits the paragraph, and the text below stays a list item or a heading. In a quote the divider is part of the quote. One undo takes the divider away again.

`insertDivider` does nothing in a code block and in an editor with `singleParagraph = true`. Such an editor also removes dividers from content that is inserted into it.

## Keyboard and Typing

- `Backspace` on the line below a divider removes the divider, and so does `Delete` at the end of the line above it. `Backspace` right before a divider and `Delete` right behind it do the same. When the line next to it is empty, that line is removed first, except by `Backspace` on that line.
- `Backspace` right behind the divider, on its own line, leaves an empty line in its place.
- A divider is always on a line of its own. Text typed or pasted beside one goes to a new line above or below it. A line that is partly deleted from there keeps its format.
- List, heading, paragraph and text styles do not change a divider. When it is inside the selection, they apply to the text around it.

## Appearance

The line has the color `config.dividerColor`, a translucent grey by default. The [document viewer](viewer.md) has its own setting in `RichTextStyle`.

```kotlin
richTextState.config.dividerColor = Color.LightGray
```

## Text of a Divider

In the text of the editor a divider is the three characters `---`, which are not visible. They count in `selection` and in text offsets, they are what a screen reader reads, and `toText()` and copying as plain text give them. In the [document model](rich_text_document.md) the block of a divider has no text.

## Parameter Reference

| API | Kind | Description |
|---|---|---|
| `insertDivider()` | function | Adds a divider after the selection |
| `config.dividerColor` | setting | The color of the line |
| `RichTextFeature.Divider` | feature | Allows dividers in an editor. See [Editor features](features.md) |

## Restricting the Feature

Without `RichTextFeature.Divider`, dividers are removed from loaded and pasted content, and `insertDivider` does nothing.

```kotlin
richTextState.config.features = RichTextFeature.All - RichTextFeature.Divider
```

## Limitations

- Markdown does not have dividers yet: `---` loads as an empty line. An `<hr>` on a line of its own in it loads as a divider. Export writes every divider as the text `---`, which loads as that text and not as a line.
- Typing `---` does not make a divider.
- `ExpandableBasicRichText` shows a divider as a gap, because it puts the text in one paragraph.
- A divider inside a list item moves out of the list.

## Related

- [Quotes](quotes.md)
- [Document viewer](viewer.md)
- [HTML Import and Export](html_import_export.md)
- [JSON Import and Export](json_import_export.md)
