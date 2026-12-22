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
 * link by reference that no link uses is left out. A custom style in HTML is left out too, and its text stays. An
 * empty [markdown] gives [RichTextDocument.empty].
 *
 * To edit Markdown, load it with [com.mohamedrejeb.richeditor.model.RichTextState.setMarkdown] instead.
 */
@ExperimentalRichTextApi
public fun RichTextDocument.Companion.fromMarkdown(markdown: String): RichTextDocument =
    MarkdownDocumentReader.read(markdown)

/**
 * Writes the document as Markdown that [fromMarkdown] reads again. Text that looks like Markdown is escaped.
 *
 * Markdown has no form for colors, sizes, alignment, list styles, the size of an image, and custom, unknown or shadow
 * marks. The text of such content is written without them. An alert that is not one of those in [RichTextAlert.Companion]
 * is written as a quote. A `<` in a formula that could start an HTML tag gets a space behind it.
 */
@ExperimentalRichTextApi
public fun RichTextDocument.toMarkdown(): String = MarkdownDocumentWriter.write(this)
