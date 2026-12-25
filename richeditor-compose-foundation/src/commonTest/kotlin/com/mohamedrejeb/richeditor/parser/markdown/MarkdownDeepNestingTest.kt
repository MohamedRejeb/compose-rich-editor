package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import com.mohamedrejeb.richeditor.parser.utils.depth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Markdown from a stranger can nest as deep as it likes, and must not overflow the stack. */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownDeepNestingTest {

    private fun imported(markdown: String) = RichTextState().apply { setMarkdown(markdown) }

    private fun nested(open: String, close: String, depth: Int, content: String) =
        open.repeat(depth) + content + close.repeat(depth)

    private fun RichTextState.spans(): List<RichSpan> {
        val spans = mutableListOf<RichSpan>()
        val open = richParagraphList.flatMap { it.children }.toMutableList()
        while (open.isNotEmpty()) open.removeAt(open.lastIndex).let { spans += it; open += it.children }
        return spans
    }

    @Test
    fun `deeply nested Markdown loads and exports`() {
        val depth = 5_000
        mapOf(
            "quotes" to "> ".repeat(depth) + "deep",
            "lists" to "- ".repeat(depth) + "deep",
            "quotes and lists" to "> 1. ".repeat(depth / 2) + "deep",
            "emphasis" to nested("*a _b ", "_*", depth, "deep"),
            "bold" to nested("**a __b ", "__**", depth, "deep"),
            "strikethrough" to nested("~~a **b ", "**~~", depth, "deep"),
            "single tildes" to nested("~a ", " a~", 30_000, "deep"),
            "links" to nested("[a ", "](u)", depth, "deep"),
            "tags" to nested("a <u>", "</u>", depth, "deep"),
        ).forEach { (name, markdown) ->
            val state = imported(markdown)

            assertTrue("deep" in state.annotatedString.text, name)
            assertTrue("deep" in state.toMarkdown(), name)
            assertTrue("deep" in state.toHtml(), name)
            assertTrue(state.spans().all { it.depth() <= MaxSpanDepth * 2 + 1 }, name)
        }
    }

    @Test
    fun `text past the limit is kept without its markers`() {
        val state = imported(
            "> ".repeat(MaxSpanDepth + 10) + "a **bold *both*** ~~gone~~ [link](https://x.y) `code` ![alt](https://x.y/z.png) end"
        )

        val spans = state.spans()
        assertEquals("a bold both gone link code ", state.annotatedString.text.substringBefore('\uFFFD'))
        assertTrue(state.annotatedString.text.endsWith(" end"))
        assertTrue(spans.any { it.richSpanStyle is RichSpanStyle.Image })
        assertTrue(spans.any { it.richSpanStyle is RichSpanStyle.Code })
        assertTrue(spans.none { it.fullSpanStyle.fontWeight == FontWeight.Bold })
    }

    @Test
    fun `brackets past the limit are kept when they are text`() {
        assertEquals("a[0][1] b", imported("> ".repeat(MaxSpanDepth + 10) + "a[0][1] b").annotatedString.text)
    }

    @Test
    fun `tags that nothing closes do not count as nesting`() {
        val state = imported("a <img src=\"x.png\"> ".repeat(150) + "<u>end</u>")

        assertEquals(TextDecoration.Underline, state.spans().single { it.text == "end" }.fullSpanStyle.textDecoration)
    }

    @Test
    fun `an image tag leaves the formatting around it open and does not carry it on`() {
        listOf("<img src=\"x.png\">", "<img src=\"x.png\"></img>", "<img src=\"x.png\"/>").forEach { image ->
            val bold = imported("**a $image b** c").spans()
            assertEquals(FontWeight.Bold, bold.single { it.text.trim().endsWith("b") }.fullSpanStyle.fontWeight, image)
            assertEquals(null, bold.single { it.text.trim().endsWith("c") }.fullSpanStyle.fontWeight, image)
            val underlined = imported("<u>a $image b</u> c").spans()
            assertEquals(TextDecoration.Underline, underlined.single { it.text.trim().endsWith("b") }.fullSpanStyle.textDecoration, image)
            assertEquals(null, underlined.single { it.text.trim().endsWith("c") }.fullSpanStyle.textDecoration, image)
        }
        assertEquals(TextDecoration.Underline, imported("<u>b <a href=https://x.y/>link</a> c</u>").spans().single { it.text.trim().endsWith("c") }.fullSpanStyle.textDecoration)
    }

    @Test
    fun `lines past the limit stay lines`() {
        val quote = "> ".repeat(MaxSpanDepth + 10)

        assertEquals(
            listOf("one", "two"),
            imported("${quote}one\n${quote}two").annotatedString.text.split('\n', ' ').filter { it.isNotBlank() },
        )
    }

    @Test
    fun `text after the deep part keeps the formatting around it`() {
        val state = imported("**before ${nested("<u>", "</u>", 500, "deep")} *after*** plain")

        assertEquals("before deep after plain", state.annotatedString.text)
        val after = state.spans().single { it.text == "after" }.fullSpanStyle
        assertEquals(FontWeight.Bold to FontStyle.Italic, after.fontWeight to after.fontStyle)
        val plain = state.spans().single { it.text.trim() == "plain" }.fullSpanStyle
        assertEquals(null to null, plain.fontWeight to plain.textDecoration)
    }

    @Test
    fun `lists up to the limit keep their levels`() {
        val state = imported((0 until 60).joinToString("\n") { "    ".repeat(it) + "- a" })

        assertEquals((1..60).toList(), state.richParagraphList.map { (it.type as ConfigurableListLevel).level })
    }

    @Test
    fun `a line break inside a tag keeps the text after it`() {
        listOf("<br>", "<br/>", "<br />").forEach { lineBreak ->
            val state = imported("<u>a${lineBreak}b</u> c")

            assertEquals("a b c", state.annotatedString.text)
            assertEquals(2, state.richParagraphList.size)
        }
    }
}
