package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

/** The editor loads the quotes of Markdown. Export does not write them yet. */
@OptIn(ExperimentalRichTextApi::class)
class QuoteMarkdownTest {

    /** Each paragraph as its quote depth, the name of its alert, `^` where a quote starts, and its text. */
    private fun quotesOf(markdown: String, state: RichTextState = RichTextState()): List<String> {
        state.setMarkdown(markdown)
        return state.toRichTextDocument().blocks.map { block ->
            val quote = block.quote
            if (quote == null) "- ${block.text}"
            else "${quote.depth}${quote.alert?.name.orEmpty()}${if (quote.isQuoteStart) "^" else ""} ${block.text}"
        }
    }

    @Test
    fun `setMarkdown loads quotes and alerts`() {
        listOf(
            "> a\n> b\n\nend" to listOf("1 a", "1 b", "- ", "- end"),
            "a\n\n> q\n\nb" to listOf("- a", "- ", "1 q", "- ", "- b"),
            "> a\n>\n> b" to listOf("1 a", "1 ", "1 b"),
            "> a\n> > b" to listOf("1 a", "2 b"),
            "> [!NOTE]\n> x" to listOf("1note x"),
            "> [!TIP]\n> - a\n> - b" to listOf("1tip a", "1tip b"),
            "- item\n  > in item" to listOf("- item", "1 in item"),
            "> # h" to listOf("1 h"),
        ).forEach { (markdown, quotes) -> assertEquals(quotes, quotesOf(markdown), markdown) }
    }

    @Test
    fun `lists and tasks in a quote of Markdown keep their markers`() {
        assertEquals("1. x 2. y  3. z", RichTextState().setMarkdown("> 1. x\n> 2. y\n\n3. z").annotatedString.text)
        val tasks = RichTextState().setMarkdown("> - [ ] t\n> - [ ] u")
        assertEquals("\u2610 t \u2610 u", tasks.annotatedString.text)
    }

    @Test
    fun `a list that touches a quoted one keeps its number`() {
        listOf("> 1. x\n> 2. y\n3. z", "> 1. x\n\n2. z", "1. x\n> 2. y\n> 3. z", "1. x\n2. y\n> 1. z").forEach { markdown ->
            val numbers = Regex("\\d(?=\\. )").findAll(markdown).map { it.value }.toList()
            val text = RichTextState().setMarkdown(markdown).annotatedString.text
            assertEquals(numbers, Regex("\\d(?=\\. )").findAll(text).map { it.value }.toList(), markdown)
        }
    }

    @Test
    fun `an empty line in a quote of HTML stays in it`() {
        val html = "<blockquote><p>a</p><p><br></p><p>b</p></blockquote>"
        assertEquals(listOf("1 a", "1 ", "1 b"), quotesOf(html))
        assertEquals(RichTextState().setHtml(html).toHtml(), RichTextState().setMarkdown(html).toHtml())
    }

    @Test
    fun `setMarkdown leaves the quote out without the feature`() {
        val state = RichTextState()
        state.config.features = RichTextFeature.All - RichTextFeature.Quote

        assertEquals(listOf("- x", "- ", "- y"), quotesOf("> [!NOTE]\n> x\n\ny", state))
    }

    @Test
    fun `toMarkdown writes the text of a quote`() {
        assertEquals("a\n\nend", RichTextState().setMarkdown("> a\n\nend").toMarkdown())
    }
}
