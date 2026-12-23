package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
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

/** The formula that this span is, or is a part of. A styled part has the style of the formula too, so the outermost counts. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichSpan.formula(): RichSpan? {
    var formula: RichSpan? = null
    var span: RichSpan? = this
    while (span != null) {
        if (span.richSpanStyle is FormulaSource) formula = span
        span = span.parent
    }
    return formula
}

/** A formula as it is in a paragraph: in [spans] next to each other when only a part of it has a style. */
@OptIn(ExperimentalRichTextApi::class)
internal class FormulaSpans(val spans: List<RichSpan>) {
    val start: Int get() = spans.first().textRange.min
    val text: String = spans.joinToString("") { it.sourceText() }
    val isClosed: Boolean get() = text.length > 1 && text.last() == FormulaDelimiter
}

/** Whether this can be the last span of a formula without its closing dollar sign. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichSpan.isOpenFormula(): Boolean =
    richSpanStyle is FormulaSource && sourceText().let { it.length < 2 || it.last() != FormulaDelimiter }

/** All of the formula that this span is a part of. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichSpan.formulaSpans(): FormulaSpans? {
    val formula = formula() ?: return null
    val spans = mutableListOf<RichSpan>()
    fun visit(span: RichSpan) {
        if (span.richSpanStyle === formula.richSpanStyle) spans += span
        else if (span.richSpanStyle !is FormulaSource) span.children.fastForEach(::visit)
    }
    paragraph.children.fastForEach(::visit)
    return FormulaSpans(spans)
}

/** This block with each formula in its text as the editor shows it: the source between dollar signs. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextBlock.withFormulaSources(): RichTextBlock {
    if (spans.none { it is RichTextSpanMark.Math }) return this
    if (type is RichTextBlockType.CodeBlock) return copy(spans = spans.filter { it !is RichTextSpanMark.Math })
    val formulas = mutableListOf<IntRange>()
    // Code, an image and a token win over a formula. How many of these marks start at each character, less those that ended.
    val changes = IntArray(text.length + 1)
    spans.forEach { mark ->
        val isOther = mark is RichTextSpanMark.CodeSpan || mark is RichTextSpanMark.Image || mark is RichTextSpanMark.Token
        if (isOther && !mark.range.isEmpty()) {
            changes[mark.range.first]++
            changes[mark.range.last + 1]--
        }
    }
    // How many characters before each index are in such a mark, and how many are not whitespace. Any number of marks can cover the same text.
    val others = IntArray(text.length + 1)
    val visible = IntArray(text.length + 1)
    var open = 0
    text.forEachIndexed { index, char ->
        open += changes[index]
        others[index + 1] = others[index] + if (open > 0) 1 else 0
        visible[index + 1] = visible[index] + if (char.isWhitespace()) 0 else 1
    }
    spans.filterIsInstance<RichTextSpanMark.Math>().sortedBy { it.range.first }.forEach { mark ->
        val range = mark.range
        if (range.isEmpty() || range.first <= (formulas.lastOrNull()?.last ?: -1)) return@forEach
        val end = range.last + 1
        if (others[end] > others[range.first] || visible[end] == visible[range.first]) return@forEach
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
        // The formulas are in order, so this one is around the character when it has started. It is on one line.
        source.append(if (formula != null && index in formula && (char == '\n' || char == '\r')) ' ' else char)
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
    // A line that was joined onto code is code.
    if (type is RichTextBlockType.CodeBlock) return copy(spans = spans - sources.toSet())
    val kept = BooleanArray(text.length) { true }
    val taken = BooleanArray(text.length)
    val formulas = mutableListOf<RichTextSpanMark>()
    fun add(range: IntRange): Boolean {
        if (text.substring(range).latexOfSource() == null) return false
        kept[range.first] = false
        kept[range.last] = false
        formulas += RichTextSpanMark.Math(range.first + 1..range.last - 1)
        return true
    }
    sources.forEach { mark -> mark.range.forEach { taken[it] = true } }
    sources.sortedBy { it.range.first }.forEach { mark ->
        val range = mark.range
        if (add(range)) return@forEach
        // A dollar sign that was deleted and typed again is right beside the span.
        val besides = listOf(range.last + 1 to range.first..range.last + 1, range.first - 1 to range.first - 1..range.last)
        val (beside, _) = besides.firstOrNull { (index, whole) -> taken.getOrNull(index) == false && add(whole) } ?: return@forEach
        taken[beside] = true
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
