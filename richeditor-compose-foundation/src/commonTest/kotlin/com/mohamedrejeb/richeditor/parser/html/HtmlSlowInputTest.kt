package com.mohamedrejeb.richeditor.parser.html

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.FontRunStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.richSpanStyleDescriptor
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Short content that took seconds or minutes to load. */
@OptIn(ExperimentalRichTextApi::class)
class HtmlSlowInputTest {

    /** Counts the work instead of timing it: the time depends on the machine and the platform. */
    @Test
    fun `a line break opens a limited number of tags again`() {
        val tags = 1000
        val lineBreaks = 100
        var readTags = 0
        val state = RichTextState()
        state.spanStyleRegistry.register(
            richSpanStyleDescriptor<FontRunStyle>(
                kind = "app:font",
                encode = { style -> mapOf("slug" to style.slug) },
                decode = {
                    readTags++
                    FontRunStyle(slug = "a")
                },
            )
        )

        state.setHtml(
            "<p>" + "<span data-richeditor-kind=\"app:font\">".repeat(tags) + "a<br>".repeat(lineBreaks) + "end</p>"
        )

        assertTrue(state.annotatedString.text.endsWith("end"))
        assertTrue(readTags >= tags, "the decoder ran $readTags times")
        assertTrue(readTags <= tags + lineBreaks * MaxSpanDepth, "the decoder ran $readTags times")
    }

    @Test
    fun `tags without formatting stay without a span after a line break`() {
        val state = RichTextState().apply {
            setHtml("<p><b>a<br>b<font>c<br>d</font>e</b>f</p>")
        }

        assertEquals("<p><b>a</b><br><b>bc</b><br><b>de</b>f</p>", state.toHtml())
    }

    @Test
    fun `a style on the html tag is not applied after a line break only`() {
        val state = RichTextState().apply {
            setHtml("<html style=\"color:red\"><body><p>a<br>b</p></body></html>")
        }

        assertTrue("color" !in state.toHtml())
    }

    @Test
    fun `huge numbers of Roman lists stay short`() {
        val states = listOf(
            RichTextState().apply {
                setHtml("<ol start=\"2147483000\" style=\"list-style-type:upper-roman\"><li>a</li><li>b</li></ol>")
            },
            RichTextState().apply {
                setHtml("<ol style=\"list-style-type:lower-roman\"><li value=\"999999999\">a</li></ol>")
            },
            RichTextState().apply { setMarkdown("- 999999999. x") },
            RichTextState().apply {
                setMarkdown("<ol start=\"2147483000\" style=\"list-style-type:upper-roman\"><li>a</li></ol>")
            },
        )

        states.forEach { assertTrue(it.annotatedString.text.length < 100, "${it.annotatedString.text.length}") }
        assertTrue("2147483001. b" in states.first().annotatedString.text)
        assertTrue("999999999. x" in states[2].annotatedString.text)
    }
}
