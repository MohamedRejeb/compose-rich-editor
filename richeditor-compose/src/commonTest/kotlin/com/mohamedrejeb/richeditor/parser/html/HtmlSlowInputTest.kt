package com.mohamedrejeb.richeditor.parser.html

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/** Short content that took seconds or minutes to load. */
@OptIn(ExperimentalRichTextApi::class)
class HtmlSlowInputTest {

    @Test
    fun `many line breaks inside many open tags load in time`() {
        val html = "<p>" + "<b style=\"color:red\">".repeat(3000) + "a<br>".repeat(3000) + "end</p>"
        val state = RichTextState()

        val time = measureTime { state.setHtml(html) }

        assertTrue(state.annotatedString.text.endsWith("end"))
        assertTrue(time < LoadTime, "took $time")
    }

    @Test
    fun `tags without formatting stay without a span after a line break`() {
        val state = RichTextState().apply {
            setHtml("<p><b>a<br>b<font>c<br>d</font>e</b>f</p>")
        }

        assertEquals("<p><b>a</b><br><b>bc</b><br><b>de</b>f</p>", state.toHtml())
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
            RichTextState().apply { setMarkdown("- a\n    1. b\n        999999999. x") },
            RichTextState().apply {
                setMarkdown("<ol start=\"2147483000\" style=\"list-style-type:upper-roman\"><li>a</li></ol>")
            },
        )

        states.forEach { assertTrue(it.annotatedString.text.length < 100, "${it.annotatedString.text.length}") }
        assertTrue("2147483001. b" in states.first().annotatedString.text)
    }

    private companion object {
        /** Far more than a load needs, on a slow machine too. */
        val LoadTime = 20.seconds
    }
}
