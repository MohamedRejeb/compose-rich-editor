package com.mohamedrejeb.richeditor.bench
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.fromMarkdown
import com.mohamedrejeb.richeditor.model.RichTextState

/** The bigger ways to make the editor faster, only as far as their speed goes. */
@OptIn(ExperimentalRichTextApi::class)
internal object Alternatives {
    private data class Piece(val text: String, val spans: List<AnnotatedString.Range<SpanStyle>>, val style: ParagraphStyle)

    /** A text engine of our own that keeps the layout of each paragraph. */
    fun ownEngine(size: Int) {
        val fonts = createFontFamilyResolver(); val density = Density(2.75f)
        var a = LayoutCost.withoutEmpty(LayoutCost.today(RichTextState().setMarkdown(benchMarkdown(size))))
        var cache = HashMap<Piece, Paragraph>()
        fun layout(): Float {
            val next = HashMap<Piece, Paragraph>(); val spans = a.spanStyles; var from = 0; var height = 0f
            a.paragraphStyles.forEach { p ->
                while (from < spans.size && spans[from].end <= p.start) from++
                val own = mutableListOf<AnnotatedString.Range<SpanStyle>>(); var i = from
                while (i < spans.size && spans[i].start < p.end) { val s = spans[i++]; if (s.end > p.start) own += AnnotatedString.Range(s.item, maxOf(s.start, p.start) - p.start, minOf(s.end, p.end) - p.start) }
                val piece = Piece(a.text.substring(p.start, p.end), own, p.item)
                val done = cache[piece] ?: next[piece] ?: Paragraph(piece.text, TextStyle.Default.merge(piece.style), Constraints(maxWidth = 1080), density, fonts, spanStyles = own)
                next[piece] = done; height += done.height
            }
            cache = next; return height
        }
        val s0 = System.nanoTime(); layout(); val first = System.nanoTime() - s0
        val times = (0..40).map { i ->
            val at = a.text.indexOf("paragraph", a.length / 2) + 3
            val s = System.nanoTime()
            a = AnnotatedString(a.text.replaceRange(at, at + 1, ('a' + i % 26).toString()).let { it }, a.spanStyles + a.paragraphStyles)
            layout(); (System.nanoTime() - s)
        }
        println("OWN ENGINE $size first=${ms(first)} layoutPerKey=${ms(times.median())}")
    }

    /** A text field for each paragraph in a lazy list. */
    fun fieldPerBlock(size: Int) {
        val a = LayoutCost.withoutEmpty(LayoutCost.today(RichTextState().setMarkdown(benchMarkdown(size))))
        val blocks = a.paragraphStyles.map { p -> a.subSequence(p.start, p.end).let { t -> TextFieldState(t.text.trimEnd()) to t } }
        val target = blocks.size / 2 + (0..20).first { blocks[blocks.size / 2 + it].first.text.length > 40 }
        val focus = FocusRequester()
        val s0 = System.nanoTime()
        val b = Bench {
            val list = rememberLazyListState(target)
            LazyColumn(Modifier.fillMaxSize(), list) {
                items(blocks.size) { i ->
                    val (state, text) = blocks[i]
                    BasicTextField(state, Modifier.fillMaxWidth().then(if (i == target) Modifier.focusRequester(focus) else Modifier),
                        outputTransformation = androidx.compose.runtime.remember { OutputTransformation { text.spanStyles.forEach { if (it.end <= length) addStyle(it.item, it.start, it.end) } } })
                }
            }
        }
        b.frame(); val open = System.nanoTime() - s0; b.settle(); focus.requestFocus(); b.settle()
        val before = blocks[target].first.text.length
        val times = (0..40).map { i -> val s = System.nanoTime(); b.type('a' + i % 26); b.frame(); (System.nanoTime() - s).also { b.settle() } }
        check(blocks[target].first.text.length == before + 41) { "not typed" }
        println("FIELD PER BLOCK $size open=${ms(open)} key=${ms(times.median())}")
        b.scene.close()
    }

    /** What loading is made of. The first part needs no state, so it can run in the background. */
    fun loading(size: Int) {
        val md = benchMarkdown(size)
        var read = 0L; var build = 0L; var html = 0L; var all = 0L
        val htmlText = RichTextState().setMarkdown(md).toHtml()
        repeat(7) {
            var s = System.nanoTime(); val d = RichTextDocument.fromMarkdown(md); read = System.nanoTime() - s
            s = System.nanoTime(); RichTextState().setRichTextDocument(d); build = System.nanoTime() - s
            s = System.nanoTime(); RichTextState().setMarkdown(md); all = System.nanoTime() - s
            s = System.nanoTime(); RichTextState().setHtml(htmlText); html = System.nanoTime() - s
        }
        println("LOAD $size setMarkdown=${ms(all)} = read=${ms(read)} (can be in background) + build=${ms(build)}; setHtml=${ms(html)}")
    }

    @JvmStatic fun main(args: Array<String>) {
        listOf(5000, 20000, 100000).forEach { loading(it); ownEngine(it); fieldPerBlock(it) }
    }
}
