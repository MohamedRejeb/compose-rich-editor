package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class QuoteMarkdownRoundTripTest {

    private fun html(html: String) = RichTextState().setHtml(html)

    /** Such as `>>|n1:text*`: the quotes and the items around the block, the item itself, and its formatted text. */
    private fun RichTextBlock.shape(): String = buildString {
        quote?.let {
            append(">".repeat(it.depth))
            if (it.isQuoteStart) append('!')
            if (it.alert != null) append(it.alert)
        }
        append("|".repeat(listDepth))
        when (val type = type) {
            is RichTextBlockType.ListItem -> append(if (type.ordered) "n" else "u").append(type.indent).append(type.checked ?: "").append(':')
            is RichTextBlockType.CodeBlock -> append("code(").append(type.language).append(type.isBlockStart).append(')')
            is RichTextBlockType.Divider -> append("---")
            else -> append("#".repeat(headingLevel))
        }
        append(text.ifBlank { "_" })
        if (spans.isNotEmpty()) append('*')
    }

    /** Loads every document of [length] of [kinds] that [accepts], saves it as Markdown and loads that. */
    private fun checkMixes(
        kinds: List<RichTextBlock>,
        length: Int,
        accepts: (List<RichTextBlock>) -> Boolean = { true },
        isKept: (RichTextBlock) -> Boolean = { true },
    ) {
        fun shape(blocks: List<RichTextBlock>) = blocks
            .mapIndexed { index, block ->
                // The start of a quote only says something below another quote of its kind.
                val quote = block.quote ?: return@mapIndexed block
                val above = blocks.subList(0, index).takeLastWhile { it.quote != null }.mapNotNull { it.quote }
                val sibling = above.lastOrNull { it.depth <= quote.depth }
                val canGoOn = above.isNotEmpty() && above.last().depth >= quote.depth && (sibling?.depth != quote.depth || sibling.alert == quote.alert)
                block.copy(quote = RichTextQuote(quote.depth, quote.alert, quote.isQuoteStart && canGoOn))
            }
            .filter(isKept)
            .joinToString(" ") { it.shape() }
        val failures = mutableListOf<String>()
        var count = 1
        repeat(length) { count *= kinds.size }
        for (number in 0 until count) {
            var rest = number
            val blocks = List(length) { kinds[rest % kinds.size].also { rest /= kinds.size } }
            val state = RichTextState().setRichTextDocument(RichTextDocument(blocks))
            val loaded = state.toRichTextDocument().blocks
            if (!accepts(loaded)) continue
            val markdown = state.toMarkdown()
            // The text has the numbers of the items.
            fun RichTextState.words() = annotatedString.text.split(' ').filter { it.isNotEmpty() }
            val back = RichTextState().setMarkdown(markdown)
            val before = "${shape(loaded)} ${state.words()}"
            val after = "${shape(back.toRichTextDocument().blocks)} ${back.words()}"
            if (before != after) failures += "$markdown\n$before\n$after"
        }
        assertEquals("", failures.sortedBy { it.length }.take(8).joinToString("\n\n", prefix = if (failures.isEmpty()) "" else "${failures.size} of $count\n"))
    }

    private fun bold(text: String) = listOf(RichTextSpanMark.Bold(text.indices))

    @Test
    fun `every short mix of quotes and paragraphs keeps its lines`() {
        val quote = RichTextQuote()
        checkMixes(
            kinds = listOf(
                RichTextBlock("p", spans = bold("p")),
                RichTextBlock(),
                RichTextBlock("q", spans = bold("q"), quote = quote),
                RichTextBlock(quote = quote),
                RichTextBlock("s", quote = RichTextQuote(isQuoteStart = true)),
                RichTextBlock("d", quote = RichTextQuote(depth = 2)),
                RichTextBlock(quote = RichTextQuote(depth = 2)),
                RichTextBlock("a", quote = RichTextQuote(alert = RichTextAlert.Tip)),
                RichTextBlock("h", headingLevel = 2),
                RichTextBlock("t", headingLevel = 3, quote = quote),
                RichTextBlock(headingLevel = 2),
                RichTextBlock(headingLevel = 1, quote = quote),
                RichTextBlock("     "),
                RichTextBlock("     ", quote = quote),
                RichTextBlock("f", quote = RichTextQuote(depth = 2, alert = RichTextAlert.Note)),
                RichTextBlock(quote = RichTextQuote(alert = RichTextAlert.Tip)),
            ),
            length = 3,
            // Without a quote, an empty paragraph at the start or below a heading is lost too.
            accepts = { blocks -> blocks.first().let { it.quote != null || it.text.isNotBlank() } },
        )
    }

    @Test
    fun `every short mix of quotes with lists and code is kept`() {
        val quote = RichTextQuote()
        val ordered = RichTextBlockType.ListItem(ordered = true)
        val code = RichTextBlockType.CodeBlock(language = "kt", isBlockStart = true)
        checkMixes(
            kinds = listOf(
                RichTextBlock("i", type = ordered),
                RichTextBlock("n", type = ordered.copy(indent = 1)),
                RichTextBlock("b", listDepth = 1),
                RichTextBlock("p"),
                RichTextBlock("q", spans = bold("q"), quote = quote),
                RichTextBlock("k", listDepth = 1, quote = quote),
                RichTextBlock("j", type = ordered, quote = quote),
                RichTextBlock("m", type = ordered.copy(indent = 1), quote = quote),
                RichTextBlock("u", type = RichTextBlockType.ListItem(ordered = false, checked = true), quote = quote),
                RichTextBlock("c", type = code, quote = quote),
                RichTextBlock("e", type = code, quote = quote, listDepth = 1),
                RichTextBlock(type = RichTextBlockType.Divider, quote = quote),
                RichTextBlock("d", listDepth = 1, quote = RichTextQuote(depth = 2)),
                RichTextBlock(type = RichTextBlockType.Divider),
                RichTextBlock(type = ordered),
                RichTextBlock("z", type = code),
                RichTextBlock("y", type = code, listDepth = 1),
                RichTextBlock(quote = quote),
                RichTextBlock(listDepth = 1, quote = quote),
                RichTextBlock(),
                RichTextBlock(type = ordered, quote = quote),
                RichTextBlock("s", type = ordered, quote = RichTextQuote(isQuoteStart = true)),
            ),
            length = 3,
            // Markdown has no nested item without one around it, with or without a quote.
            accepts = { blocks ->
                blocks.indices.all { index ->
                    val above = blocks.getOrNull(index - 1)
                    (blocks[index].type as? RichTextBlockType.ListItem)?.indent != 1 || above != null &&
                        above.quote?.depth == blocks[index].quote?.depth && (above.type is RichTextBlockType.ListItem || above.listDepth > 0)
                }
            },
        ) { it.text.isNotEmpty() || it.type is RichTextBlockType.Divider }
    }

    @Test
    fun `the text of a quote is written like any other text`() {
        listOf(
            "<blockquote><p>[!NOTE]</p><p>a</p></blockquote>" to "> \\[!NOTE]\n> a",
            "<blockquote><p>a &gt; b</p><p>&gt; c</p></blockquote>" to null,
            "<blockquote><p>x <b>y</b> <a href=\"https://a.b\">l</a></p></blockquote><p>z</p>" to "> x **y** [l](https://a.b)\n\nz",
            "<blockquote><p>- a</p><p># b</p><p>1. c</p><p>---</p></blockquote>" to null,
            "<blockquote><p>$$</p><p>x</p><p>$$</p></blockquote>" to null,
            "<blockquote><p>$$</p><p>x &lt;y</p><p>z</p><p>$$</p></blockquote>" to null,
            "<blockquote><p>&lt;img src=x&gt;</p><p><br></p><p><br></p><p>&lt;b&gt;c&lt;/b&gt;</p></blockquote>" to null,
            "<ul><li>a<blockquote><p>b</p><ul><li>c</li></ul></blockquote><p>d</p></li><li>e</li></ul>" to
                "- a\n\n    > b\n    >\n    > - c\n\n    d\n- e",
        ).forEach { (source, markdown) ->
            val state = html(source)
            if (markdown != null) assertEquals(markdown, state.toMarkdown())
            // A list below a text has an empty line above it, in a quote or not.
            fun RichTextState.htmlWithoutEmptyLines() = toHtml().replace("<p><br></p>", "")
            val back = RichTextState().setMarkdown(state.toMarkdown())
            assertEquals(state.htmlWithoutEmptyLines(), back.htmlWithoutEmptyLines(), state.toMarkdown())
        }
    }

    @Test
    fun `without quotes the empty lines around one stay`() {
        val state = RichTextState()
        state.config.features = RichTextFeature.All - RichTextFeature.Quote
        state.setMarkdown("a\n\n> b\n\nc")
        assertEquals("a  b  c", state.annotatedString.text)
    }

    @Test
    fun `an export leaves the editor as it is`() {
        val state = html("<ol><li>a<blockquote><p>b</p><ol><li>c</li></ol></blockquote></li><li>d</li></ol>")
        val before = state.toHtml()
        state.toMarkdown()
        assertEquals(before, state.toHtml())
    }

    private fun markdownOf(vararg blocks: RichTextBlock) =
        RichTextState().setRichTextDocument(RichTextDocument(blocks.toList())).toMarkdown()

    private fun textOf(markdown: String) = RichTextState().setMarkdown(markdown).annotatedString.text

    @Test
    fun `a line that ends with a carriage return stays in its quote`() {
        val live = "<img src=x onerror=alert(1)>"
        val code = RichTextBlockType.CodeBlock(isBlockStart = true)
        listOf(
            RichTextBlock("a\r$live", type = code, quote = RichTextQuote()),
            RichTextBlock("a\r\n$live", type = code, quote = RichTextQuote(depth = 2)),
            RichTextBlock("a\r# b", quote = RichTextQuote()),
        ).forEach { block ->
            markdownOf(block, RichTextBlock("p")).split('\n', '\r').dropLast(2).forEach { assertEquals('>', it.first(), it) }
        }
        assertEquals("- i\n\n    ```\n    a\n    $live\n    ```", markdownOf(
            RichTextBlock("i", type = RichTextBlockType.ListItem(ordered = false)),
            RichTextBlock("a\r$live", type = code, listDepth = 1),
        ))
    }

    @Test
    fun `an item below a quote in an item and an empty line stays an item`() {
        val item = RichTextBlockType.ListItem(ordered = true)
        val quote = RichTextBlock("q", listDepth = 1, quote = RichTextQuote())
        val nested = RichTextBlock("m", type = item.copy(indent = 1))
        assertEquals("1. a q  1. m", textOf(markdownOf(RichTextBlock("a", type = item), quote, RichTextBlock(), nested)))
    }

    @Test
    fun `an empty item beside empty lines is kept`() {
        val item = RichTextBlock(type = RichTextBlockType.ListItem(ordered = true))
        val empty = RichTextBlock()
        val quote = RichTextBlock("q", quote = RichTextQuote())
        listOf(
            listOf(RichTextBlock("p"), empty, empty, item, empty),
            listOf(item, empty, quote),
            listOf(item, RichTextBlock(listDepth = 1), quote.copy(listDepth = 1)),
        ).forEach { blocks ->
            val state = RichTextState().setRichTextDocument(RichTextDocument(blocks))
            assertEquals(state.annotatedString.text, textOf(state.toMarkdown()), state.toMarkdown())
        }
    }

    @Test
    fun `an empty line below a quote in an item stays outside of the item`() {
        val item = RichTextBlock("a", type = RichTextBlockType.ListItem(ordered = false))
        val quote = RichTextBlock("q", listDepth = 1, quote = RichTextQuote())
        listOf(
            listOf(quote),
            listOf(quote.copy(quote = RichTextQuote(depth = 2))),
            listOf(quote, quote.copy(text = "")),
            listOf(quote.copy(type = RichTextBlockType.CodeBlock(isBlockStart = true))),
        ).forEach { quoted ->
            val state = RichTextState().setRichTextDocument(RichTextDocument(listOf(item) + quoted + RichTextBlock() + RichTextBlock("p")))
            assertEquals(state.toHtml(), RichTextState().setMarkdown(state.toMarkdown()).toHtml(), state.toMarkdown())
        }
    }

    @Test
    fun `many short lines deep in quotes stay small`() {
        val state = RichTextState().setRichTextDocument(RichTextDocument(List(8_000) { RichTextBlock("a", quote = RichTextQuote(depth = 100)) }))
        val markdown = state.toMarkdown()
        assertTrue(markdown.length < 1_500_000, "${markdown.length}")
        assertEquals(8_000, markdown.count { it == 'a' })
    }

    @Test
    fun `very deep quotes are written`() {
        val blocks = List(300) { RichTextBlock("t$it", quote = RichTextQuote(depth = 100 - it % 3)) }
        val state = RichTextState().setRichTextDocument(RichTextDocument(blocks))
        assertEquals(state.toHtml(), RichTextState().setMarkdown(state.toMarkdown()).toHtml())
    }
}
