package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalRichTextApi::class)
class ListItemBlocksTest {

    private fun html(html: String) = RichTextState().setHtml(html)

    private fun RichTextState.text() = annotatedString.text

    private fun RichTextState.depths() = toRichTextDocument().blocks.map { it.listDepth }

    private fun assertKept(html: String, depths: List<Int>, text: String) {
        val state = html(html)
        assertEquals(depths, state.depths(), html)
        assertEquals(text, state.text(), html)
        assertEquals(html, state.toHtml())
        val document = state.toRichTextDocument()
        val loaded = RichTextState().setRichTextDocument(document)
        assertEquals(html, loaded.toHtml())
        assertEquals(document, loaded.toRichTextDocument())
    }

    @Test
    fun `HTML and the document keep blocks in list items`() {
        assertKept("<ol><li>a<p>b</p></li><li>c</li></ol>", listOf(0, 1, 0), "1. a b 2. c")
        assertKept("<ul><li>a<pre><code>x\ny</code></pre></li><li>c</li></ul>", listOf(0, 1, 1, 0), "• a x y • c")
        assertKept("<ol><li>a<ul><li>n</li></ul><p>t</p></li><li>c</li></ol>", listOf(0, 0, 1, 0), "1. a ◦ n t 2. c")
        assertKept("<ul><li>a<hr><p>b</p></li><li>c</li></ul>", listOf(0, 1, 1, 0), "• a --- b • c")
        assertKept("<ul><li>a<ul><li>b<p>c</p></li><li>d</li></ul><h2>e</h2></li></ul><p>f</p>", listOf(0, 0, 2, 0, 1, 0), "• a ◦ b c ◦ d e f")
        assertKept("<ul><li>a<p>b</p></li></ul><p>c</p>", listOf(0, 1, 0), "• a b c")
    }

    @Test
    fun `quotes in list items stay in the item`() {
        assertKept("<ul><li>a<blockquote><p>q</p></blockquote></li><li>c</li></ul>", listOf(0, 1, 0), "• a q • c")
        assertKept("<ul><li>a<blockquote><p>q</p></blockquote><p>b</p></li><li>c</li></ul>", listOf(0, 1, 1, 0), "• a q b • c")
        assertKept("<ul><li>a<blockquote><p>q</p><ul><li>n</li></ul><p>r</p></blockquote></li></ul><p>c</p>", listOf(0, 1, 0, 1, 0), "• a q ◦ n r c")
        assertKept("<blockquote><ul><li>a<p>b</p></li></ul></blockquote><p>c</p>", listOf(0, 1, 0), "• a b c")
        assertKept("<ol><li>a<blockquote><p>q</p></blockquote></li><li>c</li></ol>", listOf(0, 1, 0), "1. a q 2. c")
        assertKept("<ol><li>a<blockquote><p>q</p></blockquote></li><li value=\"5\">c</li><li>d</li></ol>", listOf(0, 1, 0, 0), "1. a q 5. c 6. d")
        assertEquals("1. a q 2. c", html("<ol><li>a<blockquote><p>q</p></blockquote></li><li>c</li></ol>").text())
    }

    @Test
    fun `text below a nested block and below the list is where it was`() {
        assertEquals("<ul><li>a<p>b</p><p>c</p></li></ul>", html("<ul><li><p>a</p><p>b</p>c</li></ul>").toHtml())
        assertEquals("<ul><li>a<p>b</p></li></ul><p>c</p>", html("<ul><li>a<p>b</p></li></ul>c").toHtml())
        assertEquals("<ul><li>a</li></ul><h2>t</h2><p>b</p>", html("<ul><li>a</li><li><h2>t</h2><p>b</p></li></ul>").toHtml())
    }

    @Test
    fun `a block without an item above it is not in a list`() {
        val item = RichTextBlockType.ListItem(ordered = true)
        val document = RichTextDocument(
            listOf(
                RichTextBlock("a", listDepth = 3),
                RichTextBlock("b", type = item),
                RichTextBlock("c", listDepth = 2),
                RichTextBlock("d", listDepth = 1, quote = RichTextQuote()),
                RichTextBlock("e", type = item),
            ),
        )
        val state = RichTextState().setRichTextDocument(document)
        assertEquals(listOf(0, 0, 1, 1, 0), state.depths())
        assertEquals("a 1. b c d 2. e", state.text())
    }

    @Test
    fun `Enter keeps a block in its item and on an empty line starts the next item`() {
        val state = html("<ol><li>a<p>b</p></li><li>c</li></ol>")
        state.selection = TextRange(state.text().indexOf('b') + 1)
        state.addTextAfterSelection("\n")
        assertEquals("<ol><li>a<p>b</p><p><br></p></li><li>c</li></ol>", state.toHtml())
        state.addTextAfterSelection("\n")
        assertEquals("1. a b 2.  3. c", state.text())
        assertEquals(TextRange(state.text().indexOf("2. ") + 3), state.selection)
        state.addTextAfterSelection("x")
        assertEquals("<ol><li>a<p>b</p></li><li>x</li><li>c</li></ol>", state.toHtml())
    }

    @Test
    fun `blocks move and leave with their item`() {
        val state = html("<ol><li>a</li><li>b<p>x</p></li><li>c</li></ol>")
        state.selection = TextRange(state.text().indexOf('b'))
        state.increaseListLevel()
        assertEquals("<ol><li>a<ol><li>b<p>x</p></li></ol></li><li>c</li></ol>", state.toHtml())
        assertEquals("1. a i. b x 2. c", state.text())
        state.decreaseListLevel()
        assertEquals("<ol><li>a</li><li>b<p>x</p></li><li>c</li></ol>", state.toHtml())
        state.toggleOrderedList()
        assertEquals("<ol><li>a</li></ol><p>b</p><p>x</p><ol><li>c</li></ol>", state.toHtml())
        state.history.undo()
        assertEquals("<ol><li>a</li><li>b<p>x</p></li><li>c</li></ol>", state.toHtml())
    }

    @Test
    fun `the bar of a quote starts where its item puts it`() {
        val state = html(
            "<ul><li>a<blockquote><p>b</p><ul><li>c</li></ul><p>d</p></blockquote></li></ul>" +
                "<blockquote><ul><li>e<blockquote><p>f</p></blockquote></li></ul></blockquote>",
        )
        assertEquals(
            listOf(listOf(38f), listOf(38f), listOf(38f), listOf(0f), listOf(0f, 38f)),
            state.renderedQuotes.map { quote -> quote.barIndents.map { it.value } },
        )
    }

    @Test
    fun `a block starts below the text of its item`() {
        val state = html("<ul><li>a<p>b</p><ul><li>c<pre><code>d</code></pre></li></ul></li></ul>")
        val indents = state.annotatedString.paragraphStyles.map { it.item.textIndent?.restLine }
        assertEquals(indents[0], indents[1])
        assertEquals(indents[1], state.annotatedString.paragraphStyles[1].item.textIndent?.firstLine)
        assertEquals(indents[2], state.renderedCodeBlocks.single().indent)
    }

    @Test
    fun `Markdown keeps blocks in list items`() {
        val failures = mutableListOf<String>()
        listOf(
            "1. a\n\n   b\n2. c",
            "- a\n\n  ```kotlin\n  x\n\n    y\n  ```\n- c",
            "1. a\n   - n\n\n   t\n2. c",
            "- a\n\n  ---\n\n  b\n- c",
            "- a\n\n  # h\n- c",
            "10. a\n\n    b\n    - n\n\n      m\n11. c\n\nd",
        ).forEach { markdown ->
            val state = RichTextState().setMarkdown(markdown)
            if (state.depths().all { it == 0 }) failures += "no block: $markdown -> ${state.toHtml()}"
            val back = RichTextState().setMarkdown(state.toMarkdown())
            if (state.toHtml() != back.toHtml()) failures += "$markdown\n=> ${state.toMarkdown()}\n${state.toHtml()}\n${back.toHtml()}"
        }
        listOf(
            "<ol><li>a<p>b</p></li><li>c</li></ol>",
            "<ul><li>a<pre><code>x\n\ny</code></pre></li><li>c</li></ul>",
            "<ul><li>a<ul><li>n<p>m</p></li></ul><p>t</p></li><li>c</li></ul><p>d</p>",
            "<ul><li>a<hr><p>b</p></li><li>c</li></ul>",
            "<ul><li>a<h2>t</h2></li><li>c</li></ul>",
            "<ol><li>a<p>b</p><p><br></p><p>c</p></li><li>d</li></ol>",
        ).forEach { source ->
            val state = html(source)
            val back = RichTextState().setMarkdown(state.toMarkdown())
            if (state.toHtml() != back.toHtml()) failures += "HTML ${state.toMarkdown()}\n${state.toHtml()}\n${back.toHtml()}"
        }
        assertEquals("", failures.joinToString("\n\n"))
    }

    @Test
    fun `text right below a list in saved Markdown stays outside of the list`() {
        // What 1.3 writes for a paragraph below a list.
        listOf(
            "- c\nd" to listOf(0, 0),
            "1. a\n    - b\nd\ne" to listOf(0, 0, 0, 0),
            "- a\n  b" to listOf(0, 1),
            "- a\n    - n\n  t\nd" to listOf(0, 0, 1, 0),
            "> - a\n> b" to listOf(0, 0),
            "> - a\n>   b" to listOf(0, 1),
        ).forEach { (markdown, depths) ->
            assertEquals(depths, RichTextState().setMarkdown(markdown).depths(), markdown)
        }
        assertEquals("- c\nd", RichTextState().setMarkdown("- c\nd").toMarkdown())
    }

    @Test
    fun `every short mix of items and blocks is kept`() {
        val ordered = RichTextBlockType.ListItem(ordered = true)
        val kinds = listOf(
            RichTextBlock("i", type = ordered),
            RichTextBlock("n", type = ordered.copy(indent = 1)),
            RichTextBlock("u", type = RichTextBlockType.ListItem(ordered = false)),
            RichTextBlock("p"),
            RichTextBlock("b", listDepth = 1),
            RichTextBlock("d", listDepth = 2),
            RichTextBlock("c", type = RichTextBlockType.CodeBlock(isBlockStart = true), listDepth = 1),
            RichTextBlock(type = RichTextBlockType.Divider, listDepth = 1),
            RichTextBlock("q", listDepth = 1, quote = RichTextQuote()),
        )
        val failures = mutableListOf<String>()
        val length = 4
        var count = 1
        repeat(length) { count *= kinds.size }
        for (number in 0 until count) {
            var rest = number
            val blocks = List(length) { kinds[rest % kinds.size].also { rest /= kinds.size } }
            val state = RichTextState().setRichTextDocument(RichTextDocument(blocks))
            val document = state.toRichTextDocument()
            val html = state.toHtml()
            fun check(format: String, back: RichTextState) {
                if (back.toRichTextDocument().blocks.map { it.copy(isLineBreak = false) } != document.blocks || back.text() != state.text())
                    failures += "$format ${blocks.map { "${it.text}${it.listDepth}" }} ${state.text()} -> ${back.text()} ${state.depths()} -> ${back.depths()}\n$html"
            }
            check("document", RichTextState().setRichTextDocument(document))
            check("HTML", RichTextState().setHtml(html))
            // Markdown has an empty line between some blocks, and no nested item without an item above it.
            if (blocks.none { it.quote != null } && blocks.first().text in listOf("i", "u")) {
                fun RichTextState.shape(): List<String> {
                    var isBelowText = false
                    return toRichTextDocument().blocks
                        .filter { it.text.isNotEmpty() || it.type is RichTextBlockType.Divider }
                        .map { block ->
                            val item = block.type as? RichTextBlockType.ListItem
                            val level = if (isBelowText && item != null) "any" else item?.indent.toString()
                            isBelowText = item == null && block.listDepth == 0
                            "${block.text}${block.listDepth}$level"
                        }
                }
                val back = RichTextState().setMarkdown(state.toMarkdown())
                if (back.shape() != state.shape()) failures += "Markdown ${state.shape()} -> ${back.shape()}\n${state.toMarkdown()}"
            }
        }
        assertEquals("", failures.take(12).joinToString("\n", prefix = if (failures.isEmpty()) "" else "${failures.size} "))
    }
}
