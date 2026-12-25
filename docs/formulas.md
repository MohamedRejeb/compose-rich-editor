# Formulas

The editor shows a formula as its LaTeX source in the font of [code](code_blocks.md), and you edit it like any other text. It is part of the content and is saved in HTML, Markdown, the document model and JSON.

!!! note

    Formulas in the editor need version 1.4. To show them drawn as formulas, use the [document viewer](viewer.md#replacing-formulas-and-links-in-text) with a formula renderer of your choice, or since version 1.5 a [block in the editor](editor_blocks.md#formulas-and-diagrams).

## Basic Usage

```kotlin
richTextState.setMarkdown(
    """
    The area is ${'$'}\pi r^2${'$'}.

    ${'$'}${'$'}
    E = mc^2
    ${'$'}${'$'}
    """.trimIndent()
)
```

A formula inside a text is shown between dollar signs, `$\pi r^2$`. One on a line of its own is shown with a line of `$$` above and below it, or as a `math` code block when its source has `$$` in it.

## Editing

- The text between the dollar signs is the formula. A formula that loses one of them is saved as the text that is left. Text typed at the end of a formula whose closing dollar sign was deleted goes on with the formula. Typing a deleted dollar sign again in its old place brings the formula back.
- Several lines of `$$` formula work like a [code block](code_blocks.md): `Enter` adds a line, and pasted text becomes plain lines. Text added above or below the formula in the same block is saved as it was typed, in paragraphs around the formula.
- A link on a part of a formula in a text is put on all of it, and `addLink` with the caret in a formula puts the link behind it. `removeLink` removes the link of a formula, and `clearRichSpans` does not. Bold, a color or another style can be on a part. HTML and Markdown have it on the whole formula. A formula on a line of its own has no formatting.
- Inline code or a custom span style on a formula takes its place, so the source is saved as text.
- `insertMathBlock(latex)` adds a formula on a line of its own since version 1.5 and is experimental. Insert one inside text as Markdown or HTML:

```kotlin
richTextState.insertMarkdownAfterSelection("${'$'}x^2${'$'}")
```

In `RichText`, a `codeBlockAction` also gets the formulas on a line of their own, with the language `math` and the formula as the code. A `codeBlockTokenizer` gets the same language and the text as it is shown, with the lines of `$$`.

## HTML

`toHtml` writes the elements that Tiptap uses, with the source as text for other readers:

```html
<p>The area is <span data-type="inline-math" data-latex="\pi r^2">$\pi r^2$</span>.</p>
<div data-type="block-math" data-latex="E = mc^2">$$E = mc^2$$</div>
```

`setHtml` reads an element with a `data-latex` attribute as a formula. It is on a line of its own when `data-type` is `block-math` or the element is a block, such as a `<div>`. The text in the element is ignored. An `<img>` stays an image.

## Markdown

`setMarkdown` reads `$x$`, `\(x\)`, `$$x$$`, `\[x\]` and a code block with the language `math`. Prices such as `$5 and $10` stay text. `toMarkdown` writes a formula in a text as `$x$`, or as `\(x\)` where dollar signs would not be read again, and one on a line of its own with `$$` or as a `math` code block. In a formula in a text, a `<` that could start a tag, the `!` of a `![` and the `]` of a `](` get a space behind them, and a backtick near inline code becomes `\lq`. LaTeX draws the same. The empty lines around a formula on a line of its own are syntax, not paragraphs. A `$$x$$` with text on the same line is a formula in that text and is written as `$x$`.

A `$x$` that a user types is text, and is written as `\$x$`. Two `$$` around a text are written as they are typed, so they are a formula when the Markdown is loaded again.

## Restricting the Feature

`config.features` is experimental and needs `@OptIn(ExperimentalRichTextApi::class)`. Without `RichTextFeature.Math`, `setHtml`, `setJson` and `setRichTextDocument` load the source of a formula as plain text. `setMarkdown` drops the dollar signs of `$x$` and keeps a `$$` formula as it is written.

```kotlin
richTextState.config.features = RichTextFeature.All - RichTextFeature.Math
```

## Related

- [Document viewer](viewer.md)
- [Markdown Import and Export](markdown_import_export.md)
- [HTML Import and Export](html_import_export.md)
- [Editor features](features.md)
