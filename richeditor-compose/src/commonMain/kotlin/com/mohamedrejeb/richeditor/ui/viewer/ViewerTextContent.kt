package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import com.mohamedrejeb.richeditor.utils.customMerge

/** More marks than this over one character are not from an editor. The ones that start last are left out. */
private const val MaxMarksAtOnce = 100

internal val MonospaceSpanStyle = SpanStyle(fontFamily = FontFamily.Monospace)

/** The settings an app-defined [RichSpanStyle] reads its style from. The viewer has no state to take them from. */
internal val ViewerSpanConfig = RichTextConfig(updateText = {})

internal fun inlineImageId(index: Int): String = "richeditor-viewer-image-$index"

/**
 * The text of a block with its marks applied.
 *
 * @property codeRanges where the background of inline code is drawn.
 * @property customStyles the app-defined styles, which can draw behind their text.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class ViewerTextContent(
    val text: AnnotatedString,
    val codeRanges: List<TextRange>,
    val customStyles: List<Pair<RichSpanStyle, TextRange>>,
)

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
 * content when [isImageLoaded] says so and its description when not.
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
    images.forEachIndexed { index, image ->
        appendTextUntil(image.range.first)
        for (offset in image.range) offsets[offset] = builder.length
        position = image.range.last + 1
        if (isImageLoaded(index)) builder.appendInlineContent(inlineImageId(index), text.substring(image.range))
        else builder.append(image.description.orEmpty())
    }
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
    spans.forEach { mark ->
        val range = rangeOf(mark)
        if (range.collapsed) return@forEach
        when (mark) {
            is RichTextSpanMark.CodeSpan -> codeRanges += range
            is RichTextSpanMark.Custom -> customStyles += mark.style to range
            is RichTextSpanMark.Link -> if (canOpenLink(mark.url)) {
                val link = LinkAnnotation.Url(mark.url, linkStyles) { uriHandler.openLink(mark.url) }
                builder.addLink(link, range.min, range.max)
            }
            else -> Unit
        }
    }

    fun baseStyleOf(mark: RichTextSpanMark): SpanStyle? = when (mark) {
        is RichTextSpanMark.CodeSpan -> MonospaceSpanStyle.merge(style.inlineCode.textStyle)
        is RichTextSpanMark.Math -> MonospaceSpanStyle
        is RichTextSpanMark.Link -> linkStyle.takeIf { canOpenLink(mark.url) }
        is RichTextSpanMark.Token -> SpanStyle(color = linkStyle.color)
        is RichTextSpanMark.Custom -> mark.style.getSpanStyle(ViewerSpanConfig)
        else -> null
    }
    forEachSegment(spans) { start, end, marks ->
        val base = marks.fold(SpanStyle()) { merged, mark -> merged.customMerge(baseStyleOf(mark)) }
        val spanStyle = base.customMerge(with(RichTextDocumentDecoder) { marks.mergedSpanStyle() }).drawable()
        if (spanStyle != SpanStyle()) builder.addStyle(spanStyle, offsets[start], offsets[end])
    }
    return ViewerTextContent(builder.toAnnotatedString(), codeRanges, customStyles)
}

/** Calls [action] for each piece of text between two mark edges, with the marks over it. */
@OptIn(ExperimentalRichTextApi::class)
private inline fun forEachSegment(
    spans: List<RichTextSpanMark>,
    action: (start: Int, end: Int, marks: List<RichTextSpanMark>) -> Unit,
) {
    val byStart = spans.sortedBy { it.range.first }
    val byEnd = spans.sortedBy { it.range.last }
    val active = LinkedHashSet<IdentityMark>()
    var nextStart = 0
    var nextEnd = 0
    var position = 0
    while (nextEnd < byEnd.size) {
        val startEdge = byStart.getOrNull(nextStart)?.range?.first ?: Int.MAX_VALUE
        val edge = minOf(startEdge, byEnd[nextEnd].range.last + 1)
        if (edge > position && active.isNotEmpty()) action(position, edge, active.map { it.mark })
        position = edge
        while (nextEnd < byEnd.size && byEnd[nextEnd].range.last + 1 == edge) active.remove(IdentityMark(byEnd[nextEnd++]))
        while (nextStart < byStart.size && byStart[nextStart].range.first == edge) {
            val mark = IdentityMark(byStart[nextStart++])
            if (active.size < MaxMarksAtOnce) active += mark
        }
    }
}

/** Two equal marks are the same formatting, so they count as one. */
@OptIn(ExperimentalRichTextApi::class)
private data class IdentityMark(val mark: RichTextSpanMark)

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
