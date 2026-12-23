package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextSpanMark

/**
 * The text of a formula between two dollar signs, as the editor shows it. Each formula has an instance of its own, so that
 * two of them next to each other stay two.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class FormulaSource : RichSpanStyle {
    override fun getSpanStyle(config: RichTextConfig): SpanStyle =
        SpanStyle(fontFamily = config.codeBlockTextStyle.fontFamily ?: FontFamily.Monospace)

    override val acceptsNewTextAtEdges: Boolean get() = false
}

internal const val FormulaDelimiter: Char = '$'

/** The LaTeX in this source of a formula, or null when it is none any more. */
internal fun String.latexOfSource(): String? =
    if (length > 2 && first() == FormulaDelimiter && last() == FormulaDelimiter) substring(1, lastIndex).takeIf { it.isNotBlank() }
    else null

/** The text of this span with that of the spans in it, which are there when a part of a formula has a style. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichSpan.sourceText(): String = if (children.isEmpty()) text else text + children.joinToString("") { it.sourceText() }

/** This block with each formula in its text as the editor shows it: the source between dollar signs. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextBlock.withFormulaSources(): RichTextBlock {
    if (spans.none { it is RichTextSpanMark.Math }) return this
    val formulas = mutableListOf<IntRange>()
    // Code, an image and a token win over a formula.
    val others = BooleanArray(text.length)
    spans.forEach { mark ->
        if (mark is RichTextSpanMark.CodeSpan || mark is RichTextSpanMark.Image || mark is RichTextSpanMark.Token)
            mark.range.forEach { if (it in others.indices) others[it] = true }
    }
    spans.filterIsInstance<RichTextSpanMark.Math>().sortedBy { it.range.first }.forEach { mark ->
        val range = mark.range
        if (range.isEmpty() || range.first <= (formulas.lastOrNull()?.last ?: -1)) return@forEach
        if (range.any { others[it] } || range.all { text[it].isWhitespace() }) return@forEach
        formulas += range
    }
    // Where a mark that starts or ends at each character does so in the new text.
    val starts = IntArray(text.length)
    val ends = IntArray(text.length)
    val source = StringBuilder()
    var next = 0
    text.forEachIndexed { index, char ->
        val formula = formulas.getOrNull(next)
        starts[index] = source.length
        if (index == formula?.first) source.append(FormulaDelimiter)
        source.append(char)
        if (index == formula?.last) {
            source.append(FormulaDelimiter)
            next++
        }
        ends[index] = source.length - 1
    }
    fun IntRange.moved(): IntRange = if (isEmpty()) this else starts[first]..ends[last]
    return copy(
        text = source.toString(),
        spans = spans.filter { it !is RichTextSpanMark.Math }.map { it.withRange(it.range.moved()) } +
            formulas.map { RichTextSpanMark.Custom(it.moved(), FormulaSource()) },
    )
}

/** This block with a formula in place of each source of one. A source that lost one of its dollar signs is text. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextBlock.withFormulas(): RichTextBlock {
    val sources = spans.filter { it is RichTextSpanMark.Custom && it.style is FormulaSource }
    if (sources.isEmpty()) return this
    val kept = BooleanArray(text.length) { true }
    val formulas = mutableListOf<RichTextSpanMark>()
    var end = -1
    sources.sortedBy { it.range.first }.forEach { mark ->
        // A dollar sign that was deleted and typed again is right beside the span.
        val range = listOf(mark.range, mark.range.first..mark.range.last + 1, mark.range.first - 1..mark.range.last)
            .firstOrNull { it.first > end && it.last < text.length && text.substring(it).latexOfSource() != null }
            ?: return@forEach
        end = range.last
        kept[range.first] = false
        kept[range.last] = false
        formulas += RichTextSpanMark.Math(range.first + 1..range.last - 1)
    }
    return copy(spans = spans - sources.toSet() + formulas).withCharacters(kept)
}

/** The text without the characters that are not [kept], and the marks on what is left of theirs. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextBlock.withCharacters(kept: BooleanArray): RichTextBlock {
    // The number of kept characters before each index, so the new index of the first one at or after it.
    val keptBefore = IntArray(text.length + 1)
    for (i in text.indices) keptBefore[i + 1] = keptBefore[i] + if (kept[i]) 1 else 0
    return copy(
        text = text.filterIndexed { index, _ -> kept[index] },
        spans = spans.mapNotNull { mark ->
            val first = keptBefore[mark.range.first]
            val end = keptBefore[mark.range.last + 1]
            if (first < end) mark.withRange(first until end) else null
        },
    )
}
