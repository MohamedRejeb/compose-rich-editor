# Tables

The editor shows a table as its Markdown source in the font of [code](code_blocks.md), and you edit it like any other text. It is part of the content and is saved in HTML, Markdown, the document model and JSON.

!!! note

    Tables in the editor need version 1.4. To show them with cells and lines, use the [document viewer](viewer.md), or since version 1.5 turn on [blocks in the editor](editor_blocks.md). This page describes the source.

## Basic Usage

```kotlin
richTextState.setMarkdown(
    """
    | Plan | Price |
    | --- | ---: |
    | Pro | **20** a month |
    """.trimIndent()
)
```

The editor shows these three lines. The first row is the header, and the line of dashes below it holds the alignment of the columns: `:---`, `:---:` or `---:`.

## Editing

- The text between two bars is a cell, and it is read as Markdown: `**20**` is bold. Write `\|` for a bar in a cell, and `<br>` for a line break.
- `Enter` adds a line, and each line with a bar is a row. A row can have fewer cells than the others. The missing ones are empty.
- A table that was not edited is saved exactly as it was loaded. In an edited one, a cell keeps what Markdown has no form for, such as a color, as long as its own text stays the same. The editor finds the loaded row of a cell by comparing the lines. When rows or columns were added, removed or changed, it cannot always tell which one it was. The cell then keeps only what its Markdown says, or takes the color of another cell with the same text.
- A table whose line of dashes is deleted is saved as the text of its lines. A line without a bar ends the table, and is saved as it was typed, in a paragraph above or below it. Typing the missing characters again brings the table back.
- Bold, a link or another style cannot be set on the lines of a table with the toolbar, as in a code block. Type its Markdown.
- `rememberRichTextState` saves the content as HTML. When it is restored while a table is edited, the caret can be a few characters off, because the spaces and missing cells of the edited rows are filled in.
- `insertTable(table)` adds a table since version 1.5 and is experimental. Before that, insert it as Markdown or HTML:

```kotlin
richTextState.insertMarkdownAfterSelection("| Plan | Price |\n| --- | --- |\n| Pro | 20 |")
```

A table that a user types in a paragraph is text, and `toMarkdown` escapes it.

In `RichText`, a `codeBlockAction` also gets tables, with the language `markdown` and the lines as the code. A `codeBlockTokenizer` gets the same.

## HTML

`toHtml` writes a table with the `align` attribute, as GitHub does:

```html
<table>
  <thead><tr><th>Plan</th><th align="right">Price</th></tr></thead>
  <tbody><tr><td>Pro</td><td align="right"><b>20</b> a month</td></tr></tbody>
</table>
```

It writes no spaces or lines between the elements. `setHtml` reads a `<table>` like this:

- The first row is the header, also when its cells are `<td>`.
- A cell with `colspan` or `rowspan` is split: its text is in the first cell, and the others are empty. A table with far more of these empty cells than real ones is read as the content in it.
- A cell has only text. Paragraphs become lines, the items of a list become lines with a marker, `[x]` or `[ ]` for a task, and code becomes a code span.
- The styles of the table and of a row are put on the text of the cells. The alignment of a column comes from `align` or `text-align` in its first two rows.
- A `<caption>` becomes a paragraph above the table.
- A table that only places content, as in many emails, is read as the content in it. That is one with another table in it or with the `role` `presentation` or `none`, and one without a `<th>` that has only one cell in each row, or an image, a heading, a list, a quote, a code block or a divider in a cell. Any other table loads as one, so give one that only places text the `role`.

## Markdown

`setMarkdown` reads tables as [GitHub](https://docs.github.com/en/get-started/writing-on-github/working-with-advanced-formatting/organizing-information-with-tables) does, with or without bars at the edges. `toMarkdown` writes a table that was not edited as the lines that the editor shows. An edited one is written again, so its spaces, its bars and the number of cells in a row can differ from what was typed. The empty lines around a table are syntax, not paragraphs. Spaces at the edges of a cell are not kept.

## Restricting the Feature

`config.features` is experimental and needs `@OptIn(ExperimentalRichTextApi::class)`. Without `RichTextFeature.Table`, a table loads as text. `setMarkdown`, `setJson` and `setRichTextDocument` make one paragraph per row, with ` | ` between the cells. `setHtml` reads the content of the cells as if the table was not there.

```kotlin
richTextState.config.features = RichTextFeature.All - RichTextFeature.Table
```

A table that is in the editor already stays one. A cell that is edited is read with the features that are allowed then, so without `RichTextFeature.Bold`, `**20**` is saved without bold.

## Related

- [Blocks in the editor](editor_blocks.md)
- [Document viewer](viewer.md)
- [Markdown Import and Export](markdown_import_export.md)
- [HTML Import and Export](html_import_export.md)
- [Editor features](features.md)
