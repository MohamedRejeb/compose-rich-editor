package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A value from a document that Compose cannot draw is ignored. It must not throw, here or in layout. */
@OptIn(ExperimentalRichTextApi::class)
class HtmlUnusableValuesTest {

    private fun state(html: String) = RichTextState().apply { setHtml(html) }

    private fun RichTextState.spanStyles(): List<SpanStyle> =
        richParagraphList.single().children.map { it.fullSpanStyle }

    private val huge = "9".repeat(50)

    @Test
    fun `an unusable line height is ignored`() {
        listOf("-3", "-5px", "-2em", "-120%", "NaN", "Infinity", "-Infinity", "1e30", "99999999", "99999999px", huge).forEach {
            val state = state("<p style=\"line-height:$it;text-align:center\">text</p>")

            assertEquals("text", state.annotatedString.text, it)
            assertEquals(TextUnit.Unspecified, state.richParagraphList.single().paragraphStyle.lineHeight, it)
        }
    }

    @Test
    fun `an unusable font size is ignored`() {
        listOf("-5px", "-2em", "99999999px", "99999999em", "99999999%", "${huge}px").forEach {
            val state = state("<p><span style=\"font-size:$it;color:red\">text</span></p>")

            assertEquals(TextUnit.Unspecified, state.spanStyles().single().fontSize, it)
        }
    }

    @Test
    fun `relative font sizes that multiply to an unusable size are ignored`() {
        // Every span has a text of its own, because empty ones are merged into one.
        val html = "<p>" + "<span style=\"font-size:10em\">x".repeat(50) + "last" + "</span>".repeat(50) + "</p>"
        val state = state(html)

        val offset = state.annotatedString.text.indexOf("last")
        val factor = state.annotatedString.spanStyles.filter { offset in it.start until it.end }
            .map { it.item.fontSize }.filter { it.isEm }
            .fold(1f) { product, size -> product * size.value }
        assertEquals(10f, factor)
    }

    @Test
    fun `a relative font size around an absolute one does not count`() {
        val state = state("<h1><span style=\"font-size:300px\">a<span style=\"font-size:2em\">b</span></span></h1>")

        val offset = state.annotatedString.text.indexOf("b")
        assertEquals(2.em, state.annotatedString.spanStyles.last { offset in it.start until it.end }.item.fontSize)
    }

    @Test
    fun `a small size around a huge one does not let it through`() {
        // A span without text is merged into its child, and the size of the child wins.
        val huge = "<span style=\"font-size:99999999em\">"
        val inputs = listOf("0px", "0em", "0.00001em").map { "<span style=\"font-size:$it\">$huge" } +
            "<span style=\"font-size:0.01em\"><span style=\"font-size:10em\">".repeat(40)
        inputs.forEach { html ->
            val state = state("<p>${html}x</p>")

            val factor = state.annotatedString.spanStyles
                .map { it.item.fontSize }.filter { it.isEm }
                .fold(1f) { product, size -> product * size.value }
            assertTrue(factor <= 10f, "$factor for $html")
        }
    }

    @Test
    fun `font sizes are checked again after a line break`() {
        val huge = state("<p><span style=\"font-size:99999999px;color:red\">a<br>b</span></p>")
        assertTrue(huge.annotatedString.spanStyles.none { it.item.fontSize.isSp })

        val nested = state("<p>" + "<span style=\"font-size:10em\">x".repeat(10) + "<br>last</p>")
        val offset = nested.annotatedString.text.indexOf("last")
        val factor = nested.annotatedString.spanStyles.filter { offset in it.start until it.end }
            .map { it.item.fontSize }.filter { it.isEm }
            .fold(1f) { product, size -> product * size.value }
        assertEquals(10f, factor)
    }

    @Test
    fun `a letter spacing relative to a large font size is checked`() {
        val range = 0..3
        val document = RichTextDocument(
            blocks = listOf(
                RichTextBlock(
                    text = "text",
                    spans = listOf(RichTextSpanMark.FontSize(range, 1000.sp), RichTextSpanMark.LetterSpacing(range, 62.em)),
                )
            )
        )
        val state = RichTextState().apply { setRichTextDocument(document) }

        assertEquals(TextUnit.Unspecified, state.spanStyles().single().letterSpacing)
        assertEquals(1000.sp, state.spanStyles().single().fontSize)
    }

    @Test
    fun `an unusable baseline shift is ignored`() {
        listOf("NaN", "Infinity", "-Infinity%", "1e30", "1000000000%", "-1000000000%").forEach {
            val state = state("<p><span style=\"baseline-shift:$it;color:red\">text</span></p>")

            assertEquals(null, state.spanStyles().single().baselineShift, it)
        }
    }

    @Test
    fun `an unusable letter spacing and text indent and shadow are ignored`() {
        listOf("99999999px", "-99999999px", "${huge}px").forEach {
            val state = state(
                "<p style=\"text-indent:$it\"><span style=\"letter-spacing:$it;text-shadow:red 1px 1px $it\">text</span></p>",
            )

            assertEquals(null, state.richParagraphList.single().paragraphStyle.textIndent, it)
            assertEquals(TextUnit.Unspecified, state.spanStyles().single().letterSpacing, it)
            assertEquals(null, state.spanStyles().single().shadow, it)
        }
    }

    @Test
    fun `usable values are kept`() {
        val state = state(
            "<p style=\"line-height:1.5;text-indent:-20px\">" +
                "<span style=\"font-size:300px;letter-spacing:-1px;baseline-shift:-50%;text-shadow:red 1px 1px 2px\">text</span></p>",
        )

        val paragraphStyle = state.richParagraphList.single().paragraphStyle
        assertEquals(1.5.em, paragraphStyle.lineHeight)
        assertEquals((-20).sp, paragraphStyle.textIndent?.firstLine)
        val style = state.spanStyles().single()
        assertEquals(300.sp, style.fontSize)
        assertEquals((-1).sp, style.letterSpacing)
        assertEquals(BaselineShift(-0.5f), style.baselineShift)
        assertEquals(2f, style.shadow?.blurRadius)
    }

    @Test
    fun `a character reference outside of Unicode becomes the replacement character`() {
        listOf("&#xFFFFFFF;", "&#x110000;", "&#1114112;", "&#XFFFFFFFFFFFFFFFFFFFF;", "&#99999999999999999999;", "&#xFFFFFFF").forEach {
            assertEquals("a\uFFFD b", state("<p>a$it b</p>").annotatedString.text, it)
            assertEquals("a\uFFFD b", state("<pre>a$it b</pre>").annotatedString.text, it)
        }
        assertEquals("a\uD83D\uDE00\uDBFF\uDFFF b", state("<p>a&#x1F600;&#x10FFFF; b</p>").annotatedString.text)
    }

    @Test
    fun `relative font sizes of HTML tags in Markdown cannot multiply to an unusable size`() {
        listOf("a " + "<h1>x".repeat(23), "# a " + "<h1>x".repeat(23), "# **" + "<h1>x".repeat(5) + "**").forEach { markdown ->
            val state = RichTextState().apply { setMarkdown(markdown) }

            // The sizes of the spans around a character multiply.
            val factors = state.annotatedString.text.indices.map { index ->
                state.annotatedString.spanStyles
                    .filter { index in it.start until it.end && it.item.fontSize.isEm }
                    .fold(1f) { product, span -> product * span.item.fontSize.value }
            }
            assertTrue(factors.max() in 2f..62.5f, "$markdown $factors")
        }
    }

    @Test
    fun `a bad character reference in Markdown does not throw`() {
        val state = RichTextState().apply {
            setMarkdown("a&#xFFFFFFF; <span data-richeditor-kind=\"&#xFFFFFFF;\">b</span>")
        }

        assertTrue(state.annotatedString.text.startsWith("a"))
    }

    @Test
    fun `unusable values of a document are ignored`() {
        val text = "text"
        val range = 0..3
        val document = RichTextDocument(
            blocks = listOf(
                RichTextBlock(
                    text = text,
                    lineHeight = (-3).sp,
                    spans = listOf(
                        RichTextSpanMark.FontSize(range, 99999999.sp),
                        RichTextSpanMark.LetterSpacing(range, 99999999.sp),
                        RichTextSpanMark.BaselineShift(range, 99999999f),
                        RichTextSpanMark.Bold(range),
                    ),
                ),
            ),
        )
        val state = RichTextState().apply { setRichTextDocument(document) }

        assertEquals(TextUnit.Unspecified, state.richParagraphList.single().paragraphStyle.lineHeight)
        val style = state.spanStyles().single()
        assertEquals(TextUnit.Unspecified, style.fontSize)
        assertEquals(TextUnit.Unspecified, style.letterSpacing)
        assertEquals(null, style.baselineShift)
    }

    @Test
    fun `a text indent of a document with one side set is kept`() {
        listOf(TextIndent(20.sp, TextUnit.Unspecified), TextIndent(TextUnit.Unspecified, 20.sp)).forEach { indent ->
            val document = RichTextDocument(blocks = listOf(RichTextBlock(text = "text", textIndent = indent)))
            val state = RichTextState().apply { setRichTextDocument(document) }

            assertEquals(indent, state.toRichTextDocument().blocks.single().textIndent)
        }
    }
}
