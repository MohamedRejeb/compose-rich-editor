package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.withStart
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.model.FormulaSource
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.latexOfSource
import com.mohamedrejeb.richeditor.model.sourceText
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentReader
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownReaderOptions

/**
 * A block that the editor shows as the [lines] of its Markdown, in the paragraphs of a [CodeBlock]. While they are the
 * lines that were loaded, the paragraphs are the [block] with all that Markdown cannot say. Changed lines are read again.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class BlockSource private constructor(val block: RichTextBlock, val lines: List<String>) {

    companion object {
        /** The source of [block], or null when the editor has a form of its own for it. */
        fun of(block: RichTextBlock): BlockSource? = when (val type = block.type) {
            // A paragraph has no line breaks, and a formula can come with any kind of them.
            is RichTextBlockType.Math -> BlockSource(block, MarkdownDocumentWriter.formulaLines(type.latex))
            else -> null
        }
    }
}

/** What the paragraphs of [group], a code block with a source, are in a document. */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.readSource(group: IntRange, source: BlockSource): List<RichTextBlock> {
    val lines = group.map { this[it].plainText() }
    val blocks = if (lines == source.lines) listOf(source.block) else readSourceLines(lines)
    val first = this[group.first]
    return blocks.mapIndexed { index, block ->
        block.copy(quote = if (index == 0) first.quote else first.quote?.withStart(false), listDepth = first.listDepth)
    }
}

/** The formula in [lines] and the text around it. Text that is no formula any more stays as it was typed. */
@OptIn(ExperimentalRichTextApi::class)
private fun readSourceLines(lines: List<String>): List<RichTextBlock> {
    val blocks = MarkdownDocumentReader.read(lines.joinToString("\n"), MarkdownReaderOptions.Editor).blocks
    val isRead = blocks.any { it.type is RichTextBlockType.Math } &&
        blocks.all { it.type is RichTextBlockType.Math || it.type is RichTextBlockType.Paragraph }
    return if (isRead) blocks else lines.map { RichTextBlock(text = it) }
}

/**
 * These paragraphs with each source that was changed read again, so that every source left is the one of its block, and
 * with every formula in a text in a span of its own.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.withReadSources(): List<RichParagraph> {
    if (none { (it.type as? CodeBlock)?.source != null || it.hasPartOfFormula() }) return this
    val result = mutableListOf<RichParagraph>()
    var index = 0
    codeBlockGroups().forEach { group ->
        val source = (this[group.first].type as CodeBlock).source ?: return@forEach
        subList(index, group.first).mapTo(result) { it.withWholeFormulas() }
        result += RichTextDocumentDecoder.decode(RichTextDocument(readSource(group, source)))
        index = group.last + 1
    }
    subList(index, size).mapTo(result) { it.withWholeFormulas() }
    return result
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichParagraph.withWholeFormulas(): RichParagraph {
    if (!hasPartOfFormula()) return this
    val block = RichTextDocumentEncoder.encode(listOf(this)).blocks.single().withWholeFormulas()
    val decoded = RichTextDocumentDecoder.decode(RichTextDocument(listOf(block))).single()
    return RichParagraph(
        paragraphStyle = paragraphStyle,
        type = type,
        isFromLineBreak = isFromLineBreak,
        headingStyle = headingStyle,
        quote = quote,
        listDepth = listDepth,
    ).also {
        decoded.updateChildrenParagraph(it)
        it.children += decoded.children
    }
}

/** This block with a style of a part of a formula on all of it, because a formula is one element. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.withWholeFormulas(): RichTextBlock {
    val formulas = arrayOfNulls<IntRange>(text.length)
    spans.fastForEach { mark -> if (mark is RichTextSpanMark.Math) mark.range.forEach { formulas[it] = mark.range } }
    return copy(
        spans = spans.map { mark ->
            val range = mark.range
            if (range.isEmpty()) mark
            else mark.withRange((formulas[range.first] ?: range).first..(formulas[range.last] ?: range).last)
        },
    )
}

/** Whether an edit left a formula without one of its dollar signs, or in more than one span. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichParagraph.hasPartOfFormula(): Boolean {
    fun RichSpan.isPart(): Boolean =
        if (richSpanStyle is FormulaSource) sourceText().latexOfSource() == null else children.fastAny { it.isPart() }
    return children.fastAny { it.isPart() }
}
