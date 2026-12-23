package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.parser.html.RichTextStateHtmlParser

/**
 * What [MarkdownDocumentReader] makes of Markdown that a document and the editor see differently.
 *
 * @property keepBlankLines an empty line is an empty paragraph, and every line is a paragraph of its own. The editor
 * writes its paragraphs as lines, so for the editor a line end is content. Everywhere else it is layout: an empty line
 * ends a paragraph, and a line end inside of one is a line break.
 * @property keepNumbers an item has the number it is written with. Otherwise only the first item of a list says where it
 * starts, as in CommonMark.
 * @property readMath formulas are read as formulas. Otherwise they stay in the text as they are written.
 * @property keepsTables a table is a block. Otherwise it becomes text, and the empty lines around it are content.
 * @property readIndentedCode text behind four spaces is code. Otherwise the spaces are dropped.
 * @property keepUnusedReferences the address of a link that no link uses, such as `[a]: b`, stays as text.
 * @property readDividers horizontal lines are read. Otherwise they are left out.
 * @property keepAlertTitles the title of an alert in HTML stays as text, see [RichTextStateHtmlParser.encode].
 */
internal class MarkdownReaderOptions private constructor(
    val keepBlankLines: Boolean,
    val keepNumbers: Boolean,
    val readMath: Boolean,
    val keepsTables: Boolean,
    val readIndentedCode: Boolean,
    val readDividers: Boolean,
    val keepUnusedReferences: Boolean,
    val keepAlertTitles: Boolean = false,
) {
    /** Whether the empty lines around a quote are only syntax. Without quotes they are between two paragraphs. */
    val keepsQuotes: Boolean get() = !keepAlertTitles

    companion object {
        val Document = MarkdownReaderOptions(
            keepBlankLines = false,
            keepNumbers = false,
            readMath = true,
            keepsTables = true,
            readIndentedCode = true,
            readDividers = true,
            keepUnusedReferences = false,
        )

        val Editor = forEditor(RichTextFeature.All)

        /** For an editor with these [features]. */
        fun forEditor(features: Set<RichTextFeature>): MarkdownReaderOptions = editor(
            keepAlertTitles = RichTextFeature.Quote !in features,
            readMath = RichTextFeature.Math in features,
            keepsTables = RichTextFeature.Table in features,
        )

        private fun editor(keepAlertTitles: Boolean, readMath: Boolean, keepsTables: Boolean) = MarkdownReaderOptions(
            keepBlankLines = true,
            keepNumbers = true,
            readMath = readMath,
            keepsTables = keepsTables,
            readIndentedCode = false,
            readDividers = true,
            keepUnusedReferences = true,
            keepAlertTitles = keepAlertTitles,
        )
    }
}
