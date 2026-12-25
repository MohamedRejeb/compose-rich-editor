package com.mohamedrejeb.richeditor.document

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import com.mohamedrejeb.richeditor.paragraph.nesting
import com.mohamedrejeb.richeditor.paragraph.openItems
import com.mohamedrejeb.richeditor.paragraph.openListDepth
import com.mohamedrejeb.richeditor.paragraph.isOnlyDivider
import com.mohamedrejeb.richeditor.paragraph.isQuoteEdge
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.MarkRichSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.model.FormulaSource
import com.mohamedrejeb.richeditor.model.withFormulas
import com.mohamedrejeb.richeditor.paragraph.blocksIn
import com.mohamedrejeb.richeditor.paragraph.codeBlockGroups
import com.mohamedrejeb.richeditor.paragraph.embeddedBlock
import com.mohamedrejeb.richeditor.paragraph.readSource
import com.mohamedrejeb.richeditor.paragraph.withSeparatedLineBlocks
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.ListStyleTypeKeywords
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import com.mohamedrejeb.richeditor.utils.diff

/** U+FFFC, the placeholder each inline image occupies in a [RichTextBlock]'s text. */
internal const val InlineImagePlaceholder: Char = '￼'

@OptIn(ExperimentalRichTextApi::class)
internal object RichTextDocumentEncoder {

    fun encode(state: RichTextState): RichTextDocument = encode(state.richParagraphList)

    /**
     * @param keepLinksOfCustomStyles also marks a link where the text has a custom style. [RichTextDocumentDecoder]
     * only loads both when it nests the spans, so without that the custom style would be lost.
     * @param keepUnknownBlocks false for a format that has no form for them, which gets the paragraph that shows one.
     */
    fun encode(
        paragraphs: List<RichParagraph>,
        keepLinksOfCustomStyles: Boolean = false,
        keepUnknownBlocks: Boolean = true,
    ): RichTextDocument {
        val separated = paragraphs.withSeparatedLineBlocks()
        if (separated !== paragraphs) return encode(separated, keepLinksOfCustomStyles, keepUnknownBlocks)
        val quoteCounters = QuoteCounters()
        // How many items are around the start of the open quote. The viewer counts an item of the quote on one of
        // these levels with the deeper ones, so the first such item says its number.
        var itemsAroundQuote = 0
        val hasSources = paragraphs.any { (it.type as? CodeBlock)?.source != null }
        val sources = if (hasSources) paragraphs.codeBlockGroups().associateBy { it.first } else emptyMap()
        var sourceEnd = -1
        return RichTextDocument(
            blocks = paragraphs
                .flatMapIndexed { index, paragraph ->
                    if (index <= sourceEnd) return@flatMapIndexed emptyList()
                    val previous = paragraphs.getOrNull(index - 1)
                    if (paragraph.quote != null && previous == null || paragraphs.isQuoteEdge(index)) {
                        quoteCounters.crossEdge(
                            previous = previous?.quote,
                            quote = paragraph.quote,
                            openItems = previous?.openListDepth ?: 0,
                            nesting = paragraph.nesting,
                        )
                        itemsAroundQuote =
                            if (paragraph.quote == null) 0 else minOf(previous?.openListDepth ?: 0, paragraph.nesting)
                    }
                    val source = (paragraph.type as? CodeBlock)?.source
                    val group = sources[index]
                    val embedded = paragraph.embeddedBlock
                    if (embedded != null || source != null && group != null) {
                        quoteCounters.counters.endAt(paragraph.listDepth)
                        val blocks = if (embedded != null) embedded.blocksIn(paragraph) else {
                            sourceEnd = group!!.last
                            paragraphs.readSource(group, source!!)
                        }
                        val unknownBlock = paragraph.unknownBlock?.takeIf { keepUnknownBlocks && blocks.isNotEmpty() }
                        return@flatMapIndexed if (unknownBlock == null) blocks else unknownBlock.read(blocks.first(), paragraph.listDepth) + blocks.drop(1)
                    }
                    val unknownBlock = paragraph.unknownBlock?.takeIf { keepUnknownBlocks }
                    // A block without text goes above the item on its line.
                    val depthAbove = minOf(paragraph.nesting, previous?.openItems ?: 0)
                    if (unknownBlock?.isWithoutText == true) quoteCounters.counters.endAt(depthAbove)
                    val block = encodeParagraph(paragraph, quoteCounters.counters, keepLinksOfCustomStyles)
                    val item = block.type as? RichTextBlockType.ListItem
                    val type = paragraph.type
                    if (item != null && type is OrderedList && type.level <= itemsAroundQuote) {
                        itemsAroundQuote = 0
                        block.copy(type = item.copy(startNumber = type.number))
                    } else {
                        block
                    }.let { unknownBlock?.read(it, depthAbove) ?: listOf(it) }
                }
                .ifEmpty { listOf(RichTextBlock(text = "")) },
        )
    }

    private fun encodeParagraph(
        paragraph: RichParagraph,
        orderedCounters: MutableMap<Int, Int>,
        keepLinksOfCustomStyles: Boolean,
    ): RichTextBlock {
        if (paragraph.isOnlyDivider) {
            orderedCounters.endAt(paragraph.listDepth)
            return RichTextBlock(
                text = "",
                type = RichTextBlockType.Divider,
                quote = paragraph.quote,
                listDepth = paragraph.listDepth,
            )
        }
        val text = StringBuilder()
        val leaves = mutableListOf<StyledText>()
        paragraph.children.forEach { collectLeaves(it, text, leaves, keepLinksOfCustomStyles) }

        val type = when (val paragraphType = paragraph.type) {
            is OrderedList -> {
                // Emit startNumber whenever the visible number differs from what document
                // order alone would derive, so restarted lists and partial range snapshots
                // keep the numbers the user actually sees.
                orderedCounters.keys.filter { it > paragraphType.level }.forEach(orderedCounters::remove)
                val derivedNumber = (orderedCounters[paragraphType.level] ?: 0) + 1
                orderedCounters[paragraphType.level] = paragraphType.number
                RichTextBlockType.ListItem(
                    ordered = true,
                    indent = paragraphType.level - 1,
                    startNumber = paragraphType.number.takeIf { it != derivedNumber },
                    listStyleType = ListStyleTypeKeywords.keywordOf(paragraphType),
                    checked = paragraphType.checked,
                )
            }
            is UnorderedList -> {
                orderedCounters.keys.filter { it >= paragraphType.level }.forEach(orderedCounters::remove)
                RichTextBlockType.ListItem(
                    ordered = false,
                    indent = paragraphType.level - 1,
                    listStyleType = ListStyleTypeKeywords.keywordOf(paragraphType),
                    checked = paragraphType.checked,
                )
            }
            is CodeBlock -> {
                orderedCounters.endAt(paragraph.listDepth)
                RichTextBlockType.CodeBlock(language = paragraphType.language, isBlockStart = paragraphType.isBlockStart)
            }
            else -> {
                orderedCounters.endAt(paragraph.listDepth)
                RichTextBlockType.Paragraph
            }
        }

        // Heading visuals are baked into the paragraph style by parsers and toggleHeading;
        // subtract them the same way the HTML exporter does so they never leak into the
        // canonical document (heading identity is carried by headingLevel).
        val headingStyle = paragraph.headingStyle
        val style =
            if (headingStyle == HeadingStyle.Normal)
                paragraph.paragraphStyle
            else
                paragraph.paragraphStyle.diff(headingStyle.defaultParagraphStyle)

        return RichTextBlock(
            text = text.toString(),
            type = type,
            spans = extractMarks(leaves, headingStyle),
            headingLevel = headingStyle.level,
            textAlign = style.textAlign,
            textDirection = style.textDirection,
            lineHeight = style.lineHeight,
            // List indentation is derived from config, not content; only keep user indent
            // for non-list paragraphs (mirror RichTextStateHtmlParser.decode).
            textIndent = style.textIndent.takeIf { type is RichTextBlockType.Paragraph },
            isLineBreak = paragraph.isFromLineBreak,
            quote = paragraph.quote,
            listDepth = paragraph.listDepth,
        ).withFormulas().let { block -> if (block.spans.any { it is RichTextSpanMark.Math }) block.copy(spans = block.spans.inOrder()) else block }
    }

    /** A block ends the lists it is not in. */
    private fun MutableMap<Int, Int>.endAt(listDepth: Int) {
        keys.retainAll { it <= listDepth }
    }

    private fun collectLeaves(
        span: RichSpan,
        out: StringBuilder,
        leaves: MutableList<StyledText>,
        keepLinksOfCustomStyles: Boolean,
    ) {
        val richStyle = span.richSpanStyle
        val text = when {
            // Range extraction empties the text of out-of-range atomic spans but keeps the
            // node; an image only occupies a slot while its own placeholder text survives.
            richStyle is RichSpanStyle.Image ->
                if (richStyle.model is String && span.text.isNotEmpty()) InlineImagePlaceholder.toString() else ""
            else -> span.text
        }
        if (text.isNotEmpty()) {
            leaves += StyledText(
                start = out.length,
                endExclusive = out.length + text.length,
                spanStyle = span.fullSpanStyle,
                richSpanStyle = span.fullStyle,
                linkUrl = if (keepLinksOfCustomStyles || !span.fullStyle.isCustom()) span.linkUrl() else null,
            )
            out.append(text)
        }
        span.children.forEach { collectLeaves(it, out, leaves, keepLinksOfCustomStyles) }
    }

    private fun RichSpanStyle.isCustom(): Boolean =
        this !is RichSpanStyle.Default && this !is RichSpanStyle.Link && this !is RichSpanStyle.Code &&
            this !is RichSpanStyle.Image && this !is RichSpanStyle.Token && this !is FormulaSource &&
            this !is MarkRichSpanStyle

    private fun RichSpan.linkUrl(): String? {
        var span: RichSpan? = this
        while (span != null) {
            (span.richSpanStyle as? RichSpanStyle.Link)?.let { return it.url }
            span = span.parent
        }
        return null
    }

    /** The marks of the text that [leaves] cover. [headingStyle] says which of their styles belong to the heading. */
    fun extractMarks(leaves: List<StyledText>, headingStyle: HeadingStyle): List<RichTextSpanMark> {
        if (leaves.isEmpty()) return emptyList()

        // Heading visuals are structural, carried by headingLevel; strip them from the
        // leaf styles exactly like the HTML exporter does before emitting marks.
        val runsSource =
            if (headingStyle == HeadingStyle.Normal)
                leaves
            else
                leaves.map { it.copy(spanStyle = it.spanStyle.diff(headingStyle.defaultSpanStyle)) }

        val marks = mutableListOf<RichTextSpanMark>()
        marks += booleanRuns(runsSource) { it.spanStyle.fontWeight == FontWeight.Bold }
            .map { RichTextSpanMark.Bold(it) }
        marks += booleanRuns(runsSource) { it.spanStyle.fontStyle == FontStyle.Italic }
            .map { RichTextSpanMark.Italic(it) }
        marks += booleanRuns(runsSource) { it.spanStyle.textDecoration?.contains(TextDecoration.Underline) == true }
            .map { RichTextSpanMark.Underline(it) }
        marks += booleanRuns(runsSource) { it.spanStyle.textDecoration?.contains(TextDecoration.LineThrough) == true }
            .map { RichTextSpanMark.Strikethrough(it) }
        marks += booleanRuns(runsSource) { it.richSpanStyle is RichSpanStyle.Code }
            .map { RichTextSpanMark.CodeSpan(it) }
        marks += valueRuns(runsSource) { it.linkUrl }
            .map { (range, url) -> RichTextSpanMark.Link(range, url) }
        marks += valueRuns(runsSource) { it.spanStyle.color.takeIf { color -> color.isSpecified }?.toArgbLong() }
            .map { (range, argb) -> RichTextSpanMark.TextColor(range, argb) }
        marks += valueRuns(runsSource) { it.spanStyle.background.takeIf { color -> color.isSpecified }?.toArgbLong() }
            .map { (range, argb) -> RichTextSpanMark.Highlight(range, argb) }
        marks += valueRuns(runsSource) { it.spanStyle.fontSize.takeIf { size -> size.isSpecified } }
            .map { (range, size) -> RichTextSpanMark.FontSize(range, size) }
        // Weight 400 is the global default and stays implicit, except inside headings where
        // the baked default is bold: there an explicit 400 is a user override worth keeping.
        val isHeading = headingStyle != HeadingStyle.Normal
        marks += valueRuns(runsSource) {
            it.spanStyle.fontWeight?.weight?.takeIf { weight ->
                weight != 700 && (weight != 400 || isHeading)
            }
        }.map { (range, weight) -> RichTextSpanMark.FontWeight(range, weight) }
        marks += valueRuns(runsSource) { it.spanStyle.letterSpacing.takeIf { size -> size.isSpecified } }
            .map { (range, size) -> RichTextSpanMark.LetterSpacing(range, size) }
        marks += valueRuns(runsSource) {
            it.spanStyle.baselineShift?.multiplier?.takeIf { multiplier -> multiplier != 0f }
        }.map { (range, multiplier) -> RichTextSpanMark.BaselineShift(range, multiplier) }
        marks += valueRuns(runsSource) { it.spanStyle.shadow }
            .map { (range, shadow) ->
                RichTextSpanMark.Shadow(
                    range = range,
                    argb = shadow.color.toArgbLong(),
                    offsetX = shadow.offset.x,
                    offsetY = shadow.offset.y,
                    blurRadius = shadow.blurRadius,
                )
            }
        marks += valueRuns(runsSource) { leaf ->
            leaf.richSpanStyle.takeIf { it.isCustom() || it is FormulaSource }
        }.map { (range, style) -> RichTextSpanMark.Custom(range, style) }
        runsSource.forEach { leaf ->
            if (leaf.isMath) marks += RichTextSpanMark.Math(leaf.start..leaf.endExclusive - 1)
            when (val rich = leaf.richSpanStyle) {
                is RichSpanStyle.Image -> (rich.model as? String)?.let { url ->
                    marks += RichTextSpanMark.Image(
                        range = leaf.start..leaf.endExclusive - 1,
                        url = url,
                        // 0.sp is the parser's sentinel for a missing width/height attribute;
                        // keep it out of the canonical document so round-trips stay identical.
                        width = rich.width.takeIf { it.isSpecified && it.value != 0f } ?: TextUnit.Unspecified,
                        height = rich.height.takeIf { it.isSpecified && it.value != 0f } ?: TextUnit.Unspecified,
                        description = rich.contentDescription?.takeIf { it.isNotEmpty() },
                    )
                }
                is RichSpanStyle.Token -> marks += RichTextSpanMark.Token(
                    range = leaf.start..leaf.endExclusive - 1,
                    trigger = rich.triggerId,
                    id = rich.id,
                    label = rich.label,
                )
                else -> Unit
            }
        }
        return marks.inOrder()
    }

    /** These marks in the order every document has them in. */
    fun List<RichTextSpanMark>.inOrder(): List<RichTextSpanMark> =
        sortedWith(compareBy({ it.range.first }, { kindOrder(it) }, { it.range.last }))

    private fun booleanRuns(leaves: List<StyledText>, predicate: (StyledText) -> Boolean): List<IntRange> =
        valueRuns(leaves) { leaf -> true.takeIf { predicate(leaf) } }.map { it.first }

    /** Merges adjacent leaves carrying an equal non-null selected value into inclusive ranges. */
    private fun <V : Any> valueRuns(leaves: List<StyledText>, selector: (StyledText) -> V?): List<Pair<IntRange, V>> {
        val runs = mutableListOf<Pair<IntRange, V>>()
        var currentStart = -1
        var currentEnd = -1
        var currentValue: V? = null
        leaves.forEach { leaf ->
            val value = selector(leaf)
            if (value != null && value == currentValue && leaf.start == currentEnd) {
                currentEnd = leaf.endExclusive
            } else {
                currentValue?.let { runs += currentStart..<currentEnd to it }
                currentValue = value
                currentStart = leaf.start
                currentEnd = leaf.endExclusive
            }
        }
        currentValue?.let { runs += currentStart..<currentEnd to it }
        return runs
    }

    private fun kindOrder(mark: RichTextSpanMark): Int = when (mark) {
        is RichTextSpanMark.Bold -> 0
        is RichTextSpanMark.Italic -> 1
        is RichTextSpanMark.Underline -> 2
        is RichTextSpanMark.Strikethrough -> 3
        is RichTextSpanMark.CodeSpan -> 4
        is RichTextSpanMark.Link -> 5
        is RichTextSpanMark.TextColor -> 6
        is RichTextSpanMark.Highlight -> 7
        is RichTextSpanMark.FontSize -> 8
        is RichTextSpanMark.FontWeight -> 9
        is RichTextSpanMark.LetterSpacing -> 10
        is RichTextSpanMark.BaselineShift -> 11
        is RichTextSpanMark.Shadow -> 12
        is RichTextSpanMark.Image -> 13
        is RichTextSpanMark.Token -> 14
        is RichTextSpanMark.Unknown -> 15
        is RichTextSpanMark.Custom -> 16
        is RichTextSpanMark.Math -> 17
    }

    private fun Color.toArgbLong(): Long = toArgb().toLong() and 0xFFFFFFFFL
}

/**
 * A piece of text with one style.
 *
 * @property linkUrl the address of the link the piece is in. It is kept apart from [richSpanStyle], because an
 * image, a token or code can be in a link.
 * @property isMath the text is the source of a formula, which the editor has no style for.
 */
@OptIn(ExperimentalRichTextApi::class)
internal data class StyledText(
    val start: Int,
    val endExclusive: Int,
    val spanStyle: SpanStyle,
    val richSpanStyle: RichSpanStyle,
    val linkUrl: String? = (richSpanStyle as? RichSpanStyle.Link)?.url,
    val isMath: Boolean = false,
)
