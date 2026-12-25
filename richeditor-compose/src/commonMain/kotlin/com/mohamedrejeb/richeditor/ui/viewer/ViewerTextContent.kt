package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.ui.DefaultRichTextInlineScope
import com.mohamedrejeb.richeditor.ui.InlineMathInfo
import com.mohamedrejeb.richeditor.ui.LinkInfo
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import com.mohamedrejeb.richeditor.ui.RichTextViewerSlots
import com.mohamedrejeb.richeditor.utils.customMerge

/** More marks than this over one character are not from an editor. The ones that start last are left out. */
internal const val MaxMarksAtOnce = 100

internal val MonospaceSpanStyle = SpanStyle(fontFamily = FontFamily.Monospace)

/** The settings an app-defined [RichSpanStyle] reads its style from. The viewer has no state to take them from. */
internal val ViewerSpanConfig = RichTextConfig(updateText = {})

internal fun inlineImageId(index: Int): String = "richeditor-viewer-image-$index"

internal fun inlineSlotId(index: Int): String = "richeditor-viewer-slot-$index"

/**
 * Stands in a text for content an app draws. It is one character, because the text engines outside
 * Android lay out inline content as one, whatever it stands for, and later offsets would be wrong.
 */
private const val InlineSlotText = "\uFFFC"

/**
 * The text of a block with its marks applied.
 *
 * @property codeRanges where the background of inline code is drawn.
 * @property customStyles the app-defined styles, which can draw behind their text.
 * @property imageRanges where each image that is inline content sits, by its index.
 * @property slotRanges where the content of each [InlineSlot] sits, by its index.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class ViewerTextContent(
    val text: AnnotatedString,
    val codeRanges: List<TextRange>,
    val customStyles: List<Pair<RichSpanStyle, TextRange>>,
    val imageRanges: Map<Int, TextRange> = emptyMap(),
    val slotRanges: List<TextRange> = emptyList(),
)

/**
 * A part of a text that [entry] of the app draws: [mark] is the link or the formula it replaces, and
 * [info] what the entry is given. Two that draw the same are equal, so a text is not laid out again.
 */
@OptIn(ExperimentalRichTextApi::class)
@Immutable
internal class InlineSlot(
    val mark: RichTextSpanMark,
    private val info: Any,
    private val entry: Any,
    val content: @Composable () -> Unit,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is InlineSlot && mark == other.mark && info == other.info && entry === other.entry)

    override fun hashCode(): Int = 31 * mark.hashCode() + info.hashCode()
}

/** The parts of [text] that have an entry in [slots], in text order. One that overlaps an earlier one is left out. */
@OptIn(ExperimentalRichTextApi::class)
internal fun inlineSlotsOf(
    text: String,
    spans: List<RichTextSpanMark>,
    textStyle: TextStyle,
    slots: RichTextViewerSlots,
): List<InlineSlot> {
    if (!slots.hasInline) return emptyList()
    val marks = spans.atMostAtOnce(MaxMarksAtOnce).sortedWith(compareBy({ it.range.first }, { -it.range.last }, { it !is RichTextSpanMark.Link }))
    if (marks.none { it is RichTextSpanMark.Link || it is RichTextSpanMark.Math }) return emptyList()

    val images = imagesOf(spans)
    val order = HashMap<RichTextSpanMark, Int>()
    spans.forEachIndexed { index, mark -> order[mark] = index }
    val open = mutableListOf<RichTextSpanMark>()
    var next = 0
    var end = 0
    return marks.mapNotNull { mark ->
        if (mark !is RichTextSpanMark.Link && mark !is RichTextSpanMark.Math) return@mapNotNull null
        if (mark.range.first < end || mark.range.isEmpty()) return@mapNotNull null
        while (next < marks.size && marks[next].range.first <= mark.range.first) open += marks[next++]
        open.removeAll { it.range.last < mark.range.first }
        fun styleHere() = textStyle.mergedWith(open.filter { it.range.last >= mark.range.last }.sortedBy { order[it] })

        val slot = when (mark) {
            is RichTextSpanMark.Math -> slots.inlineMath?.let { entry ->
                val formula = InlineMathInfo(text.substring(mark.range), styleHere())
                InlineSlot(mark, formula, entry) { DefaultRichTextInlineScope.entry(formula) }
            }
            is RichTextSpanMark.Link -> if (!slots.hasLinks || !canOpenLink(mark.url)) null else {
                val link = LinkInfo(mark.url, textWithDescriptions(text, mark.range, images), styleHere())
                slots.linkFor(link)?.let { entry -> InlineSlot(mark, link, entry) { DefaultRichTextInlineScope.entry(link) } }
            }
            else -> null
        }
        slot?.also { end = mark.range.last + 1 }
    }
}

/** This style with [marks] applied, for content in a line. The indent is for the lines and not for what is in one. */
@OptIn(ExperimentalRichTextApi::class)
private fun TextStyle.mergedWith(marks: List<RichTextSpanMark>): TextStyle {
    val ownSize = fontSizeInSp()
    val own = marks.filterIsInstance<RichTextSpanMark.Custom>()
        .fold(SpanStyle()) { merged, mark -> merged.customMerge(mark.style.getSpanStyle(ViewerSpanConfig)) }
    val style = own.customMerge(with(RichTextDocumentDecoder) { marks.mergedSpanStyle() }).drawable(ownSize)
    val size = if (style.fontSize.isSpecified) style.fontSize.inSp(ownSize).sp else style.fontSize
    return copy(textIndent = null).merge(style.copy(fontSize = size))
}

/** The part of [text] in [range], with the description of each of [images] in place of its character. */
@OptIn(ExperimentalRichTextApi::class)
private fun textWithDescriptions(text: String, range: IntRange, images: List<RichTextSpanMark.Image>): String = buildString {
    var position = range.first
    var index = images.binarySearchBy(range.first) { it.range.first }.let { if (it < 0) -it - 1 else it }
    while (index < images.size && images[index].range.last <= range.last) {
        val image = images[index++]
        append(text, position, image.range.first)
        append(image.description.orEmpty())
        position = image.range.last + 1
    }
    append(text, position, range.last + 1)
}

/** The images among [spans] that are not in one of [slots], in text order. */
@OptIn(ExperimentalRichTextApi::class)
internal fun imagesOutside(slots: List<InlineSlot>, spans: List<RichTextSpanMark>): List<RichTextSpanMark.Image> {
    var next = 0
    return imagesOf(spans).filter { image ->
        while (next < slots.size && slots[next].mark.range.last < image.range.first) next++
        next == slots.size || slots[next].mark.range.first > image.range.last
    }
}

/**
 * The images among [spans] in text order. An image covers one character, and a second one over the
 * same character is left out.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun imagesOf(spans: List<RichTextSpanMark>): List<RichTextSpanMark.Image> {
    var end = 0
    return spans.filterIsInstance<RichTextSpanMark.Image>().sortedBy { it.range.first }.filter { image ->
        (image.range.first >= end).also { if (it) end = image.range.last + 1 }
    }
}

/**
 * [prefix] followed by [text] with [spans] applied. The image at an index in [images] is inline
 * content when [isImageLoaded] says so and its description when not. The text around the marks is
 * [fontSize] sp large. Each of [replaced], in text order, is inline content too, and no image is in one of them.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun viewerTextContent(
    text: String,
    spans: List<RichTextSpanMark>,
    style: RichTextStyle,
    uriHandler: UriHandler,
    images: List<RichTextSpanMark.Image> = emptyList(),
    isImageLoaded: (index: Int) -> Boolean = { false },
    prefix: AnnotatedString = AnnotatedString(""),
    fontSize: Float = DefaultFontSize.value,
    replaced: List<RichTextSpanMark> = emptyList(),
): ViewerTextContent {
    val builder = AnnotatedString.Builder()
    builder.append(prefix)

    // Where each character ends up: a description is longer than the character it stands for.
    val offsets = IntArray(text.length + 1)
    var position = 0
    fun appendTextUntil(end: Int) {
        for (offset in position until end) offsets[offset] = builder.length + offset - position
        builder.append(text.substring(position, end))
        position = end
    }
    val slotRanges = mutableListOf<TextRange>()
    fun appendSlotsUntil(end: Int) {
        while (slotRanges.size < replaced.size && replaced[slotRanges.size].range.first < end) {
            val range = replaced[slotRanges.size].range
            appendTextUntil(range.first)
            val start = builder.length
            for (offset in range) offsets[offset] = start
            position = range.last + 1
            builder.appendInlineContent(inlineSlotId(slotRanges.size), InlineSlotText)
            slotRanges += TextRange(start, builder.length)
        }
    }
    val imageRanges = mutableMapOf<Int, TextRange>()
    images.forEachIndexed { index, image ->
        appendSlotsUntil(image.range.first)
        appendTextUntil(image.range.first)
        for (offset in image.range) offsets[offset] = builder.length
        position = image.range.last + 1
        if (isImageLoaded(index)) {
            val start = builder.length
            builder.appendInlineContent(inlineImageId(index), text.substring(image.range))
            imageRanges[index] = TextRange(start, builder.length)
        } else {
            builder.append(image.description.orEmpty())
        }
    }
    appendSlotsUntil(text.length)
    appendTextUntil(text.length)
    offsets[text.length] = builder.length
    fun rangeOf(mark: RichTextSpanMark) = TextRange(offsets[mark.range.first], offsets[mark.range.last + 1])

    val linkStyle = style.links.style ?: SpanStyle()
    // The style of the link itself is part of the segments below, so a colour or a decoration set on
    // the text is kept.
    val linkStyles = TextLinkStyles(
        style = null,
        focusedStyle = style.links.focusedStyle,
        hoveredStyle = style.links.hoveredStyle,
        pressedStyle = style.links.pressedStyle,
    )
    val codeRanges = mutableListOf<TextRange>()
    val customStyles = mutableListOf<Pair<RichSpanStyle, TextRange>>()
    val replacedMarks = replaced.toHashSet()
    val slotRangeSet = slotRanges.toHashSet()
    val outside = spans.mapNotNull { if (it in replacedMarks) null else it.cutAt(replaced) }
    val marks = outside.atMostAtOnce(MaxMarksAtOnce)
    val openableLinks = marks.filterTo(HashSet()) { it is RichTextSpanMark.Link && canOpenLink(it.url) }
    marks.forEach { mark ->
        val range = rangeOf(mark)
        if (range.collapsed) return@forEach
        // A background of only a replaced part says how that part looks without an entry.
        if (range in slotRangeSet && mark !is RichTextSpanMark.Link) return@forEach
        when (mark) {
            is RichTextSpanMark.CodeSpan -> codeRanges += range
            is RichTextSpanMark.Custom -> customStyles += mark.style to range
            is RichTextSpanMark.Link -> if (mark in openableLinks) {
                val link = LinkAnnotation.Url(mark.url, linkStyles) { uriHandler.openLink(mark.url) }
                builder.addLink(link, range.min, range.max)
            }
            else -> Unit
        }
    }

    fun baseStyleOf(mark: RichTextSpanMark): SpanStyle? = when (mark) {
        is RichTextSpanMark.CodeSpan -> MonospaceSpanStyle.merge(style.inlineCode.textStyle)
        is RichTextSpanMark.Math -> MonospaceSpanStyle
        is RichTextSpanMark.Link -> linkStyle.takeIf { mark in openableLinks }
        is RichTextSpanMark.Token -> SpanStyle(color = linkStyle.color)
        is RichTextSpanMark.Custom -> mark.style.getSpanStyle(ViewerSpanConfig).merge(mark.style.getSpanStyle(style))
        else -> null
    }
    // Where marks disagree the last one in the document counts, as in the editor.
    val order = HashMap<RichTextSpanMark, Int>()
    outside.forEachIndexed { index, mark -> order[mark] = index }
    forEachSegment(marks) { start, end, marksHere ->
        val active = marksHere.sortedBy { order[it] }
        val base = active.fold(SpanStyle()) { merged, mark -> merged.customMerge(baseStyleOf(mark)) }
        val spanStyle = base.customMerge(with(RichTextDocumentDecoder) { active.mergedSpanStyle() }).drawable(fontSize)
        if (spanStyle != SpanStyle()) builder.addStyle(spanStyle, offsets[start], offsets[end])
    }
    return ViewerTextContent(builder.toAnnotatedString(), codeRanges.merged(), customStyles, imageRanges, slotRanges)
}

/**
 * This mark without its share of each of [replaced] that it does not cover all of, or null when nothing
 * is left. What draws the replaced part gets the marks that cover it, and the text around it keeps its own.
 */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextSpanMark.cutAt(replaced: List<RichTextSpanMark>): RichTextSpanMark? {
    fun partAt(offset: Int): IntRange? =
        replaced.binarySearch { if (it.range.last < offset) -1 else if (it.range.first > offset) 1 else 0 }
            .takeIf { it >= 0 }?.let { replaced[it].range }
    val first = partAt(range.first)?.takeIf { it.first < range.first }?.let { it.last + 1 } ?: range.first
    val last = partAt(range.last)?.takeIf { it.last > range.last }?.let { it.first - 1 } ?: range.last
    return if (first > last) null else if (first == range.first && last == range.last) this else withRange(first..last)
}

/** These marks in text order, without the ones that start where [max] others already are. */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichTextSpanMark>.atMostAtOnce(max: Int): List<RichTextSpanMark> {
    val openEnds = mutableListOf<Int>()
    return distinct().sortedBy { it.range.first }.filter { mark ->
        openEnds.removeAll { it < mark.range.first }
        (openEnds.size < max).also { if (it) openEnds += mark.range.last }
    }
}

/** These ranges with the ones that overlap or touch joined, so nothing is drawn twice. */
private fun List<TextRange>.merged(): List<TextRange> {
    val result = mutableListOf<TextRange>()
    sortedBy { it.min }.forEach { range ->
        val last = result.lastOrNull()
        if (last != null && range.min <= last.max) {
            result[result.lastIndex] = TextRange(last.min, maxOf(last.max, range.max))
        } else {
            result += range
        }
    }
    return result
}

/** Calls [action] for each piece of text between two mark edges, with the marks over it. */
@OptIn(ExperimentalRichTextApi::class)
private inline fun forEachSegment(
    spans: List<RichTextSpanMark>,
    action: (start: Int, end: Int, marks: List<RichTextSpanMark>) -> Unit,
) {
    val byStart = spans.sortedBy { it.range.first }
    val byEnd = spans.sortedBy { it.range.last }
    val active = LinkedHashSet<RichTextSpanMark>()
    var nextStart = 0
    var nextEnd = 0
    var position = 0
    while (nextEnd < byEnd.size) {
        val startEdge = byStart.getOrNull(nextStart)?.range?.first ?: Int.MAX_VALUE
        val edge = minOf(startEdge, byEnd[nextEnd].range.last + 1)
        if (edge > position && active.isNotEmpty()) action(position, edge, active.toList())
        position = edge
        while (nextEnd < byEnd.size && byEnd[nextEnd].range.last + 1 == edge) active.remove(byEnd[nextEnd++])
        while (nextStart < byStart.size && byStart[nextStart].range.first == edge) active += byStart[nextStart++]
    }
}

private val UnsafeSchemes = listOf("javascript:", "vbscript:", "data:")

/**
 * Whether a tap may hand [url] to the system. A document can come from anyone, and in a browser
 * these addresses run as code of the page that opens them. Browsers skip spaces and control
 * characters in front of and inside the scheme, so they are skipped here too.
 */
internal fun canOpenLink(url: String): Boolean {
    val start = StringBuilder()
    for (char in url) {
        if (char <= ' ') continue
        start.append(char.lowercaseChar())
        if (start.length == 12) break
    }
    return UnsafeSchemes.none { start.startsWith(it) }
}

/** Opens [url], and does nothing when the system has no way to. */
internal fun UriHandler.openLink(url: String) {
    try {
        openUri(url)
    } catch (e: Exception) {
        e.printStackTrace()
    }
}
