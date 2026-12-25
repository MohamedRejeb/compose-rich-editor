package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.em
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import kotlin.math.abs

/**
 * PROTOTYPE. Which part of a long document the text field lays out.
 *
 * The paragraphs that are far from the screen are given to the text field as one character on a line that is as
 * high as they are, so its layout, scrolling and caret stay as they are, and a key costs the same in a short and
 * in a long document. The buffer of the text field still has the whole text: only what it shows is shortened.
 */
internal class LayoutWindow(private val state: RichTextState) {

    /**
     * The paragraphs around the screen. It is derived from the scroll position, so a scroll and the layout it needs
     * come in the same frame. It changes once for each page, and always has a page more on both sides.
     */
    val near: IntRange by derivedStateOf {
        revision
        val shown = visible ?: return@derivedStateOf 0..InitialParagraphs
        // A page around the editor changes this height by a pixel at a time.
        val page = (shown.last - shown.first) / PageStep * PageStep + PageStep
        val first = (state.scrollState.value + shown.first) / page
        state.paragraphsBetween(this, (first - 1f) * page, (first + 3f) * page)
    }

    /** The pages around the caret at an offset, for a key that moves it by a page. */
    var aroundCaret: Pair<Int, IntRange>? by mutableStateOf(null)

    /** Changes when heights are known better, so that what stands for the far paragraphs is laid out again. */
    private var revision by mutableIntStateOf(0)

    /** The part of the text on the screen, from the top of the text. A page around the editor can cut it too. */
    var visible: IntRange? by mutableStateOf(null)

    /** How the last layout was made. All heights are measured in the same way. */
    var environment: LayoutEnvironment? by mutableStateOf(null)

    /** Set when a height was not as guessed although nobody typed: the text field may scroll to the caret then. */
    var hold: ScrollHold? by mutableStateOf(null)

    /** The text and the selection of the last layout. */
    var laidOut: Pair<AnnotatedString, TextRange>? = null

    /** Height of one em of the editor, and how wide its text is, for the heights of what was never laid out. */
    var emPx: Float = 0f
    var widthPx: Int = 0

    /** What the last transformation left out. */
    var map: OffsetMap = OffsetMap.None
        private set

    /** Where the last press was. */
    var dragStart: DragStart? = null

    /** The paragraphs left out, as runs of indices, for the ranges of the text and the selection. */
    fun hide(ranges: List<AnnotatedString.Range<ParagraphStyle>>, selection: TextRange): List<IntRange> {
        revision
        val near = near
        val aroundCaret = aroundCaret?.takeIf { it.first == selection.end }?.second ?: IntRange.EMPTY
        if (ranges.size < MinParagraphs || emPx == 0f) return emptyList()
        val keep = listOf(
            0..0, ranges.lastIndex - 1..ranges.lastIndex, near, aroundCaret,
            ranges.indexAt(selection.min).let { it - 2..it + 2 },
            ranges.indexAt(selection.max).let { it - 2..it + 2 },
        ).filterNot { it.isEmpty() }.sortedBy { it.first }
        val hidden = mutableListOf<IntRange>()
        var next = 0
        keep.forEach { kept ->
            // After a long deletion, what was near is past the end.
            val end = minOf(kept.first, ranges.size)
            if (end - next >= MinRun) hidden += next until end
            next = maxOf(next, kept.last + 1)
        }
        return hidden
    }

    fun remember(hidden: List<TextRange>, modelLength: Int) {
        map = if (hidden.isEmpty()) OffsetMap.None else OffsetMap(hidden, modelLength)
    }

    fun heightOf(paragraph: RichParagraph?, length: Int): Float {
        if (paragraph != null && !paragraph.laidOutHeight.isNaN()) return paragraph.laidOutHeight
        // About two characters to an em, in lines of 1.2 em.
        val lines = if (widthPx == 0) 1 else 1 + (length * emPx / 2 / widthPx).toInt()
        return lines * emPx * 1.2f
    }

    fun onHeightsMeasured() {
        revision++
    }

    fun styleOf(height: Float): ParagraphStyle = ParagraphStyle(
        // Line heights are rounded up, and so is what the conversion to em adds.
        lineHeight = ((height - maxOf(0.02f, height * 3e-7f)) / emPx).em,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None),
    )

    companion object {
        /** For the benchmark, and to turn it off. */
        var isEnabled: Boolean = false
        private const val PageStep = 256
        private const val InitialParagraphs = 40
        private const val MinParagraphs = 100
        private const val MinRun = 8
        const val Anchor: String = "\u200B"
    }
}

/** Where an offset of the document is in the shortened text. Each of [hidden] is one character there. */
internal class OffsetMap(val hidden: List<TextRange>, val modelLength: Int) {
    val layoutLength: Int = modelLength - hidden.sumOf { it.length - 1 }

    fun toLayout(offset: Int): Int {
        var shift = 0
        for (range in hidden) {
            if (offset < range.min) break
            if (offset < range.max) return range.min - shift
            shift += range.length - 1
        }
        return offset - shift
    }

    /** The offset in the document, for an [offset] of the shortened text. The two sides of a left out part stay apart. */
    fun toDocument(offset: Int): Int {
        var shift = 0
        for (range in hidden) {
            if (offset <= range.min - shift) break
            shift += range.length - 1
        }
        return offset + shift
    }

    fun isHidden(range: TextRange): Boolean = hidden.any { range.min >= it.min && range.max <= it.max }

    fun toLayout(range: TextRange): TextRange = TextRange(toLayout(range.min), toLayout(range.max))

    companion object {
        val None = OffsetMap(emptyList(), 0)
    }
}

/** The paragraph at [offset] of these ranges, which are in the order of the text. */
internal fun List<AnnotatedString.Range<ParagraphStyle>>.indexAt(offset: Int): Int {
    val index = binarySearch { if (it.end <= offset) -1 else 1 }.inv()
    return index.coerceAtMost(lastIndex)
}

/** Whether this is the layout of the model text, whole or shortened by [map]. */
internal fun TextLayoutResult.isFor(map: OffsetMap, modelLength: Int): Boolean =
    if (map.hidden.isEmpty()) isForModelText(modelLength)
    else map.modelLength == modelLength && isForModelText(map.layoutLength)

/**
 * Writes down how high the paragraphs in [layout] are. Where a height above the screen was a guess, the text is
 * scrolled by the difference. The text field is not placed yet, so nothing on the screen moves.
 */
internal fun RichTextState.rememberHeights(layout: TextLayoutResult, window: LayoutWindow) {
    val annotated = annotatedString
    val ranges = annotated.paragraphStyles
    if (ranges.size != richParagraphList.size) return
    val map = window.map
    val top = scrollState.value + (window.visible?.first ?: 0)
    var y = 0f
    var moved = 0f
    var wasGuessed = false
    ranges.forEachIndexed { index, range ->
        val paragraph = richParagraphList[index]
        val before = window.heightOf(paragraph, range.end - range.start)
        y += before
        if (map.isHidden(TextRange(range.start, range.end)) || range.start == range.end) return@forEachIndexed
        val first = layout.getLineForOffset(map.toLayout(range.start))
        val last = layout.getLineForOffset(map.toLayout(range.end - 1))
        // The bottom of a line is rounded on some platforms, the top of the next paragraph is not.
        val bottom = if (last + 1 < layout.lineCount) layout.getLineTop(last + 1) else layout.multiParagraph.height
        val height = bottom - layout.getLineTop(first)
        if (paragraph.laidOutHeight.isNaN() && height != before) {
            wasGuessed = true
            if (y <= top) moved += height - before
        }
        // Lines are on whole pixels, so a height that was measured is the better one of two that are as good as equal.
        if (!isSameHeight(paragraph.laidOutHeight, height)) paragraph.laidOutHeight = height
    }
    val now = annotated to selection
    if (wasGuessed && map.hidden.isNotEmpty() && window.laidOut == now) {
        scrollState.dispatchRawDelta(moved)
        window.hold = ScrollHold(scrollState.value, now)
    }
    window.laidOut = now
}

internal fun isSameHeight(a: Float, b: Float): Boolean = abs(a - b) <= 1.01f

/** The paragraphs between [top] and [bottom] of the text, by the heights known so far. */
internal fun RichTextState.paragraphsBetween(window: LayoutWindow, top: Float, bottom: Float): IntRange {
    val ranges = annotatedString.paragraphStyles
    var y = 0f
    var first = -1
    richParagraphList.forEachIndexed { index, paragraph ->
        y += window.heightOf(paragraph, ranges.getOrNull(index)?.let { it.end - it.start } ?: 0)
        if (first < 0 && y > top) first = index
        if (y >= bottom) return first.coerceAtLeast(0)..index
    }
    return (if (first < 0) richParagraphList.lastIndex else first).coerceAtLeast(0)..richParagraphList.lastIndex.coerceAtLeast(0)
}

/** Lays out the pages around the caret, for a key that moves the caret by a page. It can be far from the screen. */
internal fun RichTextState.showPagesAroundCaret() {
    val window = textLayoutOwner?.window ?: return
    val page = scrollState.viewportSize
    val layout = documentLayout(annotatedString.length) ?: return
    val caret = layout.getCursorRect(selection.end).top
    window.aroundCaret = selection.end to paragraphsBetween(window, caret - page * 2.5f, caret + page * 2.5f)
}

internal fun RichTextState.topOf(window: LayoutWindow, paragraph: Int): Float {
    val ranges = annotatedString.paragraphStyles
    var y = 0f
    for (index in 0 until minOf(paragraph, richParagraphList.size))
        y += window.heightOf(richParagraphList[index], ranges.getOrNull(index)?.let { it.end - it.start } ?: 0)
    return y
}

/** What the height of a paragraph depends on, besides its text and styles. */
internal data class LayoutEnvironment(
    val width: Int,
    val style: TextStyle,
    val density: Density,
    val direction: LayoutDirection,
    val fonts: FontFamily.Resolver,
)

internal class ScrollHold(val scroll: Int, val laidOut: Pair<AnnotatedString, TextRange>)
