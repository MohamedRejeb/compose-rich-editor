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
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.latexOfSource
import com.mohamedrejeb.richeditor.model.restrictedTo
import com.mohamedrejeb.richeditor.model.sourceText
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentReader
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownReaderOptions
import com.mohamedrejeb.richeditor.parser.markdown.RepeatedAddresses
import com.mohamedrejeb.richeditor.parser.markdown.trimFormula

/**
 * A block that the editor shows as [lines] of Markdown, in the paragraphs of a [CodeBlock]. While they are the
 * lines that were loaded, the paragraphs are the [block] with all that Markdown cannot say. Changed lines are read again.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class BlockSource private constructor(
    val block: RichTextBlock,
    val lines: List<String>,
    /** What changed lines can be read as. The copies of a state share a source, so another state gets one of its own. */
    private val features: Set<RichTextFeature> = RichTextFeature.All,
    private val registry: RichSpanStyleRegistry = RichSpanStyleRegistry(),
) {

    // Every export reads the changed lines, so what the last ones were is kept.
    private var lastRead: Pair<List<String>, List<RichTextBlock>> = lines to listOf(block)

    /** The language of [lines] for what shows them as code. */
    val language: String get() = if (block.type is RichTextBlockType.Math) "math" else "markdown"

    /** What [lines] are now. */
    fun read(lines: List<String>): List<RichTextBlock> {
        if (lines == this.lines) return listOf(block)
        val last = lastRead
        return if (lines == last.first) last.second else readChanged(lines).also { lastRead = lines to it }
    }

    private fun readChanged(lines: List<String>): List<RichTextBlock> {
        val table = (block.type as? RichTextBlockType.Table)?.table ?: return readFormulas(lines)
        // It is in the editor already, also when tables were turned off since.
        val features = features + RichTextFeature.Table
        val options = MarkdownReaderOptions.forEditor(features)
        return TableSource(original = table, originalLines = this.lines, lines = lines) { markdown ->
            val block = MarkdownDocumentReader.read(markdown, options, registry).restrictedTo(features).blocks.singleOrNull()
            (block?.type as? RichTextBlockType.Table)?.table
        }.read()
    }

    /** The source whose changed lines are read as an editor with these [features] reads Markdown. */
    fun readWith(features: Set<RichTextFeature>, registry: RichSpanStyleRegistry): BlockSource =
        if (block.type !is RichTextBlockType.Table || this.features == features && this.registry === registry) this
        else BlockSource(block, lines, features, registry)

    /** The formula in [code], the lines of this source joined by a line feed. */
    fun latexIn(code: String): String? = if (block.type !is RichTextBlockType.Math) null else read(code.split('\n')).firstNotNullOfOrNull { (it.type as? RichTextBlockType.Math)?.latex }

    /** The [block] in Markdown for any reader, where some formulas need other delimiters than the ones shown. */
    fun markdownLines(): List<String> = when (val type = block.type) {
        is RichTextBlockType.Math -> MarkdownDocumentWriter.formulaLines(type.latex)
        else -> lines
    }

    companion object {
        /** The source of [block], or null when the editor has a form of its own for it. */
        fun of(block: RichTextBlock, repeats: RepeatedAddresses): BlockSource? = when (val type = block.type) {
            // A paragraph has no line breaks, and a formula can come with any kind of them.
            is RichTextBlockType.Math -> BlockSource(block, formulaLines(type.latex))
            is RichTextBlockType.Table -> BlockSource(block, MarkdownDocumentWriter.tableLines(type.table, repeats))
            else -> null
        }
    }
}

/** A formula as the editor shows it. The lines stay the same while it is edited, so the caret can be put back in them. */
private fun formulaLines(latex: String): List<String> =
    if (BlockFormulaDelimiter in latex) MarkdownDocumentWriter.formulaLines(latex)
    else listOf(BlockFormulaDelimiter) + latex.lines() + BlockFormulaDelimiter

internal fun List<RichParagraph>.readSourcesWith(features: Set<RichTextFeature>, registry: RichSpanStyleRegistry) {
    var last: BlockSource? = null
    var lastRead: BlockSource? = null
    fastForEach { paragraph ->
        val type = paragraph.type as? CodeBlock ?: return@fastForEach
        val source = type.source ?: return@fastForEach
        // The lines of one block keep the same source.
        val read = if (source === last) lastRead else source.readWith(features, registry)
        last = source
        lastRead = read
        if (read !== source) paragraph.type = CodeBlock(type.language, type.isBlockStart, read)
    }
}

/** What the paragraphs of [group], a code block with a source, are in a document. */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.readSource(group: IntRange, source: BlockSource): List<RichTextBlock> {
    val blocks = source.read(group.map { this[it].plainText() })
    val first = this[group.first]
    return blocks.mapIndexed { index, block ->
        block.copy(quote = if (index == 0) first.quote else first.quote?.withStart(false), listDepth = first.listDepth)
    }
}

/** The formulas in [lines], and each line around them as it was typed: it is no Markdown, as anywhere else in the editor. */
@OptIn(ExperimentalRichTextApi::class)
private fun readFormulas(lines: List<String>): List<RichTextBlock> {
    val blocks = mutableListOf<RichTextBlock>()
    val ends = FormulaEnds(lines)
    var index = 0
    while (index < lines.size) {
        val end = ends.after(index)
        val formula = if (end < 0) null else readFormula(lines.subList(index, end + 1))
        if (formula != null) {
            blocks += formula
            index = end + 1
        } else {
            // The line that ends no formula can start one.
            val next = maxOf(end, index + 1)
            lines.subList(index, next).mapTo(blocks) { RichTextBlock(text = it) }
            index = next
        }
    }
    return blocks
}

/** The formula that [lines] are from its first to its last delimiter, or null when they are none. */
@OptIn(ExperimentalRichTextApi::class)
private fun readFormula(lines: List<String>): RichTextBlock? {
    // Markdown has no empty line between two `$$`. One is there while the formula is being typed.
    if (lines.size > 1 && lines.first().trim().startsWith(BlockFormulaDelimiter)) {
        val latex = lines.joinToString("\n").trim().removeSurrounding(BlockFormulaDelimiter)
        if (BlockFormulaDelimiter !in latex && (latex.isBlank() || lines.any { it.isBlank() }))
            return RichTextBlock(type = RichTextBlockType.Math(latex.trimFormula()))
    }
    return MarkdownDocumentReader.read(lines.joinToString("\n"), MarkdownReaderOptions.Editor)
        .blocks.singleOrNull()?.takeIf { it.type is RichTextBlockType.Math }
}

/** Finds where the formulas in [lines] end, going down. Any number of lines can begin one that has no end. */
private class FormulaEnds(private val lines: List<String>) {

    // For each delimiter, how long the shortest one was that has no end below. A longer one has none either.
    private val withoutEnd = mutableMapOf<Char, Int>()

    /** The line that ends the formula that the line at [start] begins, or -1 when it begins none. */
    fun after(start: Int): Int {
        val opening = lines[start].trim()
        if (opening.startsWith(BlockFormulaDelimiter)) {
            if (opening.length > BlockFormulaDelimiter.length && opening.endsWith(BlockFormulaDelimiter)) return start
            return next(start, BlockFormulaDelimiter) { it.endsWith(BlockFormulaDelimiter) }
        }
        val fence = opening.takeWhile { it == opening[0] }
        if (fence.length < 3 || (fence[0] != '`' && fence[0] != '~')) return -1
        return next(start, fence) { line -> line.length >= fence.length && line.all { it == fence[0] } }
    }

    private inline fun next(start: Int, delimiter: String, isEnd: (String) -> Boolean): Int {
        if (delimiter.length >= (withoutEnd[delimiter[0]] ?: Int.MAX_VALUE)) return -1
        for (index in start + 1 until lines.size) if (isEnd(lines[index].trim())) return index
        withoutEnd[delimiter[0]] = delimiter.length
        return -1
    }
}

private const val BlockFormulaDelimiter = "$$"

/**
 * These paragraphs with each source that was changed read again, so that every source left is the one of its block, and
 * with every formula in a text in a span of its own. An embedded block is the text that an editor without them shows.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.withReadSources(): List<RichParagraph> {
    val separated = withSeparatedLineBlocks()
    if (separated !== this) return separated.withReadSources()
    val withText = withoutEmbeddedBlocks()
    if (withText !== this) return withText.withReadSources()
    if (none { (it.type as? CodeBlock)?.source != null || it.hasPartOfFormula() }) return this
    val result = mutableListOf<RichParagraph>()
    var index = 0
    codeBlockGroups().forEach { group ->
        val source = (this[group.first].type as CodeBlock).source ?: return@forEach
        subList(index, group.first).mapTo(result) { it.withWholeFormulas() }
        val paragraphs = slice(group)
        if (paragraphs.map { it.plainText() } == source.lines) result += paragraphs
        else {
            val read = RichTextDocumentDecoder.decode(RichTextDocument(readSource(group, source)))
            read.firstOrNull()?.unknownBlock = this[group.first].unknownBlock
            result += read
        }
        index = group.last + 1
    }
    subList(index, size).mapTo(result) { it.withWholeFormulas() }
    return result
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichParagraph.withWholeFormulas(): RichParagraph {
    // Code is written as it is.
    if (type is CodeBlock || !hasPartOfFormula()) return this
    val block = RichTextDocumentEncoder.encode(listOf(this), keepLinksOfCustomStyles = true, keepUnknownBlocks = false)
        .blocks.single().withWholeFormulas()
    val decoded = RichTextDocumentDecoder.decode(RichTextDocument(listOf(block)), nestSpans = true).single()
    return RichParagraph(
        paragraphStyle = paragraphStyle,
        type = type,
        isFromLineBreak = isFromLineBreak,
        headingStyle = headingStyle,
        quote = quote,
        listDepth = listDepth,
        unknownBlock = unknownBlock,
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

/** Whether an edit left a formula without one of its dollar signs, or with a style on a part of it. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichParagraph.hasPartOfFormula(): Boolean {
    fun RichSpan.isPart(): Boolean =
        if (richSpanStyle is FormulaSource) children.isNotEmpty() || text.latexOfSource() == null else children.fastAny { it.isPart() }
    return children.fastAny { it.isPart() }
}
