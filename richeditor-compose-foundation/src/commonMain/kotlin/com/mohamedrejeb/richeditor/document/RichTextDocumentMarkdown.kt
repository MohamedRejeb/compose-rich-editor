package com.mohamedrejeb.richeditor.document

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentReader
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter

/**
 * Reads [markdown] into a document that keeps its tables, formulas, quotes, alerts, tasks and dividers.
 *
 * Formulas are read from `$x$`, `\(x\)`, `$$` or `\[` on lines of their own, and a `math` code block. Prices such as
 * "$5 and $10" stay text. A single line end stays a line end: the line below it is a block with
 * [RichTextBlock.isLineBreak]. Text the reader does not know stays text, but the address of a
 * link by reference that no link uses is left out, and so is a byte order mark at the start. A custom style in HTML is left out too, and its text stays. An
 * empty [markdown] gives [RichTextDocument.empty].
 *
 * To edit Markdown, load it with [com.mohamedrejeb.richeditor.model.RichTextState.setMarkdown] instead.
 */
@ExperimentalRichTextApi
public fun RichTextDocument.Companion.fromMarkdown(markdown: String): RichTextDocument =
    MarkdownDocumentReader.read(markdown.removePrefix("\uFEFF"))

/**
 * Writes the document as Markdown that [fromMarkdown] reads again. Text that looks like Markdown is escaped.
 *
 * Markdown has no form for colors, sizes, subscript and superscript, letter and line spacing, alignment, text direction,
 * the indent of a paragraph, list styles, the size of an image, and custom, unknown or shadow marks. The text of such
 * content is written without them. An alert that is not one of those in [RichTextAlert.Companion] is written as a quote.
 * In a formula in the text, a `<` that could start an HTML tag gets a space behind it, and so do the `!` of a `![` and the `]` of a `](`. Some formatting that touches other
 * text does not load back, such as bold `a:` right in front of a letter. To store a document, use JSON.
 */
@ExperimentalRichTextApi
public fun RichTextDocument.toMarkdown(): String = MarkdownDocumentWriter.write(this)
