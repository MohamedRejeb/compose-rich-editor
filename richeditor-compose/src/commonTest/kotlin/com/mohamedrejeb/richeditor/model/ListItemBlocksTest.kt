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
    fun `a block starts below the text of its item`() {
        val state = html("<ul><li>a<p>b</p><ul><li>c<pre><code>d</code></pre></li></ul></li></ul>")
        val indents = state.annotatedString.paragraphStyles.map { it.item.textIndent?.restLine }
        assertEquals(indents[0], indents[1])
        assertEquals(indents[1], state.annotatedString.paragraphStyles[1].item.textIndent?.firstLine)
        assertEquals(indents[2], state.renderedCodeBlocks.single().indent)
    }
}
