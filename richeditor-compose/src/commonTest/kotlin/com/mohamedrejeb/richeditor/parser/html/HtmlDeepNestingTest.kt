package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** HTML from a stranger can nest tags as deep as it likes, and must not overflow the stack. */
@OptIn(ExperimentalRichTextApi::class)
class HtmlDeepNestingTest {

    private fun nested(tag: String, depth: Int, content: String) =
        "<$tag>".repeat(depth) + content + "</${tag.substringBefore(' ')}>".repeat(depth)

    private fun RichTextState.spans(): List<RichSpan> {
        val spans = mutableListOf<RichSpan>()
        val open = richParagraphList.flatMap { it.children }.toMutableList()
        while (open.isNotEmpty()) open.removeAt(open.lastIndex).let { spans += it; open += it.children }
        return spans
    }

    private fun RichTextState.styleOf(text: String) =
        spans().single { it.text.trim() == text }.fullSpanStyle

    @Test
    fun `deeply nested inline tags load and export`() {
        listOf("b", "span", "font", "a href=\"https://example.com\"", "span style=\"color:red\"").forEach { tag ->
            val state = RichTextState().apply { setHtml("<p>" + nested(tag, 5_000, "deep") + "</p>") }

            assertEquals("deep", state.annotatedString.text, tag)
            assertTrue("deep" in state.toHtml(), tag)
            assertTrue("deep" in state.toMarkdown(), tag)
            assertEquals("deep", state.copy().toRichTextDocument().blocks.single().text, tag)
        }
    }

    @Test
    fun `formatting up to the limit is kept`() {
        val state = RichTextState()
            .apply { setHtml("<p>" + nested("span", MaxSpanDepth - 1, "<b>bold, <i>too deep</i></b>") + "</p>") }

        val style = state.styleOf("bold, too deep")
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(null, style.fontStyle)
    }

    @Test
    fun `text after the deep part keeps the formatting around it`() {
        val state = RichTextState().apply {
            setHtml("<p><b>before ${nested("span", 500, "deep")} <i>after</i></b> <u>end</u> plain</p>")
        }

        assertEquals("before deep after end plain", state.annotatedString.text)
        val after = state.styleOf("after")
        assertEquals(FontWeight.Bold to FontStyle.Italic, after.fontWeight to after.fontStyle)
        assertEquals(null, state.styleOf("end").fontWeight)
        assertEquals(null, state.styleOf("plain").textDecoration)
    }

    @Test
    fun `a line break in the deep part keeps the formatting around it`() {
        val state = RichTextState().apply {
            setHtml("<p><b>${nested("span", 500, "one<br>two")} <i>after</i></b> plain</p>")
        }

        assertEquals("one two after plain", state.annotatedString.text)
        val after = state.styleOf("after")
        assertEquals(FontWeight.Bold to FontStyle.Italic, after.fontWeight to after.fontStyle)
        assertEquals(null, state.styleOf("plain").fontWeight)
    }

    @Test
    fun `block tags around a line break do not count`() {
        val state = RichTextState().apply {
            setHtml(nested("div", 150, "<b>one<br>two</b><br><i>three</i> <a href=\"https://example.com\">four</a>"))
        }

        assertEquals(FontWeight.Bold, state.styleOf("one").fontWeight)
        assertEquals(FontWeight.Bold, state.styleOf("two").fontWeight)
        assertEquals(null to FontStyle.Italic, state.styleOf("three").let { it.fontWeight to it.fontStyle })
        assertTrue(state.spans().single { it.text == "four" }.richSpanStyle is RichSpanStyle.Link)
    }

    @Test
    fun `many line breaks in the deep part stay cheap`() {
        val state = RichTextState().apply { setHtml("<p>${nested("b", 2_000, "x<br>".repeat(200))}</p>") }

        assertTrue(state.spans().size <= 201 * (MaxSpanDepth + 1), "${state.spans().size} spans")
    }

    @Test
    fun `an image in the deep part is kept`() {
        val state = RichTextState()
            .apply { setHtml("<p>${nested("b", 500, "<img src=\"https://example.com/a.png\"> text")}</p>") }

        assertEquals(1, state.spans().count { it.richSpanStyle is RichSpanStyle.Image })
        assertTrue(state.annotatedString.text.endsWith("text"), state.annotatedString.text)
    }
}
