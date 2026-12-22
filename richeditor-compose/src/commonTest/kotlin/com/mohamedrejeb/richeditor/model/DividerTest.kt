package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class DividerTest {

    private fun RichTextState.text() = annotatedString.text

    private fun html(html: String, caret: Int? = null) = RichTextState().setHtml(html).also { state ->
        state.selection = TextRange(caret ?: state.text().length)
        state.history.clear()
    }

    private fun RichTextState.delete(range: TextRange) = onTextFieldValueChange(
        TextFieldValue(text().removeRange(range.min, range.max), TextRange(range.min)),
    )

    private fun RichTextState.backspace() = delete(TextRange(selection.min - 1, selection.min))

    private fun assertConsistent(state: RichTextState) {
        assertEquals(state.text(), state.textFieldValue.text)
        assertEquals(state.richParagraphList.size, state.annotatedString.paragraphStyles.size)
        assertEquals(state.toHtml(), RichTextState().setHtml(state.toHtml()).toHtml())
    }

    @Test
    fun `a divider goes below the caret and takes one undo step`() {
        val state = html("<p>a</p><p>b</p>", caret = 1)

        state.insertDivider()

        assertEquals("<p>a</p><hr><p><br></p><p>b</p>", state.toHtml())
        state.addTextAfterSelection("c")
        assertEquals("<p>a</p><hr><p>c</p><p>b</p>", state.toHtml())
        state.history.undo()
        state.history.undo()
        assertEquals("<p>a</p><p>b</p>", state.toHtml())
        assertFalse(state.history.canUndo)
        assertConsistent(state)
    }

    @Test
    fun `a divider splits the paragraph at the caret`() {
        val state = html("<ul><li>ab</li></ul>", caret = 3)
        state.insertDivider()
        assertEquals("<ul><li>a</li></ul><hr><ul><li>b</li></ul>", state.toHtml())
        assertConsistent(state)

        val heading = html("<h2>ab</h2>", caret = 1)
        heading.insertDivider()
        assertEquals("<h2>a</h2><hr><h2>b</h2>", heading.toHtml())
    }

    @Test
    fun `a divider at the start of a paragraph goes above it`() {
        val state = html("<p>a</p><p>b</p>", caret = 2)
        state.insertDivider()
        assertEquals("<p>a</p><hr><p>b</p>", state.toHtml())

        val empty = RichTextState()
        empty.insertDivider()
        empty.addTextAfterSelection("a")
        assertEquals("<hr><p>a</p>", empty.toHtml())
    }

    @Test
    fun `a divider stays in the quote`() {
        val state = html("<blockquote><p>ab</p></blockquote>", caret = 1)
        state.insertDivider()
        assertEquals("<blockquote><p>a</p><hr><p>b</p></blockquote>", state.toHtml())
        assertConsistent(state)
    }

    @Test
    fun `no divider in code or without the feature or in one paragraph`() {
        val code = html("<pre><code>ab</code></pre>", caret = 1)
        code.insertDivider()
        assertEquals("<pre><code>ab</code></pre>", code.toHtml())

        val off = RichTextState()
        off.config.features = RichTextFeature.All - RichTextFeature.Divider
        off.setHtml("<p>a</p><hr><p>b</p>")
        off.insertDivider()
        assertFalse("<hr>" in off.toHtml())
    }

    @Test
    fun `backspace below a divider removes it`() {
        val state = html("<p>a</p><hr><p>b</p>", caret = 6)
        state.backspace()
        assertEquals("<p>a</p><p>b</p>", state.toHtml())
        assertEquals(TextRange(2), state.selection)
        assertConsistent(state)
        state.history.undo()
        assertEquals("<p>a</p><hr><p>b</p>", state.toHtml())
    }

    @Test
    fun `delete above a divider removes it`() {
        val state = html("<p>a</p><hr><p>b</p>", caret = 1)
        state.delete(TextRange(1, 2))
        assertEquals("<p>a</p><p>b</p>", state.toHtml())
        assertConsistent(state)
    }

    @Test
    fun `backspace behind the divider removes all of it`() {
        val state = html("<p>a</p><hr><p>b</p>", caret = 5)
        state.backspace()
        assertEquals("<p>a</p><p><br></p><p>b</p>", state.toHtml())
        assertConsistent(state)
    }

    @Test
    fun `text typed beside a divider gets its own line`() {
        val behind = html("<p>a</p><hr><p>b</p>", caret = 5)
        behind.addTextAfterSelection("c")
        assertEquals("<p>a</p><hr><p>c</p><p>b</p>", behind.toHtml())
        assertEquals(TextRange(7), behind.selection)
        assertConsistent(behind)

        val before = html("<p>a</p><hr><p>b</p>", caret = 2)
        before.addTextAfterSelection("c")
        assertEquals("<p>a</p><p>c</p><hr><p>b</p>", before.toHtml())
        assertEquals(TextRange(3), before.selection)
        assertConsistent(before)
    }

    @Test
    fun `enter beside a divider adds a line`() {
        val behind = html("<p>a</p><hr><p>b</p>", caret = 5)
        behind.addTextAfterSelection("\n")
        behind.addTextAfterSelection("c")
        assertEquals("<p>a</p><hr><p>c</p><p>b</p>", behind.toHtml())

        val before = html("<p>a</p><hr><p>b</p>", caret = 2)
        before.addTextAfterSelection("\n")
        assertEquals("<p>a</p><p><br></p><hr><p>b</p>", before.toHtml())
        assertConsistent(before)
    }

    @Test
    fun `replacing a selection that ends at a divider keeps the divider`() {
        val state = html("<p>ab</p><hr><p>c</p>")
        state.delete(TextRange(1, 3))
        assertEquals("<p>a</p><hr><p>c</p>", state.toHtml())
        assertConsistent(state)
    }

    @Test
    fun `items below a divider keep their numbers`() {
        val state = html("<ol><li>ab</li></ol><hr><ol><li>c</li><li>d</li></ol>")
        assertEquals("1. ab --- 1. c 2. d", state.text())
        state.delete(TextRange(4, 6))
        assertEquals("1. a --- 1. c 2. d", state.text())
        assertConsistent(state)

        val started = html("<ol start=\"5\"><li>ab</li><li>c</li></ol>", caret = 4)
        started.insertDivider()
        assertEquals("<ol start=\"5\"><li>a</li></ol><hr><ol><li>b</li><li>c</li></ol>", started.toHtml())
    }

    @Test
    fun `styles pass a divider by and can be taken off again`() {
        val changes = listOf<RichTextState.() -> Unit>(
            { toggleUnorderedList() },
            { toggleOrderedList() },
            { toggleTaskList() },
            { toggleCodeSpan() },
            { toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)) },
            { toggleParagraphStyle(ParagraphStyle(textAlign = TextAlign.Center)) },
        )
        changes.forEachIndexed { index, change ->
            val state = html("<p>a</p><hr><p>b</p>")
            state.selection = TextRange(0, 7)
            state.change()
            assertTrue(state.toHtml() != "<p>a</p><hr><p>b</p>", "$index")
            assertEquals(1, Regex("<hr>").findAll(state.toHtml()).count(), "$index: ${state.toHtml()}")
            assertConsistent(state)
            state.selection = TextRange(0, state.text().length)
            state.change()
            assertEquals("<p>a</p><hr><p>b</p>", state.toHtml(), "$index")
        }
    }

    @Test
    fun `a divider alone takes no style`() {
        val state = html("<p>a</p><hr><p>b</p>", caret = 5)
        state.toggleUnorderedList()
        state.setHeadingStyle(HeadingStyle.H1)
        state.addParagraphStyle(ParagraphStyle(textAlign = TextAlign.Center))
        assertEquals("<p>a</p><hr><p>b</p>", state.toHtml())
        val divider = state.toRichTextDocument().blocks[1]
        assertEquals(RichTextBlockType.Divider, divider.type)
        assertEquals("", divider.text)
    }

    @Test
    fun `dividers in HTML are read where they are`() {
        listOf(
            "<hr>",
            "<hr><hr>",
            "<p>a</p><hr><p>b</p>",
            "<ul><li>a</li></ul><hr><ul><li>b</li></ul>",
            "<blockquote><hr></blockquote>",
            "<h1>a</h1><hr><pre><code>b</code></pre>",
        ).forEach { assertEquals(it, html(it).toHtml()) }

        assertEquals("<p>a</p><hr><p>b</p>", html("<p>a<hr>b</p>").toHtml())
        assertEquals("<p>a</p><hr><p>b</p>", html("<p>a</p>\n<hr/>\nb").toHtml())
        assertEquals("<p>a</p><hr><p>b</p>", html("<div>a<hr class=\"x\">b</div>").toHtml())
        assertEquals("<p>a</p><hr><h2>b</h2>", html("<p>a</p><hr><h2>b</h2>").toHtml())
        assertEquals("<p>a</p><hr><p>b</p>", html("<p>a</p><hr style=\"text-align: center\"><p>b</p>").toHtml())
    }

    @Test
    fun `the document and JSON keep dividers`() {
        val state = html("<p>a</p><hr><blockquote><p>b</p><hr></blockquote>")
        val document = state.toRichTextDocument()
        assertEquals(state.toHtml(), RichTextState().setRichTextDocument(document).toHtml())
        assertEquals(document, RichTextState().setRichTextDocument(document).toRichTextDocument())
    }

    @Test
    fun `Markdown keeps the line and the text around it`() {
        val state = html("<p>a</p><hr><p>b</p>")
        val back = RichTextState().setMarkdown(state.toMarkdown())
        assertTrue(back.toHtml().startsWith("<p>a</p>"), state.toMarkdown() + " => " + back.toHtml())
    }

    @Test
    fun `text pasted beside a divider gets its own line`() {
        val state = html("<p>a</p><hr><p>b</p>", caret = 5)
        state.insertHtml("<p>c</p>", 5)
        assertEquals(1, Regex("<hr>").findAll(state.toHtml()).count())
        assertConsistent(state)
        state.insertHtml("<hr>", 1)
        assertEquals(2, Regex("<hr>").findAll(state.toHtml()).count())
        assertConsistent(state)
    }

    @Test
    fun `a copy keeps the color`() {
        val state = RichTextState()
        state.config.dividerColor = Color.Red
        assertEquals(Color.Red, state.copy().config.dividerColor)
    }
}
