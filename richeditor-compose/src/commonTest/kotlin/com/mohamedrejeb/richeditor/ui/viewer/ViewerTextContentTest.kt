package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import androidx.compose.ui.text.style.TextAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class ViewerTextContentTest {

    private val uriHandler = object : UriHandler {
        override fun openUri(uri: String) = Unit
    }

    private fun contentOf(
        text: String,
        vararg spans: RichTextSpanMark,
        isImageLoaded: Boolean = false,
    ) = viewerTextContent(
        text, spans.toList(), RichTextStyle(), uriHandler, imagesOf(spans.toList()), { isImageLoaded },
    )

    private fun ViewerTextContent.styleAt(offset: Int): SpanStyle =
        text.spanStyles.filter { offset >= it.start && offset < it.end }.fold(SpanStyle()) { all, it -> all.merge(it.item) }

    @Test
    fun `decorations add up over a link and a colour on the text wins`() {
        val content = contentOf(
            "abcd",
            RichTextSpanMark.Strikethrough(0..2),
            RichTextSpanMark.TextColor(1..1, 0xFFFF0000),
            RichTextSpanMark.Link(1..3, "https://a.b"),
        )

        assertEquals(TextDecoration.LineThrough, content.styleAt(0).textDecoration)
        assertEquals(
            TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough)),
            content.styleAt(1).textDecoration,
        )
        assertEquals(Color.Red, content.styleAt(1).color)
        assertEquals(TextDecoration.Underline, content.styleAt(3).textDecoration)
        assertEquals(1, content.text.getLinkAnnotations(0, 4).size)
    }

    @Test
    fun `an image without data becomes its description and later marks move`() {
        val spans = arrayOf(
            RichTextSpanMark.Image(1..1, "a.png", description = "logo"),
            RichTextSpanMark.Bold(2..2),
            RichTextSpanMark.CodeSpan(3..3),
        )

        val missing = contentOf("a\uFFFCbc", *spans)
        assertEquals("alogobc", missing.text.text)
        assertEquals(FontWeight.Bold, missing.styleAt(5).fontWeight)
        assertEquals(listOf(TextRange(6, 7)), missing.codeRanges)

        val loaded = contentOf("a\uFFFCbc", *spans, isImageLoaded = true)
        assertEquals("a\uFFFCbc", loaded.text.text)
        assertEquals(FontWeight.Bold, loaded.styleAt(2).fontWeight)
    }

    @Test
    fun `the prefix moves every mark`() {
        val content = viewerTextContent(
            "ab", listOf(RichTextSpanMark.Bold(1..1)), RichTextStyle(), uriHandler,
            prefix = androidx.compose.ui.text.AnnotatedString("1. "),
        )

        assertEquals("1. ab", content.text.text)
        assertEquals(FontWeight.Bold, content.styleAt(4).fontWeight)
        assertEquals(null, content.styleAt(3).fontWeight)
    }

    @Test
    fun `values that cannot be drawn are left out`() {
        val content = contentOf(
            "abcd",
            RichTextSpanMark.FontSize(0..0, 1e9f.sp),
            RichTextSpanMark.FontSize(1..1, 1e9f.em),
            RichTextSpanMark.BaselineShift(2..2, Float.NaN),
            RichTextSpanMark.Shadow(3..3, 0, Float.POSITIVE_INFINITY, 0f, -1f),
        )

        assertTrue(content.text.spanStyles.isEmpty(), content.text.spanStyles.toString())
    }

    @Test
    fun `many marks over the same text finish`() {
        val marks = Array<RichTextSpanMark>(20_000) { RichTextSpanMark.TextColor(it..39_999 - it, it.toLong()) }

        assertEquals(40_000, contentOf("a".repeat(40_000), *marks).text.length)
    }

    @Test
    fun `a relative size is limited by the size it comes to`() {
        val spans = listOf(RichTextSpanMark.FontSize(0..0, 6.em), RichTextSpanMark.FontSize(1..1, 15.em))
        fun sizes(fontSize: Float) =
            viewerTextContent("ab", spans, RichTextStyle(), uriHandler, fontSize = fontSize).let { c -> (0..1).map { c.styleAt(it).fontSize } }

        assertEquals(listOf(6.em, TextUnit.Unspecified), sizes(14f))
        assertEquals(listOf(TextUnit.Unspecified, TextUnit.Unspecified), sizes(40f))
    }

    @Test
    fun `the last mark counts where two disagree`() {
        val content = contentOf(
            "abcd",
            RichTextSpanMark.TextColor(1..2, 0xFFFF0000),
            RichTextSpanMark.TextColor(0..3, 0xFF0000FF),
        )

        assertEquals(Color.Blue, content.styleAt(1).color)
    }

    @Test
    fun `overlapping code is drawn once and stacked links and styles have a limit`() {
        val code = Array<RichTextSpanMark>(2_000) { RichTextSpanMark.CodeSpan(it..it + 5_000) }
        val links = Array<RichTextSpanMark>(2_000) { RichTextSpanMark.Link(0..9_999, "https://$it") }

        assertEquals(1, contentOf("a".repeat(10_000), *code).codeRanges.size)
        assertEquals(100, contentOf("a".repeat(10_000), *links).text.getLinkAnnotations(0, 10_000).size)
    }

    @Test
    fun `links that run as code are not links`() {
        listOf("javascript:alert(1)", " JavaScript:alert(1)", "java\nscript:alert(1)", "\u0001vbscript:x", "data:text/html,x")
            .forEach { assertFalse(canOpenLink(it), it) }
        listOf("https://a.b", "mailto:a@b.c", "/docs", "#top", "myapp://open", "javascripts.com", "")
            .forEach { assertTrue(canOpenLink(it), it) }
        assertTrue(contentOf("ab", RichTextSpanMark.Link(0..1, "javascript:x")).text.getLinkAnnotations(0, 2).isEmpty())
    }

    @Test
    fun `a link that cannot be opened does not throw`() {
        val throwing = object : UriHandler {
            override fun openUri(uri: String) = throw IllegalStateException("no app")
        }
        val content = viewerTextContent("a", listOf(RichTextSpanMark.Link(0..0, "x:y")), RichTextStyle(), throwing)
        val link = content.text.getLinkAnnotations(0, 1).single().item as LinkAnnotation.Url

        link.linkInteractionListener?.onClick(link)
    }

    @Test
    fun `a table is copied as Markdown`() {
        val table = RichTextTable(
            header = listOf(RichTextTableCell("Plan"), RichTextTableCell("Price"), RichTextTableCell("Note")),
            rows = listOf(
                listOf(RichTextTableCell("Pro", listOf(RichTextSpanMark.Bold(0..2))), RichTextTableCell("a | b\nc")),
            ),
            columnAlignments = listOf(TextAlign.Start, TextAlign.End, TextAlign.Center),
        )

        assertEquals(
            "| Plan | Price | Note |\n| :--- | ---: | :---: |\n| **Pro** | a \\| b<br>c |  |",
            MarkdownDocumentWriter.tableLines(table).joinToString("\n"),
        )
    }

    @Test
    fun `columns give up width only when they have to`() {
        fun fit(natural: List<Int>, available: Int, isLimited: Boolean = true, minWidths: List<Int> = natural.map { 100 }) =
            fitColumns(natural, available, minWidths, maxWidth = 200, isLimited = isLimited)

        assertEquals(listOf(50, 300), fit(listOf(50, 300), 350))
        assertEquals(listOf(50, 900), fit(listOf(50, 900), 0, isLimited = false))
        assertEquals(listOf(50, 250), fit(listOf(50, 900), 300))
        assertEquals(listOf(200, 60, 200), fit(listOf(900, 60, 900), 250))
        assertEquals(listOf(157, 142), fit(listOf(300, 900), 300, minWidths = listOf(150, 100)))
        assertEquals(listOf(200, 100), fit(listOf(900, 900), 300, minWidths = listOf(500, 100)))
        assertEquals(listOf(200, 200), fit(listOf(900, 900), 300, minWidths = listOf(150, 160)))
    }
}
