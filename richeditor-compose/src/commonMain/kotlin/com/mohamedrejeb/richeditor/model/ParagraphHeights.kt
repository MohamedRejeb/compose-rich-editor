package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Constraints
import com.mohamedrejeb.richeditor.paragraph.forWrappedCodeLine
import com.mohamedrejeb.richeditor.utils.NoStyle
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * PROTOTYPE. The heights of the paragraphs that are not laid out, see [LayoutWindow]. They are measured one by one, a
 * few in each frame, so that the text is as high as if all of it was laid out and does not move while it scrolls.
 */
internal class ParagraphHeights(private val state: RichTextState, private val source: TextLayoutSource, private val window: LayoutWindow) {

    private class Measured(val height: Float, val wraps: Boolean)

    private var known = HashMap<AnnotatedString, Measured>()
    private var knownFor: LayoutEnvironment? = null

    suspend fun measureAll(environment: LayoutEnvironment) {
        if (knownFor != environment) known = HashMap()
        knownFor = environment
        val text = state.annotatedString
        val paragraphs = state.paragraphsAsDrawn(text) ?: return
        val measurer = TextMeasurer(environment.fonts, environment.density, environment.direction, cacheSize = 0)
        val codeLines = state.renderedCodeBlocks.flatMap { it.edgeLines }
        val codeStarts = codeLines.mapTo(HashSet()) { it.start }
        val used = HashMap<AnnotatedString, Measured>()

        var started = TimeSource.Monotonic.markNow()
        val measured = paragraphs.mapIndexed { index, paragraph ->
            used.getOrPut(paragraph) {
                known[paragraph] ?: run {
                    if (started.elapsedNow() > TimePerFrame) {
                        withFrameNanos { }
                        started = TimeSource.Monotonic.markNow()
                    }
                    measurer.measure(paragraph, environment, text.paragraphStyles[index].start in codeStarts).also { known[paragraph] = it }
                }
            }
        }
        known = used
        if (state.annotatedString !== text || state.richParagraphList.size != measured.size) return
        apply(text, measured, codeLines)
    }

    private fun apply(text: AnnotatedString, measured: List<Measured>, codeLines: List<TextRange>) {
        val top = state.scrollState.value + (window.visible?.first ?: 0)
        val first = state.paragraphsBetween(window, top.toFloat(), top.toFloat()).first
        val before = state.topOf(window, first)
        var changed = false
        measured.forEachIndexed { index, new ->
            val range = text.paragraphStyles[index]
            if (range.start == range.end) return@forEachIndexed
            val paragraph = state.richParagraphList[index]
            // What is laid out is known, also with a font of the caret that the text does not have yet.
            val isLaidOut = !window.map.isHidden(TextRange(range.start, range.end))
            if (isLaidOut && !paragraph.laidOutHeight.isNaN() && !isSameHeight(paragraph.laidOutHeight, new.height)) return@forEachIndexed
            if (paragraph.laidOutHeight != new.height) {
                paragraph.laidOutHeight = new.height
                changed = true
            }
        }
        if (codeLines.isNotEmpty()) {
            val indexOf = text.paragraphStyles.indices.associateBy { text.paragraphStyles[it].start }
            source.onCodeLinesLaidOut(text.text, codeLines, codeLines.map { line -> indexOf[line.start]?.let { measured[it].wraps } == true })
        }
        if (!changed) return
        window.onHeightsMeasured()
        state.scrollState.dispatchRawDelta(state.topOf(window, first) - before)
        window.laidOut?.let { window.hold = ScrollHold(state.scrollState.value, it) }
    }

    private fun TextMeasurer.measure(text: AnnotatedString, environment: LayoutEnvironment, isCodeEdge: Boolean): Measured {
        fun layout(text: AnnotatedString) = measure(text, environment.style, constraints = Constraints.fixedWidth(environment.width))
        var layout = layout(text)
        val wraps = isCodeEdge && layout.wrapsOf(listOf(TextRange(0, text.length))).single()
        if (wraps) {
            val paragraph = text.paragraphStyles.single()
            layout = layout(AnnotatedString(text.text, text.spanStyles, listOf(paragraph.copy(item = paragraph.item.forWrappedCodeLine()))))
        }
        return Measured(layout.multiParagraph.height, wraps)
    }

    private companion object {
        val TimePerFrame = 5.milliseconds
    }
}

/** Each paragraph of [text] by itself, with the styles the editor draws it with. */
private fun RichTextState.paragraphsAsDrawn(text: AnnotatedString): List<AnnotatedString>? {
    val ranges = text.paragraphStyles
    if (ranges.size != richParagraphList.size) return null
    val spans = arrayOfNulls<MutableList<AnnotatedString.Range<SpanStyle>>>(ranges.size)
    fun add(span: AnnotatedString.Range<SpanStyle>) {
        if (span.start >= span.end || span.item == NoStyle) return
        var index = ranges.indexAt(span.start)
        while (index < ranges.size && ranges[index].start < span.end) {
            val range = ranges[index]
            val list = spans[index] ?: mutableListOf<AnnotatedString.Range<SpanStyle>>().also { spans[index] = it }
            list += AnnotatedString.Range(
                span.item,
                maxOf(span.start, range.start) - range.start,
                minOf(span.end, range.end) - range.start,
            )
            index++
        }
    }
    text.spanStyles.forEach(::add)
    renderedCodeBlocks.forEach { it.styles.forEach(::add) }
    richParagraphList.toList().forEachIndexed { index, paragraph ->
        val range = ranges[index]
        if (range.end - range.start == 1 && paragraph.isEmpty(ignoreStartRichSpan = false)) {
            paragraph.getStartTextSpanStyle()?.let { add(AnnotatedString.Range(it.fontOnly(), range.start, range.end)) }
        }
    }
    return ranges.mapIndexed { index, range ->
        AnnotatedString(
            text.text.substring(range.start, range.end),
            spans[index].orEmpty(),
            listOf(AnnotatedString.Range<ParagraphStyle>(range.item, 0, range.end - range.start)),
        )
    }
}
