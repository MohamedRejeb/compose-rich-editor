package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * A long run of `*` or `~` took time that grew with the square of its length, because the ends of
 * the run were searched again for every marker in it. 200,000 markers blocked for over a minute.
 */
class MarkdownLongMarkerRunTest {

    private fun assertCorrectedQuickly(text: String) {
        val start = TimeSource.Monotonic.markNow()
        val corrected = correctMarkdownText(text)
        val elapsed = start.elapsedNow()

        assertEquals(text.filterNot { it == ' ' }, corrected.filterNot { it == ' ' })
        assertTrue(elapsed < 5.seconds, "took $elapsed")
    }

    @Test
    fun `a long run of asterisks is read once`() {
        assertCorrectedQuickly("*".repeat(200_000))
    }

    @Test
    fun `a long run of tildes between spaces is read once`() {
        assertCorrectedQuickly("a ${"~".repeat(200_000)} b")
    }

    @Test
    fun `a long run of asterisks inside a word is read once`() {
        assertCorrectedQuickly("a${"*".repeat(200_000)}b")
    }

    @Test
    fun `a long run of asterisks between words is kept as text`() {
        val run = "*".repeat(50)
        val state = RichTextState().apply { setMarkdown("a $run b") }

        assertEquals("a $run b", state.annotatedString.text)
    }
}
