package com.mohamedrejeb.richeditor.document

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.model.FormulaSource
import com.mohamedrejeb.richeditor.model.withFormulaSources
import com.mohamedrejeb.richeditor.paragraph.BlockSource
import com.mohamedrejeb.richeditor.paragraph.codeBlockOf
import com.mohamedrejeb.richeditor.paragraph.dividerParagraph
import com.mohamedrejeb.richeditor.paragraph.isQuoteEdge
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.UnknownBlock
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.ListStyleTypeKeywords
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import com.mohamedrejeb.richeditor.parser.markdown.FormulaStyle
import com.mohamedrejeb.richeditor.parser.markdown.RepeatedAddresses
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import com.mohamedrejeb.richeditor.parser.utils.takeIfUsable
import com.mohamedrejeb.richeditor.parser.utils.usableLineHeightOrUnspecified
import com.mohamedrejeb.richeditor.parser.utils.withUsableValues
import com.mohamedrejeb.richeditor.utils.InlineContentPlaceholder
import com.mohamedrejeb.richeditor.utils.customMerge

@OptIn(ExperimentalRichTextApi::class)
internal object RichTextDocumentDecoder {

    /**
     * @param nestSpans the marks that cover less of the text are in the spans of those that cover more, so bold text
     * with a word in italics is one bold span with a span in it, as Markdown writes it. Otherwise the spans are in a row.
     * @param repeats for all the tables of the document together.
     */
    fun decode(
        document: RichTextDocument,
        nestSpans: Boolean = false,
        repeats: RepeatedAddresses = RepeatedAddresses(document.blocks.sumOf { it.text.length }),
    ): List<RichParagraph> {
        val blocks = mutableListOf<RichTextBlock>()
        val paragraphs = mutableListOf<RichParagraph>()
        document.blocks.fastForEach { block ->
            val source = BlockSource.of(block, repeats)
            if (source != null) {
                val lines = codeBlockOf(language = null, lines = source.lines, source = source)
                lines.fastForEachIndexed { index, line ->
                    line.quote = if (index == 0) block.quote else block.quote?.withStart(false)
                    line.listDepth = minOf(block.listDepth, MaxSpanDepth)
                    blocks += block
                }
                paragraphs += lines
                return@fastForEach
            }
            if (block.type is RichTextBlockType.Unknown) {
                val unknownBlock = UnknownBlock(block)
                val shown = unknownBlock.shown.withUsableLevel()
                blocks += shown
                paragraphs += decodeBlock(shown, nestSpans).also { it.unknownBlock = unknownBlock }
                return@fastForEach
            }
            val textBlocks = if (block.type is RichTextBlockType.Divider) listOf(block) else block.toTextBlocks()
            textBlocks.fastForEach {
                var usable = it.withUsableLevel().withFormulaSources()
                // The lines of a table or a formula are code in the editor, which this code would join.
                val code = usable.type as? RichTextBlockType.CodeBlock
                val typeAbove = blocks.lastOrNull()?.type
                if (code != null && (typeAbove is RichTextBlockType.Table || typeAbove is RichTextBlockType.Math))
                    usable = usable.copy(type = code.copy(isBlockStart = true))
                blocks += usable
                paragraphs += decodeBlock(usable, nestSpans)
            }
        }
        applyOrderedNumbers(paragraphs, blocks)
        return paragraphs
    }

    /** Nested as deep as in Markdown at most. A larger level could overflow in the width of its indent. */
    private fun RichTextBlock.withUsableLevel(): RichTextBlock {
        val item = type as? RichTextBlockType.ListItem
        if (listDepth <= MaxSpanDepth && (item == null || item.indent < MaxSpanDepth)) return this
        return copy(
            type = item?.copy(indent = minOf(item.indent, MaxSpanDepth - 1)) ?: type,
            listDepth = minOf(listDepth, MaxSpanDepth),
        )
    }

    /** The spans of a [text] with [marks], nested as Markdown writes them. */
    fun nestedSpans(text: String, marks: List<RichTextSpanMark>): List<RichSpan> =
        nestedSpans(text, start = 0, end = text.length, marks.toSpanMarks(text), RichParagraph(), parent = null)

    private fun List<RichTextSpanMark>.toSpanMarks(text: String): List<SpanMark> =
        map { SpanMark(it, start = maxOf(it.range.first, 0), end = minOf(it.range.last + 1, text.length)) }
            .filter { it.start < it.end }

    private fun decodeBlock(block: RichTextBlock, nestSpans: Boolean): RichParagraph {
        if (block.type is RichTextBlockType.Divider) return dividerParagraph(block.quote, block.listDepth)

        val paragraph = RichParagraph()
        paragraph.paragraphStyle = ParagraphStyle(
            textAlign = block.textAlign,
            textDirection = block.textDirection,
            lineHeight = block.lineHeight.usableLineHeightOrUnspecified(),
            textIndent = block.textIndent?.takeIfUsable(),
        )
        paragraph.isFromLineBreak = block.isLineBreak
        paragraph.quote = block.quote
        paragraph.listDepth = block.listDepth
        val type = block.type
        if (type is RichTextBlockType.ListItem) {
            // Constructed like RichTextStateHtmlParser does for <li>; the real number is
            // recomputed in applyOrderedNumbers.
            paragraph.type =
                if (type.ordered) {
                    OrderedList(
                        number = 1,
                        initialLevel = type.indent + 1,
                        startFrom = type.startNumber ?: 1,
                        styleTypeOverride = ListStyleTypeKeywords.orderedFromKeyword(type.listStyleType),
                        checked = type.checked,
                    )
                } else {
                    UnorderedList(
                        initialLevel = type.indent + 1,
                        styleTypeOverride = ListStyleTypeKeywords.unorderedFromKeyword(type.listStyleType),
                        checked = type.checked,
                    )
                }
        }
        if (type is RichTextBlockType.CodeBlock) {
            paragraph.type = CodeBlock(language = type.language, isBlockStart = type.isBlockStart)
        }

        val marks = block.spans.toSpanMarks(block.text)
        paragraph.children +=
            if (nestSpans) nestedSpans(block.text, start = 0, end = block.text.length, marks, paragraph, parent = null)
            else spansInRow(block.text, marks, paragraph)
        if (paragraph.children.isEmpty()) {
            paragraph.children += RichSpan(paragraph = paragraph)
        }

        // Bake heading visuals the way parsers do: heading defaults act as the base style
        // and user marks win over them, so explicit overrides (font size, weight 400) are
        // never clobbered on decode. Direct headingStyle assignment is the parser path.
        if (block.headingLevel > 0) {
            val headingStyle = HeadingStyle.fromLevel(block.headingLevel)
            paragraph.headingStyle = headingStyle
            if (nestSpans && paragraph.children.any { it.spanStyle.fontSize.isEm }) {
                // Such a size is relative to the one of the heading, so it has to be in a span that has it.
                val spans = paragraph.children.toList()
                val first = spans.first()
                val isTextFirst = first.children.isEmpty() && first.spanStyle == SpanStyle() && first.richSpanStyle is RichSpanStyle.Default
                val heading = if (isTextFirst) first else RichSpan(paragraph = paragraph)
                heading.spanStyle = headingStyle.defaultSpanStyle
                spans.drop(if (isTextFirst) 1 else 0).forEach {
                    it.parent = heading
                    heading.children += it
                }
                paragraph.children.clear()
                paragraph.children += heading
            } else {
                paragraph.children.forEach { span ->
                    span.spanStyle = headingStyle.defaultSpanStyle.customMerge(span.spanStyle)
                }
            }
            if (nestSpans) paragraph.children.forEach { limitRelativeSizes(it.children) }
            paragraph.paragraphStyle = headingStyle.defaultParagraphStyle.merge(paragraph.paragraphStyle)
        }
        return paragraph
    }

    /** The size of a heading counts too when sizes multiply to one that cannot be drawn. */
    private fun limitRelativeSizes(spans: List<RichSpan>) {
        spans.forEach { span ->
            if (span.spanStyle.fontSize.isEm) span.spanStyle = span.spanStyle.withUsableValues(parent = span.parent)
            limitRelativeSizes(span.children)
        }
    }

    /** A [mark] in the part of the text that it is still needed for. */
    private class SpanMark(val mark: RichTextSpanMark, val start: Int, val end: Int) {
        fun with(start: Int = this.start, end: Int = this.end) = SpanMark(mark, start, end)
    }

    private fun spansInRow(text: String, marks: List<SpanMark>, paragraph: RichParagraph): List<RichSpan> {
        val cuts = buildSet {
            add(0)
            add(text.length)
            marks.forEach {
                add(it.start)
                add(it.end)
            }
        }.sorted()
        // The marks over the text from a cut on, in their order. All of them at each cut would be too slow for many marks.
        val open = mutableListOf<IndexedValue<SpanMark>>()
        val sorted = marks.withIndex().sortedBy { it.value.start }
        var next = 0
        return cuts.zipWithNext { start, end ->
            open.removeAll { it.value.end <= start }
            val isAdded = next < sorted.size && sorted[next].value.start <= start
            while (next < sorted.size && sorted[next].value.start <= start) open += sorted[next++]
            if (isAdded) open.sortBy { it.index }
            val all = open.map { it.value }
            // A link wins over a custom style, but a formula can be in one.
            val hasLink = all.any { it.mark is RichTextSpanMark.Link }
            val covering = if (hasLink) all.filter { it.mark !is RichTextSpanMark.Custom || it.mark.style is FormulaSource } else all
            spanOf(text, start, end, outer = covering, inner = emptyList(), paragraph, parent = null)
        }
    }

    /**
     * The spans of [text] from [start] to [end]. What covers more of the text is around what covers less. Of two marks
     * that overlap, one is cut in two, but never a link: that would make two links of it. Code is always the innermost
     * span, because nothing in it can have a style of its own in Markdown and a link in it would end it.
     */
    private fun nestedSpans(
        text: String,
        start: Int,
        end: Int,
        marks: List<SpanMark>,
        paragraph: RichParagraph,
        parent: RichSpan?,
    ): List<RichSpan> {
        val spans = mutableListOf<RichSpan>()
        val sorted = marks.sortedBy { it.start }
        val links = sorted.filter { it.mark is RichTextSpanMark.Link }
        var next = 0
        // The marks that start here, or that go on here.
        var open = mutableListOf<SpanMark>()
        var position = start
        while (position < end) {
            while (next < sorted.size && sorted[next].start <= position) open += sorted[next++]
            if (open.isEmpty()) {
                val textEnd = sorted.getOrNull(next)?.start ?: end
                spans += RichSpan(paragraph = paragraph, parent = parent, text = text.substring(position, textEnd))
                position = textEnd
                continue
            }

            val code = open.filter { it.mark.isCode() }
            val around = if (code.size == open.size) code else open - code.toSet()
            val openEnd =
                if (around === code) minOf(code.maxOf { it.end }, sorted.getOrNull(next)?.start ?: end)
                else around.maxOf { it.end }
            val lastLink = links.getOrNull(links.binarySearch { if (it.start < openEnd) -1 else 1 }.inv() - 1)
            val spanEnd = if (lastLink != null && lastLink.start > position && lastLink.end > openEnd) lastLink.start else openEnd
            val outer = around.filterTo(mutableListOf()) { it.end >= spanEnd }
            val inner = around.filterTo(mutableListOf()) { it.end < spanEnd }
            if (around !== code) code.mapTo(inner) { it.with(end = minOf(it.end, spanEnd)) }
            open = open.mapNotNullTo(mutableListOf()) { if (it.end > spanEnd) it.with(start = spanEnd) else null }
            while (next < sorted.size && sorted[next].start < spanEnd) {
                val mark = sorted[next++]
                inner += mark.with(end = minOf(mark.end, spanEnd))
                if (mark.end > spanEnd) open += mark.with(start = spanEnd)
            }
            if (inner.all { it.mark.isCode() && it.start == position && it.end == spanEnd }) {
                outer += inner
                inner.clear()
            }
            spans += spanOf(text, position, spanEnd, outer, inner, paragraph, parent)
            position = spanEnd
        }
        return spans
    }

    /** The span of [text] from [start] to [end] that has all of the [outer] marks, with the [inner] ones in it. */
    private fun spanOf(
        text: String,
        start: Int,
        end: Int,
        outer: List<SpanMark>,
        inner: List<SpanMark>,
        paragraph: RichParagraph,
        parent: RichSpan?,
    ): RichSpan {
        val marks = outer.map { it.mark }
        val richStyle = marks.richSpanStyleWithPrecedence()
        val link = marks.firstOrNull { it is RichTextSpanMark.Link } as? RichTextSpanMark.Link
        // A span has one rich style, so a link around an image, a token or code is a span of its own.
        val isInLink = link != null && richStyle !is RichSpanStyle.Default
        val span = RichSpan(
            paragraph = paragraph,
            parent = parent,
            spanStyle = marks.mergedSpanStyle(),
            richSpanStyle = if (link != null) RichSpanStyle.Link(url = link.url) else richStyle,
        )
        if (isInLink) {
            span.children += spanOf(text, start, end, outer.filter { it.mark.isInLink() }, inner, paragraph, span)
            return span
        }
        // Image spans own a single inline-content placeholder char in the raw text
        // so span textRanges line up with the rendered annotated string (see #466
        // and RichTextStateHtmlParser's img handling).
        if (richStyle is RichSpanStyle.Image) {
            span.text = InlineContentPlaceholder
            return span
        }
        val children = nestedSpans(text, start, end, inner, paragraph, span)
        // The text of a span is in front of its children.
        val isTextFirst = (inner.minOfOrNull { it.start } ?: end) > start
        if (isTextFirst) span.text = children.first().text
        span.children += if (isTextFirst) children.drop(1) else children
        return span
    }

    /** Whether the text is written as it is, so that no other mark can be in it. */
    private fun RichTextSpanMark.isCode(): Boolean =
        this is RichTextSpanMark.CodeSpan || (this is RichTextSpanMark.Custom && (style === FormulaStyle || style is FormulaSource))

    private fun RichTextSpanMark.isInLink(): Boolean =
        this is RichTextSpanMark.CodeSpan || this is RichTextSpanMark.Image ||
            this is RichTextSpanMark.Token || this is RichTextSpanMark.Custom

    internal fun List<RichTextSpanMark>.mergedSpanStyle(): SpanStyle {
        var style = SpanStyle()
        val decorations = mutableListOf<TextDecoration>()
        forEach { mark ->
            when (mark) {
                is RichTextSpanMark.Bold -> style = style.copy(fontWeight = FontWeight.Bold)
                is RichTextSpanMark.FontWeight ->
                    // Compose throws on any other weight.
                    if (mark.weight in 1..1000) style = style.copy(fontWeight = FontWeight(mark.weight))
                is RichTextSpanMark.Italic -> style = style.copy(fontStyle = FontStyle.Italic)
                is RichTextSpanMark.Underline -> decorations += TextDecoration.Underline
                is RichTextSpanMark.Strikethrough -> decorations += TextDecoration.LineThrough
                is RichTextSpanMark.TextColor -> style = style.copy(color = Color(mark.argb.toInt()))
                is RichTextSpanMark.Highlight -> style = style.copy(background = Color(mark.argb.toInt()))
                is RichTextSpanMark.FontSize -> style = style.copy(fontSize = mark.size)
                is RichTextSpanMark.LetterSpacing -> style = style.copy(letterSpacing = mark.size)
                is RichTextSpanMark.BaselineShift -> style = style.copy(baselineShift = BaselineShift(mark.multiplier))
                is RichTextSpanMark.Shadow -> style = style.copy(
                    shadow = Shadow(
                        color = Color(mark.argb.toInt()),
                        offset = Offset(mark.offsetX, mark.offsetY),
                        blurRadius = mark.blurRadius,
                    ),
                )
                is RichTextSpanMark.Link, is RichTextSpanMark.CodeSpan,
                is RichTextSpanMark.Image, is RichTextSpanMark.Token,
                is RichTextSpanMark.Math, is RichTextSpanMark.Unknown, is RichTextSpanMark.Custom -> Unit
            }
        }
        if (decorations.isNotEmpty()) {
            style = style.copy(textDecoration = TextDecoration.combine(decorations))
        }
        return style.withUsableValues()
    }

    /** Precedence when several rich-span marks cover one segment: Image, Token, CodeSpan, Custom. */
    private fun List<RichTextSpanMark>.richSpanStyleWithPrecedence(): RichSpanStyle {
        (firstOrNull { it is RichTextSpanMark.Image } as? RichTextSpanMark.Image)?.let { image ->
            return RichSpanStyle.Image(
                model = image.url,
                width = image.width.takeIf { it.value >= 0f && it.value.isFinite() } ?: 0.sp,
                height = image.height.takeIf { it.value >= 0f && it.value.isFinite() } ?: 0.sp,
                contentDescription = image.description.orEmpty(),
            )
        }
        (firstOrNull { it is RichTextSpanMark.Token } as? RichTextSpanMark.Token)?.let { token ->
            return RichSpanStyle.Token(triggerId = token.trigger, id = token.id, label = token.label)
        }
        if (any { it is RichTextSpanMark.CodeSpan }) return RichSpanStyle.Code()
        (firstOrNull { it is RichTextSpanMark.Custom } as? RichTextSpanMark.Custom)?.let { custom ->
            return custom.style
        }
        return RichSpanStyle.Default
    }

    private fun applyOrderedNumbers(paragraphs: List<RichParagraph>, blocks: List<RichTextBlock>) {
        // Mirrors RichTextStateHtmlParser's ordered list counter semantics.
        val quoteCounters = QuoteCounters()
        val counters = quoteCounters.counters
        // The editor starts every list again at the edges of a quote. The next item of a list that goes on carries
        // its number as the start of that new run.
        val interruptedLevels = mutableSetOf<Int>()
        // The smallest depth since the last list item, so a run of blocks does not go through the levels each time.
        var interruptedDepth: Int? = null
        paragraphs.forEachIndexed { index, paragraph ->
            if (paragraph.type is ConfigurableListLevel) interruptedDepth = null
            val previous = paragraphs.getOrNull(index - 1)
            if (paragraph.quote != null && previous == null || paragraphs.isQuoteEdge(index)) {
                quoteCounters.crossEdge(
                    previous = previous?.quote,
                    quote = paragraph.quote,
                    openItems = (previous?.type as? ConfigurableListLevel)?.level
                        ?: blocks.getOrNull(index - 1)?.listDepth ?: 0,
                    nesting = (blocks[index].type as? RichTextBlockType.ListItem)?.indent ?: blocks[index].listDepth,
                )
                interruptedLevels += counters.keys
                interruptedDepth = null
            }
            when (val type = paragraph.type) {
                is OrderedList -> {
                    counters.keys.filter { it > type.level }.forEach(counters::remove)
                    val startNumber = (blocks[index].type as? RichTextBlockType.ListItem)?.startNumber
                    val number = startNumber ?: ((counters[type.level] ?: 0) + 1)
                    val numbered = if (interruptedLevels.remove(type.level)) type.copy(startFrom = number) else type
                    numbered.number = number
                    paragraph.type = numbered
                    counters[type.level] = number
                }
                is UnorderedList -> {
                    counters.keys.filter { it >= type.level }.forEach(counters::remove)
                }
                // A block inside a list item does not end the lists around it.
                else -> {
                    val depth = blocks[index].listDepth
                    val previousDepth = interruptedDepth
                    if (previousDepth == null || depth < previousDepth) {
                        counters.keys.filter { it > depth }.forEach(counters::remove)
                        interruptedLevels.retainAll(counters.keys)
                        interruptedDepth = depth
                    }
                }
            }
        }
    }
}
