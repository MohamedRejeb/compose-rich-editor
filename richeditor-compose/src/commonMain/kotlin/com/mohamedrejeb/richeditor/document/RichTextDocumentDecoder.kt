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
import com.mohamedrejeb.richeditor.paragraph.MaxWrittenQuoteDepth
import com.mohamedrejeb.richeditor.paragraph.isQuoteEdge
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.ListStyleTypeKeywords
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import com.mohamedrejeb.richeditor.parser.utils.takeIfUsable
import com.mohamedrejeb.richeditor.parser.utils.usableLineHeightOrUnspecified
import com.mohamedrejeb.richeditor.parser.utils.withUsableValues
import com.mohamedrejeb.richeditor.utils.InlineContentPlaceholder
import com.mohamedrejeb.richeditor.utils.customMerge

@OptIn(ExperimentalRichTextApi::class)
internal object RichTextDocumentDecoder {

    fun decode(document: RichTextDocument): List<RichParagraph> {
        // The editor has no paragraph for a table, a formula or a divider: it shows their text.
        val blocks = document.blocks.flatMap { it.toTextBlocks() }
        val paragraphs = blocks.map { decodeBlock(it) }
        applyOrderedNumbers(paragraphs, blocks)
        return paragraphs
    }

    private fun decodeBlock(block: RichTextBlock): RichParagraph {
        val paragraph = RichParagraph()
        paragraph.paragraphStyle = ParagraphStyle(
            textAlign = block.textAlign,
            textDirection = block.textDirection,
            lineHeight = block.lineHeight.usableLineHeightOrUnspecified(),
            textIndent = block.textIndent?.takeIfUsable(),
        )
        paragraph.isFromLineBreak = block.isLineBreak
        paragraph.quote = block.quote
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

        val cuts = buildSet {
            add(0)
            add(block.text.length)
            block.spans.forEach { mark ->
                add(mark.range.first)
                add(mark.range.last + 1)
            }
        }.sorted()
        cuts.zipWithNext().forEach { (segStart, segEnd) ->
            if (segStart >= segEnd) return@forEach
            val covering = block.spans.filter { it.range.first <= segStart && segEnd - 1 <= it.range.last }
            val richStyle = covering.richSpanStyleWithPrecedence()
            paragraph.children += RichSpan(
                paragraph = paragraph,
                // Image spans own a single inline-content placeholder char in the raw text
                // so span textRanges line up with the rendered annotated string (see #466
                // and RichTextStateHtmlParser's img handling).
                text = if (richStyle is RichSpanStyle.Image) InlineContentPlaceholder
                       else block.text.substring(segStart, segEnd),
                spanStyle = covering.mergedSpanStyle(),
                richSpanStyle = richStyle,
            )
        }
        if (paragraph.children.isEmpty()) {
            paragraph.children += RichSpan(paragraph = paragraph)
        }

        // Bake heading visuals the way parsers do: heading defaults act as the base style
        // and user marks win over them, so explicit overrides (font size, weight 400) are
        // never clobbered on decode. Direct headingStyle assignment is the parser path.
        if (block.headingLevel > 0) {
            val headingStyle = HeadingStyle.fromLevel(block.headingLevel)
            paragraph.headingStyle = headingStyle
            paragraph.children.forEach { span ->
                span.spanStyle = headingStyle.defaultSpanStyle.customMerge(span.spanStyle)
            }
            paragraph.paragraphStyle = headingStyle.defaultParagraphStyle.merge(paragraph.paragraphStyle)
        }
        return paragraph
    }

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

    /** Precedence when several rich-span marks cover one segment: Image, Token, Link, CodeSpan, Custom. */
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
        (firstOrNull { it is RichTextSpanMark.Link } as? RichTextSpanMark.Link)?.let { link ->
            return RichSpanStyle.Link(url = link.url)
        }
        if (any { it is RichTextSpanMark.CodeSpan }) return RichSpanStyle.Code()
        (firstOrNull { it is RichTextSpanMark.Custom } as? RichTextSpanMark.Custom)?.let { custom ->
            return custom.style
        }
        return RichSpanStyle.Default
    }

    private fun applyOrderedNumbers(paragraphs: List<RichParagraph>, blocks: List<RichTextBlock>) {
        // Mirrors RichTextStateHtmlParser's ordered list counter semantics.
        val counters = mutableMapOf<Int, Int>()
        // The counters around each open quote, outermost first.
        val outerCounters = mutableListOf<Map<Int, Int>>()
        // The editor starts every list again after a paragraph that is not a list item. The next
        // item of a list that goes on carries its number as the start of that new run.
        val interruptedLevels = mutableSetOf<Int>()
        // The smallest depth since the last list item, so a run of blocks does not go through the levels each time.
        var interruptedDepth: Int? = null
        paragraphs.forEachIndexed { index, paragraph ->
            if (paragraph.type is ConfigurableListLevel) interruptedDepth = null
            val previous = paragraphs.getOrNull(index - 1)
            if (paragraph.quote != null && previous == null || paragraphs.isQuoteEdge(index)) {
                // A quote numbers its own lists. The list around it goes on after it only when the quote is in
                // one of its items.
                val quoteDepth = minOf(paragraph.quote?.depth ?: 0, MaxWrittenQuoteDepth)
                val isNewQuote = previous?.quote?.depth == paragraph.quote?.depth
                val keptDepth = if (isNewQuote) quoteDepth - 1 else quoteDepth
                if (outerCounters.size > keptDepth) {
                    counters.clear()
                    counters += outerCounters[keptDepth]
                    while (outerCounters.size > keptDepth) outerCounters.removeAt(outerCounters.lastIndex)
                }
                if (outerCounters.size < quoteDepth) {
                    val openItems = (previous?.type as? ConfigurableListLevel)?.level
                        ?: blocks.getOrNull(index - 1)?.listDepth ?: 0
                    val nesting = (blocks[index].type as? RichTextBlockType.ListItem)?.indent ?: blocks[index].listDepth
                    counters.keys.retainAll { it <= minOf(openItems, nesting) }
                    // One copy for all of them: a stored document can open many quotes in many levels, many times.
                    val outer = counters.toMap()
                    while (outerCounters.size < quoteDepth) outerCounters += outer
                }
                interruptedLevels += counters.keys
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
                        interruptedLevels.clear()
                        interruptedLevels += counters.keys
                        interruptedDepth = depth
                    }
                }
            }
        }
    }
}
