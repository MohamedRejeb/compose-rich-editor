package com.mohamedrejeb.richeditor.bench

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState

/** What one text layout costs with different ways to say the same styles. Runs on every platform. */
@OptIn(ExperimentalRichTextApi::class)
internal object LayoutCost {
    private val Empty = SpanStyle()

    /** The text with the ranges the editor hands to the text field today. */
    fun today(state: RichTextState): AnnotatedString {
        val a = state.annotatedString
        return AnnotatedString(a.text, a.spanStyles + state.renderedCodeBlocks.flatMap { it.styles } + a.paragraphStyles)
    }

    fun withoutEmpty(a: AnnotatedString) =
        AnnotatedString(a.text, a.spanStyles.filter { it.start < it.end && it.item != Empty } + a.paragraphStyles)

    /** One range per run of text with the same style, none where there is no style. */
    fun flat(a: AnnotatedString): AnnotatedString {
        val spans = a.spanStyles.filter { it.start < it.end && it.item != Empty }
        val cuts = (spans.flatMap { listOf(it.start, it.end) }).distinct().sorted()
        val starts = spans.withIndex().sortedBy { it.value.start }
        var next = 0; val open = mutableListOf<IndexedValue<AnnotatedString.Range<SpanStyle>>>()
        val out = mutableListOf<AnnotatedString.Range<SpanStyle>>()
        cuts.zipWithNext { s, e ->
            open.removeAll { it.value.end <= s }
            while (next < starts.size && starts[next].value.start <= s) open += starts[next++]
            if (open.isNotEmpty()) {
                val style = open.sortedBy { it.index }.fold(SpanStyle()) { acc, r -> acc.merge(r.value.item) }
                val last = out.lastOrNull()
                if (last != null && last.end == s && last.item == style) out[out.lastIndex] = AnnotatedString.Range(style, last.start, e)
                else out += AnnotatedString.Range(style, s, e)
            }
        }
        return AnnotatedString(a.text, out + a.paragraphStyles)
    }

    /** Neighbours with the same paragraph style as one paragraph with line breaks. */
    fun joined(a: AnnotatedString): AnnotatedString {
        val text = StringBuilder(a.text); val out = mutableListOf<AnnotatedString.Range<ParagraphStyle>>()
        a.paragraphStyles.forEach { r ->
            val last = out.lastOrNull()
            if (last != null && last.item == r.item && last.end == r.start && r.start < r.end) { text[r.start - 1] = '\n'; out[out.lastIndex] = AnnotatedString.Range(r.item, last.start, r.end) } else out += r
        }
        return AnnotatedString(text.toString(), a.spanStyles + out)
    }

    fun measure(measurer: TextMeasurer, text: AnnotatedString, rounds: Int): Long {
        val style = TextStyle.Default
        val times = (0 until rounds).map { i ->
            // Another text each time, as after a key.
            val other = AnnotatedString(text.text.replaceRange(text.length / 2, text.length / 2 + 1, ('a' + i % 26).toString()), text.spanStyles + text.paragraphStyles)
            val s = System.nanoTime(); measurer.measure(other, style, constraints = Constraints(maxWidth = 1080)); System.nanoTime() - s
        }
        return times.sorted()[times.size / 2]
    }

    fun run(measurer: TextMeasurer, sizes: List<Int>, rounds: Int, log: (String) -> Unit) = sizes.forEach { size ->
        val state = RichTextState().setMarkdown(benchMarkdown(size))
        val now = today(state); val clean = withoutEmpty(now); val flat = flat(now)
        val bare = AnnotatedString(now.text)
        fun p(name: String, t: AnnotatedString) = "$name[${t.spanStyles.size}+${t.paragraphStyles.size}]=${"%.1f".format(measure(measurer, t, rounds) / 1e6)}"
        log("LAYOUT $size chars=${now.length} ${p("today", now)} ${p("noEmpty", clean)} ${p("flat", flat)} ${p("joined", joined(clean))} ${p("onlyParagraphs", AnnotatedString(now.text, now.paragraphStyles))} ${p("bare", bare)}")
        val counts = now.spanStyles.groupingBy { if (it.start >= it.end) "collapsed" else if (it.item == Empty) "empty" else "real" }.eachCount()
        log("   spans $counts distinctParagraphStyles=${now.paragraphStyles.map { it.item }.distinct().size}")
    }
}
