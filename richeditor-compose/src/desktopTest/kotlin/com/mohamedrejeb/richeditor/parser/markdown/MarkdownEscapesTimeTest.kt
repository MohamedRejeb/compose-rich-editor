package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

/**
 * Text that a search from each position would read again and again. Only on desktop, because the
 * other platforms run the same code in slower test builds, where a time limit fails by chance.
 */
class MarkdownEscapesTimeTest {

    private fun imported(markdown: String) = RichTextState().apply { setMarkdown(markdown) }

    private fun exported(text: String) = RichTextState().apply { setText(text) }.toMarkdown()

    @Test
    fun `a long word of address starts is exported in time`() {
        val formulas = "${'$'}${'$'}a$$ ".repeat(30_000)
        assertTrue(measureTime { exported(formulas) } < 5.seconds)
        listOf("](x)", "/](x)", "_", "/a*", ":80/a*").forEach { end ->
            val text = "www.".repeat(100_000) + end
            val time = measureTime { exported(text) }

            assertTrue(time < 5.seconds, "$end $time")
        }
        val links = imported("[x](y)www.a".repeat(5_000))
        val time = measureTime { links.toMarkdown() }
        assertTrue(time < 5.seconds, "links $time")
        val nested = RichTextState().setHtml("<p>" + "<a href=x>-<a href=y>-</a></a>www.".repeat(3_000) + "a".repeat(100_000) + "</p>")
        assertTrue(measureTime { nested.toMarkdown() } < 5.seconds)
        val spaces = imported("a<u>" + "\u00A0".repeat(50_000) + "\\*a".repeat(50_000) + "</u>")
        val spacesTime = measureTime { spaces.toMarkdown() }
        assertTrue(spacesTime < 5.seconds, "spaces $spacesTime")
    }

    @Test
    fun `tags below a line break are read in time`() {
        listOf("<i", "<u>a</u> b ", "`", "`a``").forEach { part ->
            val time = measureTime { imported("<br>\n" + part.repeat(if (part == "<i") 20_000 else 2_000)) }

            assertTrue(time < 5.seconds, "$part $time")
        }
    }
}
