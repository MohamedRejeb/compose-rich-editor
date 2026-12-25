package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import com.mohamedrejeb.richeditor.ui.QuoteStyle
import com.mohamedrejeb.richeditor.paragraph.quoteIndent
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.highlight.CodeBlockColors
import com.mohamedrejeb.richeditor.highlight.CodeHighlighter
import com.mohamedrejeb.richeditor.highlight.CodeLanguage
import com.mohamedrejeb.richeditor.highlight.CodeToken
import com.mohamedrejeb.richeditor.highlight.CodeTokenizer
import com.mohamedrejeb.richeditor.paragraph.BlockSource
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.codeBlockGroups
import com.mohamedrejeb.richeditor.paragraph.forWrappedCodeLine
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock

/**
 * A code block as it sits in the rendered text: where it is and the token styles drawn over it.
 * [lastLineOffset] is an offset on the last line of the block, which [range] cannot give: its
 * end is the start of whatever follows, and an empty last line has no character of its own.
 * [indent] is the room the quotes around the block take before it. [edgeLines] are the first and the
 * last line of the block, or its only line.
 */
internal data class RenderedCodeBlock(
    val range: TextRange,
    val lastLineOffset: Int,
    val styles: List<AnnotatedString.Range<SpanStyle>>,
    val code: String,
    val language: String?,
    val indent: TextUnit = 0.sp,
    val source: BlockSource? = null,
    val edgeLines: List<TextRange> = emptyList(),
)

/**
 * The first and last line of [block] in this layout, or null when none of it was laid out.
 * maxLines and overflow stop a layout early, and asking it for a line past that point throws.
 */
internal fun TextLayoutResult.linesOf(block: RenderedCodeBlock): IntRange? {
    val textLength = layoutInput.text.length
    if (textLength == 0 || lineCount == 0) return null
    val laidOutEnd = getLineEnd(lineCount - 1)
    val lastOffset = if (laidOutEnd < textLength) laidOutEnd - 1 else laidOutEnd
    if (block.range.min > lastOffset) return null
    return getLineForOffset(block.range.min.coerceIn(0, lastOffset))..
        getLineForOffset(block.lastLineOffset.coerceIn(0, lastOffset))
}

/**
 * The top and bottom of [block] in this layout, or null when none of it was laid out. A block
 * that scrolls sideways is one placeholder, and its own rect is its extent: the metrics of the
 * line around a placeholder only cover the font.
 */
internal fun TextLayoutResult.verticalBoundsOf(block: RenderedCodeBlock): ClosedFloatingPointRange<Float>? {
    val placeholder = layoutInput.placeholders.indexOfFirst {
        it.start == block.range.min && it.end == block.range.max
    }
    placeholderRects.getOrNull(placeholder)?.let { return it.top..it.bottom }
    val lines = linesOf(block) ?: return null
    return getLineTop(lines.first)..getLineBottom(lines.last)
}

/**
 * Tokens of the blocks rendered last, so a rebuild that leaves a block's text alone (typing
 * elsewhere, a style change) does not tokenize it again.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class CodeBlockTokenCache {
    private val tokens = HashMap<Pair<String, String?>, List<CodeToken>>()
    private val used = HashSet<Pair<String, String?>>()
    private var tokenizer: CodeTokenizer? = null

    fun tokens(code: String, language: String?, tokenizer: CodeTokenizer? = null): List<CodeToken> {
        if (tokenizer != this.tokenizer) {
            tokens.clear()
            this.tokenizer = tokenizer
        }
        val key = code to language
        used += key
        return tokens.getOrPut(key) {
            // A token from outside the library is not trusted to lie inside the code.
            tokenizer?.tokenizeOrNull(code, language)?.filter { it.start >= 0 && it.start < it.end && it.end <= code.length }
                ?: language?.let { CodeLanguage.fromName(it) }?.let { CodeHighlighter.tokenize(code, it) }
                ?: emptyList()
        }
    }

    /**
     * This runs in the middle of a rebuild of the state, where an exception would leave the text,
     * the selection and the undo history out of step. Colours are not worth that.
     */
    private fun CodeTokenizer.tokenizeOrNull(code: String, language: String?): List<CodeToken>? =
        try {
            tokenize(code, language)
        } catch (e: Throwable) {
            // What JavaScript throws is no Exception, so this rules out Error instead.
            if (e is Error) throw e
            e.printStackTrace()
            null
        }

    /** Forgets every block that was not asked for since the last call. */
    fun keepOnlyUsed() {
        tokens.keys.retainAll(used)
        used.clear()
    }
}

/**
 * The code blocks of [paragraphs] located in [annotated], which must be the text built from
 * them: one ParagraphStyle range per paragraph, in order.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun renderCodeBlocks(
    paragraphs: List<RichParagraph>,
    annotated: AnnotatedString,
    colors: CodeBlockColors,
    cache: CodeBlockTokenCache,
    tokenizer: CodeTokenizer? = null,
    quoteStyle: QuoteStyle = QuoteStyle(),
    listIndent: (RichParagraph) -> TextUnit = { 0.sp },
): List<RenderedCodeBlock> {
    val ranges = annotated.paragraphStyles
    val groups = if (ranges.size == paragraphs.size) paragraphs.codeBlockGroups() else emptyList()
    val blocks = groups.map { group ->
        val start = ranges[group.first].start
        val end = ranges[group.last].end
        val chars = annotated.text.substring(start, end).toCharArray()
        // The separator that ends each line but the last is read as the line end it stands for.
        for (index in group.first until group.last) {
            val separator = ranges[index].end - 1 - start
            if (separator in chars.indices && chars[separator] == ' ') chars[separator] = '\n'
        }
        val type = paragraphs[group.first].type as? CodeBlock
        val language = type?.source?.language ?: type?.language
        val lastLine = ranges[group.last]
        RenderedCodeBlock(
            range = TextRange(start, end),
            lastLineOffset = if (lastLine.start == lastLine.end) lastLine.start else lastLine.end - 1,
            styles = cache.tokens(chars.concatToString(), language, tokenizer).map { token ->
                AnnotatedString.Range(colors.styleOf(token.kind), start + token.start, start + token.end)
            },
            code = group.joinToString("\n") { paragraphs[it].plainText() },
            language = language,
            source = type?.source,
            edgeLines = listOf(group.first, group.last).distinct().map { TextRange(ranges[it].start, ranges[it].end) },
            indent = (paragraphs[group.first].quoteIndent(quoteStyle).value + listIndent(paragraphs[group.first]).value).sp,
        )
    }
    cache.keepOnlyUsed()
    return blocks
}

/** The id of the inline content that stands for the code block at [index]. */
internal fun codeBlockInlineId(index: Int): String = "richeditor-code-block-$index"

/**
 * The code of each of these blocks as a text of its own, with the styles a wrapping block has: those
 * of [annotated], the text the blocks are in, then the tokens, then [highlights]. [baseStyle] is
 * left out: a text of its own starts from that style, and a relative size in it would count twice.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RenderedCodeBlock>.codeTexts(
    annotated: AnnotatedString,
    highlights: List<RichTextHighlight>,
    baseStyle: SpanStyle,
): List<AnnotatedString> {
    val paragraphBaseStyle = RichSpanStyle.DefaultSpanStyle.merge(baseStyle)
    // In a quote the paragraph starts from that style in the color of the quote.
    fun SpanStyle.withoutBase(): SpanStyle? = when {
        this == paragraphBaseStyle -> null
        copy(color = paragraphBaseStyle.color) == paragraphBaseStyle -> SpanStyle(color = color)
        else -> this
    }
    val spanStyles = List(size) { mutableListOf<AnnotatedString.Range<SpanStyle>>() }
    val allStyles = annotated.spanStyles + flatMap { it.styles } +
        highlights.toSpanStyleRanges(textLength = annotated.length)
    allStyles.forEach { style ->
        val item = style.item.withoutBase() ?: return@forEach
        // The blocks are in text order, so the ones under a style are next to each other.
        val firstBlock = binarySearch { if (it.range.max <= style.start) -1 else 1 }.inv()
        for (index in firstBlock until size) {
            val block = this[index]
            if (block.range.min >= style.end) break
            val start = maxOf(style.start - block.range.min, 0)
            val end = minOf(style.end - block.range.min, block.code.length)
            if (start < end) spanStyles[index] += AnnotatedString.Range(item, start, end)
        }
    }
    return mapIndexed { index, block -> AnnotatedString(text = block.code, spanStyles = spanStyles[index]) }
}

/**
 * This text with each of [blocks] turned into one paragraph that an inline placeholder stands
 * for. The characters stay where they are, so offsets in the layout still match the model.
 */
internal fun AnnotatedString.withCodeBlockPlaceholders(blocks: List<RenderedCodeBlock>): AnnotatedString {
    if (blocks.all { it.range.collapsed }) return this
    val source = this
    return buildAnnotatedString {
        var from = 0
        blocks.forEachIndexed { index, block ->
            if (block.range.collapsed) return@forEachIndexed
            // An empty piece still carries the start of the paragraph after it, here the block's
            // own first line, and a layout rejects a placeholder that touches a second paragraph.
            if (from < block.range.min) append(source.subSequence(from, block.range.min))
            withStyle(ParagraphStyle(textDirection = TextDirection.Ltr)) {
                appendInlineContent(codeBlockInlineId(index), source.text.substring(block.range.min, block.range.max))
            }
            from = block.range.max
        }
        // An empty last line of a block that ends the text is part of its placeholder.
        val endsInBlock = blocks.last().let { !it.range.collapsed && it.lastLineOffset == source.length }
        if (!endsInBlock) append(source.subSequence(from, source.length))
    }
}

/** Whether each of [lines] takes more than one row. One that maxLines cut off counts as far as it was laid out. */
internal fun TextLayoutResult.wrapsOf(lines: List<TextRange>): List<Boolean> {
    if (lineCount == 0) return lines.map { false }
    val laidOutEnd = getLineEnd(lineCount - 1)
    return lines.map { line ->
        line.end - line.start > 1 && line.start < laidOutEnd &&
            getLineForOffset(line.start) != getLineForOffset(minOf(line.end, laidOutEnd) - 1)
    }
}

/** This text with less height for the lines that begin at one of [starts], see [forWrappedCodeLine]. */
internal fun AnnotatedString.withWrappedCodeLines(starts: Set<Int>): AnnotatedString {
    if (starts.isEmpty()) return this
    return mapAnnotations { range ->
        val style = range.item
        if (style is ParagraphStyle && range.start in starts && range.start != range.end)
            AnnotatedString.Range(style.forWrappedCodeLine(), range.start, range.end, range.tag)
        else
            range
    }
}

/** This text with the token styles of [blocks] added after its own styles. */
internal fun AnnotatedString.withCodeBlockStyles(blocks: List<RenderedCodeBlock>): AnnotatedString {
    if (blocks.all { it.styles.isEmpty() }) return this
    return AnnotatedString.Builder(this).apply {
        blocks.forEach { block ->
            block.styles.forEach { range ->
                val start = range.start.coerceIn(0, length)
                val end = range.end.coerceIn(0, length)
                if (start < end) addStyle(range.item, start, end)
            }
        }
    }.toAnnotatedString()
}
