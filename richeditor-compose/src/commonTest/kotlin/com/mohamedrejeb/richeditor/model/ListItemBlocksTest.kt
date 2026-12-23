package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.paragraph.nesting
import com.mohamedrejeb.richeditor.paragraph.type.OrderedListStyleType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
    fun `a quote and what is below it move with their item`() {
        val below = "<blockquote><p>q</p></blockquote><p>b</p><ul><li>n</li></ul>"
        val state = html("<ul><li>x</li><li>a$below</li><li>c</li></ul>").caretAt("a")
        state.increaseListLevel()
        assertEquals("<ul><li>x<ul><li>a$below</li></ul></li><li>c</li></ul>", state.toHtml())
        state.decreaseListLevel()
        assertEquals("<ul><li>x</li><li>a$below</li><li>c</li></ul>", state.toHtml())

        // Without its marker the item is text of the one above, and what is below it closes the gap.
        val nested = html("<ul><li>x<ul><li>a<blockquote><p>q</p></blockquote><ul><li>n</li></ul></li></ul></li></ul>")
        nested.removeTextRange(TextRange(nested.text().indexOf('x') + 1, nested.text().indexOf('a')))
        assertEquals("<ul><li>xa<blockquote><p>q</p></blockquote><ul><li>n</li></ul></li></ul>", nested.toHtml())
    }

    @Test
    fun `empty lines in an item are kept in Markdown`() {
        val empty = "<p><br></p>"
        for (rest in listOf("", "<p>b</p>", "<ul><li>n</li></ul>", "<pre><code>d</code></pre>", "<p>b</p><ul><li>n</li></ul>", "<p>b</p><p>d</p>"))
            for (item in listOf("", "<li>c</li>")) {
                val state = html("<ul><li>a$empty$empty$rest</li>$item</ul>")
                val back = RichTextState().setMarkdown(state.toMarkdown())
                assertEquals(state.toHtml().replace(empty, ""), back.toHtml().replace(empty, ""), state.toMarkdown())
            }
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
            RichTextBlock(type = ordered),
            RichTextBlock(listDepth = 1),
            RichTextBlock("d", listDepth = 2),
            RichTextBlock("c", type = RichTextBlockType.CodeBlock(isBlockStart = true), listDepth = 1),
            RichTextBlock(type = RichTextBlockType.Divider, listDepth = 1),
            RichTextBlock("q", listDepth = 1, quote = RichTextQuote()),
            RichTextBlock("m", type = ordered.copy(indent = 1), quote = RichTextQuote()),
            RichTextBlock("o", quote = RichTextQuote()),
            RichTextBlock("l", isLineBreak = true),
            RichTextBlock("r", listDepth = 1, quote = RichTextQuote(depth = 2)),
        )
        val failures = mutableListOf<String>()
        val length = 3
        var count = 1
        repeat(length) { count *= kinds.size }
        for (number in 0 until count) {
            var rest = number
            val blocks = List(length) { kinds[rest % kinds.size].also { rest /= kinds.size } }
            val state = RichTextState().setRichTextDocument(RichTextDocument(blocks))
            val document = state.toRichTextDocument()
            val html = state.toHtml()
            fun check(format: String, back: RichTextState) {
                fun RichTextDocument.withoutLineBreaks() = blocks.map { it.copy(isLineBreak = false) }
                if (back.toRichTextDocument().withoutLineBreaks() != document.withoutLineBreaks() || back.text() != state.text())
                    failures += "$format ${blocks.map { "${it.text}${it.listDepth}" }} ${state.text()} -> ${back.text()} ${state.depths()} -> ${back.depths()}\n$html"
            }
            check("document", RichTextState().setRichTextDocument(document))
            check("HTML", RichTextState().setHtml(html))
            // Markdown has an empty line between some blocks, and no nested item without an item above it.
            if (blocks.none { it.quote != null || it.isLineBreak } && blocks.first().text in listOf("i", "u")) {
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

    private fun RichTextState.type(text: String) = text.forEach { addTextAfterSelection(it.toString()) }

    private fun RichTextState.backspace() {
        val caret = selection.min
        onTextFieldValueChange(TextFieldValue(text().removeRange(caret - 1, caret), TextRange(caret - 1)))
    }

    private fun RichTextState.caretAt(text: String, behind: Int = 0) = apply {
        selection = TextRange(text().indexOf(text) + behind)
    }

    @Test
    fun `what is pasted into a block stays in the item`() {
        val code = html("<ol><li>a<pre><code>x\ny</code></pre></li><li>c</li></ol>")
        code.insertHtml("<p>1</p><p>2</p><p>3</p>", code.text().indexOf('x') + 1)
        assertEquals("<ol><li>a<pre><code>x1\n2\n3\ny</code></pre></li><li>c</li></ol>", code.toHtml())
        assertEquals("1. a x1 2 3 y 2. c", code.text())

        val text = html("<ol><li>a<p>bd</p></li><li>c</li></ol>")
        text.insertHtml("<p>1</p><ul><li>2<p>3</p></li></ul><p>4</p>", text.text().indexOf('d'))
        assertEquals("<ol><li>a<p>b1</p><ul><li>2<p>3</p></li></ul><p>4d</p></li><li>c</li></ol>", text.toHtml())
    }

    @Test
    fun `a divider and what is pasted beside it stay in the item`() {
        fun divided(behind: Int) = html("<ol><li>a<p>bd</p></li><li>c</li></ol>").caretAt("bd", behind).also { it.insertDivider() }
        assertEquals("<ol><li>a<hr><p>bd</p></li><li>c</li></ol>", divided(0).toHtml())
        assertEquals("<ol><li>a<p>b</p><hr><p>d</p></li><li>c</li></ol>", divided(1).toHtml())
        assertEquals("<ol><li>a<p>bd</p><hr><p><br></p></li><li>c</li></ol>", divided(2).toHtml())

        val state = html("<ol><li>a<hr></li><li>c</li></ol>")
        state.insertHtml("<p>x</p>", state.text().indexOf("---") + 3)
        assertEquals("<ol><li>a<hr><p>x</p></li><li>c</li></ol>", state.toHtml())
        assertEquals("1. a --- x 2. c", state.text())
    }

    @Test
    fun `Enter below a quote in an item goes on with the numbers`() {
        val state = html("<ol><li>a<blockquote><p>q</p></blockquote><p>b</p></li><li>c</li></ol>").caretAt("b", 1)
        state.type("\n\nx")
        assertEquals("1. a q b 2. x 3. c", state.text())
        assertEquals("<ol><li>a<blockquote><p>q</p></blockquote><p>b</p></li><li>x</li><li>c</li></ol>", state.toHtml())

        val fromQuote = html("<ol><li>a<blockquote><p>q</p></blockquote></li></ol>").caretAt("q", 1)
        fromQuote.type("\n\n\nx")
        assertEquals("1. a q 2. x", fromQuote.text())
    }

    @Test
    fun `the numbers follow every edit around a quote in an item`() {
        val list = "<ol><li>a<p>b</p></li><li>c</li><li>d</li></ol>"
        val quoted = "<ol><li>a<blockquote><p>b</p></blockquote></li><li>c</li><li>d</li></ol>"
        val state = html(list).caretAt("b")
        state.toggleQuote()
        assertEquals("1. a b 2. c 3. d", state.text())
        assertEquals(quoted, state.toHtml())
        state.toggleQuote()
        assertEquals("1. a b 2. c 3. d", state.text())
        assertEquals(list, state.toHtml())
        state.history.undo()
        assertEquals(quoted, state.toHtml())

        val inserted = html(quoted).caretAt("a", 1)
        inserted.type("\nx")
        assertEquals("1. a 2. x b 3. c 4. d", inserted.text())
        inserted.increaseListLevel()
        assertEquals("1. a i. x b 2. c 3. d", inserted.text())

        val pasted = html(list)
        pasted.insertHtml("<p>1</p><blockquote><p>2</p></blockquote><p>3</p>", pasted.text().indexOf('b'))
        assertEquals("1. a 1 2 3b 2. c 3. d", pasted.text())

        val start = html("<ol><li>a<blockquote><ol start=\"5\"><li>q</li></ol></blockquote></li><li>c</li></ol>").caretAt("a", 1)
        start.type("\nx")
        assertEquals("1. a 2. x v. q 3. c", start.text())
    }

    @Test
    fun `an item in a quote does not move out of the item around the quote`() {
        val html = "<ul><li>a<blockquote><p>q</p><ul><li>n</li></ul></blockquote></li></ul>"
        val state = html(html).caretAt("n")
        assertFalse(state.canDecreaseListLevel)
        state.decreaseListLevel()
        assertEquals(html, state.toHtml())
    }

    private val listInQuote = "<ol><li>a<blockquote><p>q</p><ul><li>n</li></ul></blockquote></li><li>c</li></ol>"

    private fun assertPlainInQuote(state: RichTextState, text: String) {
        assertEquals("1. a q $text 2. c", state.text())
        assertEquals("<ol><li>a<blockquote><p>q</p><p>$text</p></blockquote></li><li>c</li></ol>", state.toHtml())
        assertEquals(1, state.renderedQuotes.map { it.barIndents }.distinct().size)
    }

    @Test
    fun `a list that ends in a quote leaves the quote in its item`() {
        val entered = html(listInQuote).caretAt("n", 1)
        repeat(2) { entered.type("\n") }
        entered.type("x")
        assertEquals(
            "<ol><li>a<blockquote><p>q</p><ul><li>n</li></ul><p>x</p></blockquote></li><li>c</li></ol>",
            entered.toHtml(),
        )
        assertEquals("1. a q ◦ n x 2. c", entered.text())
        assertEquals(1, entered.renderedQuotes.map { it.barIndents }.distinct().size)

        val first = html("<ol><li>a<blockquote><ul><li>n</li></ul></blockquote></li><li>c</li></ol>").caretAt("n", 1)
        repeat(2) { first.type("\n") }
        first.type("x")
        assertEquals("<ol><li>a<blockquote><ul><li>n</li></ul><p>x</p></blockquote></li><li>c</li></ol>", first.toHtml())

        assertPlainInQuote(html(listInQuote).caretAt("n").apply { toggleUnorderedList() }, "n")
        val numbered = html(listInQuote.replace("ul>", "ol>")).caretAt("n")
        assertPlainInQuote(numbered.apply { toggleOrderedList() }, "n")
        assertPlainInQuote(html(listInQuote).caretAt("n").apply { backspace() }, "n")
    }

    @Test
    fun `Backspace moves a nested item in a quote up one level at a time`() {
        val state = html("<ol><li>a<blockquote><ul><li>n<ul><li>m</li></ul></li></ul></blockquote></li><li>c</li></ol>").caretAt("m")
        state.backspace()
        assertEquals("<ol><li>a<blockquote><ul><li>n</li><li>m</li></ul></blockquote></li><li>c</li></ol>", state.toHtml())
        state.caretAt("m").backspace()
        assertEquals("<ol><li>a<blockquote><ul><li>n</li></ul><p>m</p></blockquote></li><li>c</li></ol>", state.toHtml())
    }

    @Test
    fun `what is put into a line below a line break stays in the item`() {
        fun lines() = html("<ol><li>a<br>mn</li><li>c</li></ol>").caretAt("n")
        val divided = lines().apply { insertDivider() }
        assertEquals(listOf(0, 0, 1, 1, 0), divided.depths())
        assertTrue(divided.text().endsWith("n 2. c"), divided.text())
        val pasted = lines().apply { insertHtmlAfterSelection("<p>1</p><p>2</p>") }
        assertEquals("1. a m1 2n 2. c", pasted.text())
        val list = lines().apply { insertHtmlAfterSelection("<p>1</p><ul><li>2</li></ul>") }
        assertTrue(list.toHtml().endsWith("<ul><li>2n</li></ul></li><li>c</li></ol>"), list.toHtml())
        assertEquals(listOf(0, 0, 1, 1, 0), lines().apply { insertHtmlAfterSelection("<hr>") }.depths())
        val listInFront = html("<ol><li>a<br>n</li><li>c</li></ol>").caretAt("n").apply { insertHtmlAfterSelection("<ul><li>1</li><li>2</li></ul>") }
        assertEquals("<ol><li>a<ul><li>1</li><li>2n</li></ul></li><li>c</li></ol>", listInFront.toHtml())
    }

    @Test
    fun `a quote over the end of an item is not in the item`() {
        val state = html("<ol><li>a<p>b</p></li><li>c</li></ol>")
        state.selection = TextRange(state.text().indexOf('b'), state.text().length)
        state.toggleQuote()
        assertEquals(listOf(0, 0, 0), state.depths())
        assertEquals("<ol><li>a</li></ol><blockquote><p>b</p><ol><li>c</li></ol></blockquote>", state.toHtml())
        assertEquals(listOf(listOf(0f), listOf(0f)), state.renderedQuotes.map { quote -> quote.barIndents.map { it.value } })
    }

    @Test
    fun `what is put into an item in a quote leaves the quote in its item`() {
        fun put(html: String, at: String = "n", behind: Int = 1) = html(html).caretAt(at, behind)
        fun assertInItem(state: RichTextState, quoted: String) =
            assertEquals("<ol><li>a<blockquote><p>q</p>$quoted</blockquote></li><li>c</li></ol>", state.toHtml())
        assertInItem(put(listInQuote).apply { insertHtmlAfterSelection("<p>1</p><p>2</p>") }, "<ul><li>n1</li></ul><p>2</p>")
        assertInItem(
            put(listInQuote).apply { insertHtmlAfterSelection("<ul><li>1</li><li>2</li></ul>") },
            "<ul><li>n1</li><li>2</li></ul>",
        )
        val divided = put(listInQuote.replace("<li>n", "<li>nx")).apply { insertDivider() }
        assertInItem(divided, "<ul><li>n</li></ul><hr><ul><li>x</li></ul>")
        val emptied = put(listInQuote).apply { backspace(); insertHtmlAfterSelection("<p>1</p><p>2</p>") }
        assertInItem(emptied, "<p>1</p><p>2</p>")
    }

    @Test
    fun `a line below a line break becomes an item where it is`() {
        fun listAt(html: String, text: String = "m") = html(html).caretAt(text).apply { toggleUnorderedList() }.toHtml()
        assertEquals("<ol><li>a<p>b</p><ul><li>m</li></ul></li><li>c</li></ol>", listAt("<ol><li>a<p>b<br>m</p></li><li>c</li></ol>"))
        assertEquals(
            "<ol><li>a<blockquote><p>q</p><ul><li>m</li></ul></blockquote></li><li>c</li></ol>",
            listAt("<ol><li>a<blockquote><p>q<br>m</p></blockquote></li><li>c</li></ol>"),
        )
        assertEquals(
            "<ol><li>a<blockquote><ul><li>n</li><li>m</li></ul></blockquote></li><li>c</li></ol>",
            listAt("<ol><li>a<blockquote><ul><li>n<br>m</li></ul></blockquote></li><li>c</li></ol>"),
        )
    }

    @Test
    fun `a list typed below a line break in a quoted item stays in the quote`() {
        val html = "<ol><li>a<blockquote><ul><li>n<br>m</li></ul></blockquote></li><li>c</li></ol>"
        listOf("- ", "[ ] ").forEach { typed ->
            val state = html(html).caretAt("m", 1).apply { backspace(); type(typed); type("x") }
            assertEquals("1. a", state.text().substringBefore(" ◦"))
            assertTrue(state.text().endsWith("x 2. c"), state.text())
            assertEquals(listOf(1, 1), state.richParagraphList.filter { it.quote != null }.map { it.nesting })
        }
    }

    @Test
    fun `the numbers go on around a quote below a line break in an item`() {
        fun quotedAt(html: String, at: String) = html(html).caretAt(at).apply { toggleQuote() }.text()
        assertEquals("1. a m n 2. c", quotedAt("<ol><li>a<br>m<br>n</li><li>c</li></ol>", "n"))
        assertEquals("1. a m b 2. c", quotedAt("<ol><li>a<br>m<p>b</p></li><li>c</li></ol>", "b"))
        val entered = html("<ol><li>a<br>m<blockquote><p>q</p></blockquote></li><li>c</li></ol>").caretAt("a", 1)
        entered.type("\nx")
        assertEquals("1. a 2. x m q 3. c", entered.text())
    }

    @Test
    fun `Enter above a quote that ends the list does not number the list below it`() {
        val state = html("<ol><li>a<ol><li>n</li></ol></li><li>c</li><li>d</li></ol>")
        state.selection = TextRange(state.text().indexOf('n'), state.text().indexOf('c') + 1)
        state.toggleQuote()
        assertEquals("1. a i. n 1. c 1. d", state.text())
        state.caretAt("a", 1).type("\nx")
        assertEquals("1. a 2. x i. n 1. c 1. d", state.text())
    }

    @Test
    fun `a quote with an item far deeper than the one above stays in the outer item`() {
        val item = RichTextBlockType.ListItem(ordered = false)
        val blocks = listOf(
            RichTextBlock("a", type = item),
            RichTextBlock("b", type = item.copy(indent = 2)),
            RichTextBlock("c", type = item.copy(indent = 2), quote = RichTextQuote()),
            RichTextBlock("d", listDepth = 1),
        )
        val state = RichTextState().setRichTextDocument(RichTextDocument(blocks))
        assertEquals(blocks, html(state.toHtml()).toRichTextDocument().blocks, state.toHtml())
    }

    @Test
    fun `a quote in a quote below a nested item can be exported`() {
        val html = "<ul><li>a<blockquote><ul><li>b</li></ul><blockquote><p>c</p></blockquote></blockquote></li></ul>"
        assertEquals(html, html(html).toHtml())
    }

    @Test
    fun `a list below a quote that starts together with the one around it is a new list`() {
        val html = "<ol><li>a</li><li>b</li></ol><blockquote><blockquote><p>q</p></blockquote><ol><li>c</li></ol></blockquote>"
        val state = html(html)
        assertEquals("1. a 2. b q 1. c", state.text())
        state.caretAt("a", 1).type("\nx")
        assertEquals("1. a 2. x 3. b q 1. c", state.text())
    }

    @Test
    fun `moving or removing an item leaves a quote below it that is not in the item`() {
        fun quoted() = html("<ol><li>x</li><li>a<ol><li>n</li></ol></li><li>c</li></ol>").also {
            it.selection = TextRange(it.text().indexOf('n'), it.text().length)
            it.toggleQuote()
        }
        fun levels(state: RichTextState) = state.richParagraphList.map { it.nesting }
        assertEquals(listOf(0, 0, 1, 0), levels(quoted()))
        assertEquals(listOf(0, 1, 1, 0), levels(quoted().caretAt("a").apply { increaseListLevel() }))
        assertEquals(listOf(0, 0, 1, 0), levels(quoted().caretAt("a").apply { increaseListLevel(); decreaseListLevel() }))
    }

    @Test
    fun `formatting below an empty line of an item is kept in Markdown`() {
        val failures = mutableListOf<String>()
        val blocks = listOf("<p>x <b>b</b> \\* &amp;</p>", "<h2>t</h2>", "<p><a href=\"https://a.b\">l</a></p>", "<p><i>c</i> d</p>", "<pre><code>k\n  k</code></pre>")
        val starts = listOf("<br>", "a<p><br></p><p><br></p>", "a<p>b</p><p><br></p>", "<input type=\"checkbox\"> <p></p>")
        for (list in listOf("ul", "ol")) for (start in starts) for (first in blocks) for (second in blocks) {
            // Markdown has no place for an empty line between a text and code, also outside of a list.
            if ("<p>b</p>" in start && "<pre>" in first) continue
            val item = "<$list><li>$start$first$second</li><li>z</li></$list>"
            listOf(item, "<ol><li>o$item</li></ol>", "<ul><li>o<ul><li>o$item</li></ul></li></ul>").forEach { source ->
                val state = html(source)
                val back = RichTextState().setMarkdown(state.toMarkdown())
                if (state.toHtml() != back.toHtml()) failures += "${state.toMarkdown()}\n${state.toHtml()}\n${back.toHtml()}"
            }
        }
        assertEquals("", failures.take(6).joinToString("\n\n", prefix = if (failures.isEmpty()) "" else "${failures.size}\n"))
    }

    @Test
    fun `a copy keeps a block behind a line break in its item`() {
        val html = "<ol><li>a<br>m<p>x</p></li><li>c</li></ol>"
        val state = html(html)
        val copied = "<ol><li>a<p>m</p><p>x</p></li><li>c</li></ol>"
        // A range can start in the middle of an item, and a copy of all of it does not.
        assertEquals(html, state.copy().toHtml())
        assertEquals(state.toRichTextDocument(), state.copy().toRichTextDocument())
        assertEquals(copied, state.toHtml(TextRange(0, state.text().length)))
    }

    @Test
    fun `an item that ends the list around its quote says its number in a document`() {
        val state = html("<ol><li>a<ol><li>n</li></ol></li><li>c</li><li>d</li></ol>")
        state.selection = TextRange(state.text().indexOf('n'), state.text().length)
        state.toggleQuote()
        assertEquals("1. a i. n 1. c 2. d", state.text())
        val numbers = state.toRichTextDocument().blocks.map { (it.type as RichTextBlockType.ListItem).startNumber }
        assertEquals(listOf(null, null, 1, null), numbers)
    }

    @Test
    fun `a list style goes on around a quote in an item`() {
        fun assertStyled(html: String, at: String, text: String) {
            val state = html(html).caretAt(at)
            state.setOrderedListStyleType(OrderedListStyleType.UpperAlpha)
            assertEquals(text, state.text())
            assertEquals(text, html(state.toHtml()).text())
        }
        val quoted = "<ol><li>a<blockquote><p>q</p><ol><li>n</li></ol></blockquote></li><li>c</li></ol>"
        assertStyled(quoted, "a", "A. a q i. n B. c")
        assertStyled(quoted, "c", "A. a q i. n B. c")
        assertStyled(quoted, "n", "1. a q A. n 2. c")
        assertStyled("<ol><li>a<br>m</li><li>c</li></ol>", "c", "A. a m B. c")
        assertStyled("<ol><li>a</li></ol><blockquote><p>q</p></blockquote><ol><li>c</li></ol>", "a", "A. a q 1. c")

        val state = html("<ol><li>a<blockquote><p>q</p></blockquote></li></ol><p>c</p>").caretAt("a")
        state.setOrderedListStyleType(OrderedListStyleType.UpperAlpha)
        state.caretAt("c").toggleOrderedList()
        assertEquals("A. a q B. c", state.text())
        assertEquals("A. a q B. c", html(state.toHtml()).text())
    }

    @Test
    fun `Markdown keeps a block behind a line break in its item`() {
        val state = html("<ol><li>a<br>m<p>x</p></li><li>c</li></ol>")
        assertEquals("1. a\n    m\n    x\n2. c", state.toMarkdown())
        val back = RichTextState().setMarkdown(state.toMarkdown())
        assertEquals(state.text(), back.text())
        assertEquals(listOf(0, 1, 1, 0), back.depths())
        assertEquals("1. a\nm\n\n2. c", html("<ol><li>a<br>m</li><li>c</li></ol>").toMarkdown())
    }

    @Test
    fun `the numbers below items that are turned off start again`() {
        val state = html("<ol><li>aa</li><li>bb<br>mn</li><li>dd</li></ol>").caretAt("n")
        state.type("\n")
        state.selection = TextRange(state.text().indexOf("a"), state.text().indexOf("bb") + 1)
        state.toggleOrderedList()
        assertEquals("aa bb m n 1. dd", state.text())
    }

    @Test
    fun `many lines pasted below a line break in an item stay in it`() {
        val state = html("<ol><li>a<br>x</li><li>c</li></ol>").caretAt("x", 1)
        state.type("1")
        val caret = state.selection.min
        val lines = (2..30).joinToString("") { "\n$it" }
        val text = state.text()
        state.onTextFieldValueChange(TextFieldValue(text.replaceRange(caret, caret, lines), TextRange(caret + lines.length)))
        assertEquals("1. a x1 " + (2..30).joinToString(" ") + " 2. c", state.text())
        assertEquals(listOf(0, 0) + List(29) { 1 } + 0, state.depths())
    }

    @Test
    fun `text of an item is never in an open HTML block of Markdown`() {
        val tag = "&lt;img src=x onerror=alert(1)&gt;"
        val states = listOf(
            html("<ol><li>a<br>&#32;<br>&#32;<p>b</p></li><li>$tag</li></ol>"),
            RichTextState().setRichTextDocument(
                RichTextDocument(
                    listOf(
                        RichTextBlock("a", type = RichTextBlockType.ListItem(ordered = true)),
                        RichTextBlock("h", headingLevel = 1, isLineBreak = true),
                        RichTextBlock(listDepth = 1),
                        RichTextBlock(listDepth = 1),
                        RichTextBlock("<img src=x onerror=alert(1)>", type = RichTextBlockType.ListItem(ordered = true)),
                    ),
                ),
            ),
        )
        states.forEach { state ->
            val lines = state.toMarkdown().lines()
            val item = lines.indexOfLast { "img" in it }
            val lastBreak = lines.take(item).indexOfLast { it.startsWith("<br>") }
            assertTrue("&lt;img" in lines[item] || lastBreak == -1 || lines.subList(lastBreak, item).any { it.isEmpty() }, state.toMarkdown())
        }
    }

    @Test
    fun `a line break in the text of a Markdown item stays in the item`() {
        val state = RichTextState().setMarkdown("1. a<br>b\n2. c")
        assertEquals("1. a b 2. c", state.text())
        assertEquals("1. a b 2. c", RichTextState().setMarkdown(state.toMarkdown()).text())
    }

    @Test
    fun `an empty item below a block does not turn the block into a heading`() {
        val blocks = listOf("<ul><li></li></ul>", "<ol><li></li></ol>").map { "<ul><li>a<p>b</p>$it</li></ul>" }
        blocks.forEach { assertTrue("b\n\n" in html(it).toMarkdown(), html(it).toMarkdown()) }
    }

    @Test
    fun `code as the only content of an item stays in that item`() {
        fun text(html: String) = html(html).text()
        assertEquals("1. a 2.  x 3. c", text("<ol><li>a</li><li><pre>x</pre></li><li>c</li></ol>"))
        assertEquals("1. a 2.  x b 3. c", text("<ol><li>a</li><li><div><pre>x</pre></div><p>b</p></li><li>c</li></ol>"))
        assertEquals("1. a i.  x 2. c", text("<ol><li>a<ol><li><pre>x</pre></li></ol></li><li>c</li></ol>"))
        val code = "<ol><li>a</li><li><br><pre><code>x</code></pre></li><li>c</li></ol>"
        assertEquals(html(code).text(), html(html(code).toHtml()).text())
    }

    @Test
    fun `a changed line below a line break stays in the item`() {
        val html = "<ol><li>a<br>m<p>x</p></li><li>c</li></ol>"
        val typed = html(html).caretAt("m", 1)
        typed.removeTextRange(TextRange(typed.text().indexOf('m'), typed.text().indexOf('m') + 1))
        typed.type("n")
        assertEquals("1. a n x 2. c", typed.text())
        assertEquals(listOf(0, 0, 1, 0), typed.depths())
        assertEquals("<ol><li>a<br>n<p>x</p></li><li>c</li></ol>", typed.toHtml())

        val split = html("<ol><li>a<br>mn<p>x</p></li><li>c</li></ol>").caretAt("n")
        split.type("\n")
        assertEquals("1. a m n x 2. c", split.text())

        val moved = html("<ol><li>z</li><li>a<br>m<p>x</p></li><li>c</li></ol>").caretAt("a")
        moved.increaseListLevel()
        assertEquals("1. z i. a m x 2. c", moved.text())
        assertEquals(listOf(0, 0, 2, 2, 0), moved.depths())
    }

    @Test
    fun `a list typed in a block is nested in the item like one from a button`() {
        fun list(start: RichTextState.() -> Unit) =
            html("<ol><li>a<p>b</p></li><li>c</li></ol>").caretAt("b", 1).apply { type("\n"); start(); type("x") }.toHtml()
        val bullets = "<ol><li>a<p>b</p><ul><li>x</li></ul></li><li>c</li></ol>"
        assertEquals(bullets, list { toggleUnorderedList() })
        assertEquals(bullets, list { type("- ") })
        val numbers = "<ol><li>a<p>b</p><ol><li>x</li></ol></li><li>c</li></ol>"
        assertEquals(numbers, list { toggleOrderedList() })
        assertEquals(numbers, list { type("1. ") })
    }

    @Test
    fun `a block leaves an item that gets a quote of its own`() {
        val state = html("<ul><li>a<p>b</p></li></ul>").caretAt("a")
        state.toggleQuote()
        assertEquals(listOf(0, 0), state.depths())
        assertEquals("<blockquote><ul><li>a</li></ul></blockquote><p>b</p>", state.toHtml())
    }

    @Test
    fun `line breaks in an item keep their place`() {
        val quote = "<ul><li>a<blockquote><ul><li>n<br>m</li></ul></blockquote></li><li>c</li></ul>"
        assertEquals(quote, html(quote).toHtml())
        assertEquals("<ul><li>a<p><br>b</p></li></ul>", html("<ul><li>a<br><br>b</li></ul>").toHtml())
    }

    @Test
    fun `deleting a nested item below a block closes the gap`() {
        val state = html("<ul><li>a<p>b</p><ul><li>n<ul><li>m</li></ul></li></ul></li></ul>")
        state.removeTextRange(TextRange(state.text().indexOf('b') + 1, state.text().indexOf('n') + 1))
        assertEquals("<ul><li>a<p>b</p><ul><li>m</li></ul></li></ul>", state.toHtml())
    }

    @Test
    fun `Markdown text that does not reach the text of an item is below the list`() {
        fun depths(markdown: String) = RichTextState().setMarkdown(markdown).depths()
        assertEquals(listOf(0, 0), depths("- a\n b"))
        assertEquals(listOf(0, 1), depths("- a\n  b"))
        assertEquals(listOf(0, 1), depths("- a\n\tb"))
        assertEquals(listOf(0, 0), depths("1. a\n b"))
        assertEquals(listOf(0, 0), depths("10. a\n   b"))
        assertEquals(listOf(0, 1), depths("1. a\n   b"))
        assertEquals(listOf(0, 0, 1), depths("- a\n  - b\n  c"))
        val state = RichTextState().setRichTextDocument(
            RichTextDocument(listOf(RichTextBlock("a", type = RichTextBlockType.ListItem(ordered = false)), RichTextBlock(" b"))),
        )
        assertEquals(listOf(0, 0), depths(state.toMarkdown()))
    }

    @Test
    fun `huge levels in a document are limited`() {
        val nested = html("<ul><li>a".repeat(150) + "<p>b</p>").toRichTextDocument().blocks
        assertEquals(99, nested.maxOf { (it.type as? RichTextBlockType.ListItem)?.indent ?: 0 })
        assertEquals(100, nested.last().listDepth)

        for (indent in listOf(113025453, Int.MAX_VALUE)) {
            val state = RichTextState().setRichTextDocument(
                RichTextDocument(
                    listOf(
                        RichTextBlock("a", type = RichTextBlockType.ListItem(ordered = false, indent = indent)),
                        RichTextBlock("x", type = RichTextBlockType.CodeBlock(), listDepth = Int.MAX_VALUE),
                        RichTextBlock("b", type = RichTextBlockType.ListItem(ordered = true, indent = indent)),
                    ),
                ),
            )
            val blocks = state.toRichTextDocument().blocks
            assertEquals(99, (blocks[0].type as RichTextBlockType.ListItem).indent)
            assertEquals(100, blocks[1].listDepth)
            assertTrue(state.renderedCodeBlocks.single().indent.value > 0f)
        }
    }
}
