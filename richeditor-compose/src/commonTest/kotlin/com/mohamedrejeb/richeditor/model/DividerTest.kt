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
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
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
    fun `delete behind a divider keeps the format of the line below`() {
        listOf("<h2>b</h2>", "<ul><li>b</li></ul>", "<p style=\"text-align: center;\">b</p>").forEach { below ->
            val behind = html("<p>a</p><hr>$below", caret = 5)
            behind.delete(TextRange(5, 6))
            assertEquals("<p>a</p>$below", behind.toHtml())
            assertEquals(TextRange(2), behind.selection)
            assertConsistent(behind)

            val first = html("<hr>$below", caret = 3)
            first.delete(TextRange(3, 4))
            assertEquals(below, first.toHtml())
        }
        val heading = html("<h2>a</h2><hr><h3>b</h3>", caret = 6)
        heading.backspace()
        assertEquals("<h2>a</h2><h3>b</h3>", heading.toHtml())

        val lists = html("<ol><li>a</li></ol><hr><ol><li>b</li></ol>", caret = 4)
        lists.delete(TextRange(4, 5))
        assertEquals("1. a 2. b", lists.text())
        assertConsistent(lists)
    }

    @Test
    fun `a divider takes nothing from the paragraph it goes before`() {
        val heading = html("<p>x</p><h2>ab</h2>", caret = 2)
        heading.insertDivider()
        assertEquals("<p>x</p><hr><h2>ab</h2>", heading.toHtml())
        assertFalse("#  " in heading.toMarkdown() || "## \\-" in heading.toMarkdown(), heading.toMarkdown())
        heading.selection = TextRange(5)
        heading.addTextAfterSelection("c")
        assertEquals("<p>x</p><hr><p>c</p><h2>ab</h2>", heading.toHtml())

        val lineBreak = html("<p>a<br>b<br>c</p>", caret = 2)
        lineBreak.insertDivider()
        assertEquals("<p>a</p><hr><p>b<br>c</p>", lineBreak.toHtml())
        assertConsistent(lineBreak)

        assertEquals("<hr><p>b</p>", html("<h2><hr>b</h2>").toHtml())
        assertEquals("<p>a</p><hr><p>b</p>", html("<p>a<br><hr>b</p>").toHtml())
    }

    @Test
    fun `a divider that a list item is merged into has no marker`() {
        val state = html("<ul><li>ab</li></ul><hr><p>c</p>")
        state.delete(TextRange(2, 5))
        assertEquals("<hr><p>c</p>", state.toHtml())
        assertEquals("--- c", state.text())
        assertEquals(TextRange(0), state.selection)
        assertConsistent(state)
    }

    @Test
    fun `an editor with one paragraph has no dividers and keeps its text`() {
        val state = RichTextState()
        state.singleParagraphMode = true
        state.setText("abc")
        state.insertDivider()
        state.insertHtml("<hr>", 3)
        assertEquals("<p>abc</p>", state.toHtml())
        state.setHtml("<hr>")
        state.addTextAfterSelection("abc")
        assertEquals("<p>abc</p>", state.toHtml())

        // Set after the content was loaded.
        val late = html("<hr>")
        late.singleParagraphMode = true
        late.addTextAfterSelection("abc")
        assertTrue("abc" in late.toHtml())
        assertTrue("abc" in late.toRichTextDocument().blocks.joinToString { it.text })
    }

    @Test
    fun `a link added beside a divider gets its own line`() {
        val behind = html("<p>a</p><hr><p>b</p>", caret = 5)
        behind.addLink("x", "https://x.com")
        assertEquals("<p>a</p><hr><p><a href=\"https://x.com\">x</a></p><p>b</p>", behind.toHtml().replace(" target=\"_blank\"", ""))
        assertEquals(TextRange(7), behind.selection)
        assertConsistent(behind)

        val before = html("<p>a</p><hr><p>b</p>", caret = 2)
        before.addLink("x", "https://x.com")
        assertEquals("<p>a</p><p><a href=\"https://x.com\">x</a></p><hr><p>b</p>", before.toHtml().replace(" target=\"_blank\"", ""))
        assertConsistent(before)
    }

    @Test
    fun `a divider can be inserted behind a link below code`() {
        val state = html("<pre><code>x</code></pre><p><a href=\"https://a.b\">link</a></p>")
        state.insertDivider()
        assertTrue("<hr>" in state.toHtml())
        state.selection = TextRange(state.text().indexOf("---") + 3)
        state.insertDivider()
        assertEquals(2, Regex("<hr>").findAll(state.toHtml()).count())
    }

    @Test
    fun `a line partly deleted from the divider on keeps its format`() {
        listOf(
            "<h2>%</h2>",
            "<ul><li>%</li></ul>",
            "<ol start=\"2\"><li>%</li></ol>",
            "<p style=\"text-align: center;\">%</p>",
            "<blockquote><p>%</p></blockquote>",
        ).forEach { line ->
            val below = html("<ol><li>a</li></ol><hr>" + line.replace("%", "bcd"))
            below.selection = TextRange(below.text().indexOf("---") + 3, below.text().indexOf("cd"))
            below.removeSelectedText()
            assertEquals("<ol><li>a</li></ol><hr>" + line.replace("%", "cd"), below.toHtml())
            assertEquals(TextRange(below.text().indexOf("cd")), below.selection)
            assertConsistent(below)

            // Typing over the selection is the same delete.
            val typed = html("<hr>" + line.replace("%", "bcd"))
            val text = typed.text()
            typed.onTextFieldValueChange(TextFieldValue(text.replaceRange(3, text.indexOf("cd"), "x"), TextRange(4)))
            assertEquals("<hr>" + line.replace("%", "xcd"), typed.toHtml())

            val above = html(line.replace("%", "bcd") + "<hr><p>a</p>")
            above.removeTextRange(TextRange(above.text().indexOf("cd"), above.text().indexOf("---")))
            assertEquals(line.replace("%", "b") + "<hr><p>a</p>", above.toHtml())
            assertConsistent(above)
        }
    }

    @Test
    fun `deleting the whole line below a divider removes the line`() {
        val state = html("<hr><h2>bcd</h2><hr>")
        state.removeTextRange(TextRange(3, 7))
        assertEquals("<hr><hr>", state.toHtml())
        assertConsistent(state)
    }

    @Test
    fun `a list below keeps its start when text above the divider is deleted`() {
        val state = html("<ol><li>ab</li></ol><hr><ol start=\"2\"><li>c</li></ol>")
        state.delete(TextRange(4, 6))
        assertEquals("<ol><li>a</li></ol><hr><ol start=\"2\"><li>c</li></ol>", state.toHtml())
    }

    @Test
    fun `a dash typed in front of a divider stays there`() {
        for (text in listOf("-", "- x", "--", "x-")) {
            val state = html("<p>a</p><hr><p>b</p>", caret = 2)
            state.addTextAfterSelection(text)
            assertEquals("<p>a</p><p>$text</p><hr><p>b</p>", state.toHtml())
        }
    }

    @Test
    fun `content inserted in front of a divider has no line through it`() {
        listOf("<p>x</p>", "<p>x</p><p>y</p>", "<p>x</p><p>y</p><p>z</p>", "<hr>", "<hr><hr>").forEach { inserted ->
            listOf("<p>a</p><hr><p>b</p>" to 2, "<hr><p>b</p>" to 0, "<p>a</p><hr><p>b</p>" to 5).forEach { (content, position) ->
                val state = html(content)
                state.insertHtml(inserted, position)
                val expected = 1 + Regex("<hr>").findAll(inserted).count()
                val name = "$inserted at $position of $content: ${state.toHtml()}"
                assertEquals(expected, Regex("<hr>").findAll(state.toHtml()).count(), name)
                assertEquals(expected, state.styledRichSpanList.count { it.richSpanStyle is DividerSpanStyle }, name)
                assertConsistent(state)
            }
        }
    }

    @Test
    fun `a divider pasted in front of an item keeps the item`() {
        val state = html("<p>x</p><ul><li>b</li></ul>")
        state.insertHtml("<hr>", 4)
        assertEquals("<p>x</p><hr><ul><li>b</li></ul>", state.toHtml())
        assertConsistent(state)
    }

    @Test
    fun `backspace before a divider removes it`() {
        val state = html("<p>a</p><hr><p>b</p>", caret = 2)
        state.delete(TextRange(1, 2))
        assertEquals("<p>a</p><p>b</p>", state.toHtml())
        assertEquals(TextRange(1), state.selection)
        assertConsistent(state)
    }

    @Test
    fun `items joined by removing a divider have no level gap`() {
        val state = html("<ul><li>a<ul><li>b<ul><li>c</li></ul></li></ul></li></ul>")
        fun levels() = state.richParagraphList.map { (it.type as? ConfigurableListLevel)?.level }
        state.selection = TextRange(state.text().indexOf("c"))
        state.insertDivider()
        state.selection = TextRange(state.text().indexOf("b") + 1)
        state.decreaseListLevel()
        assertEquals(listOf(1, 1, null, 3), levels())

        val lineBreak = state.text().indexOf("---") - 1
        state.selection = TextRange(lineBreak)
        state.delete(TextRange(lineBreak, lineBreak + 1))

        assertEquals(listOf<Int?>(1, 1, 2), levels())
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
    fun `Markdown loads and keeps dividers`() {
        val loaded = RichTextState().setMarkdown("a\n***\nb\n***\n- c\n- d\n***\n# e")
        val html = "<p>a</p><hr><p>b</p><hr><ul><li>c</li><li>d</li></ul><hr><h1>e</h1>"
        assertEquals(html, loaded.toHtml())
        assertEquals(html, RichTextState().setMarkdown(loaded.toMarkdown()).toHtml(), loaded.toMarkdown())
        // Blank lines are empty lines in the editor, so none are added.
        assertEquals("a\n***\nb", html("<p>a</p><hr><p>b</p>").toMarkdown())
        assertEquals("a\n\n---\n\nb", RichTextState().setMarkdown("a\n\n---\n\nb").toMarkdown())
        assertEquals("---", RichTextState().setMarkdown("---").toMarkdown())
        listOf(
            "<hr><p>a</p>", "<p>a</p><hr>", "<p>a</p><hr><hr><p>b</p>", "<ol><li>a</li></ol><hr><ol><li>b</li></ol>",
            "<pre><code>a</code></pre><hr><pre><code>b</code></pre>", "<h2>a</h2><hr><h2>b</h2>",
        ).forEach {
            val state = html(it)
            assertEquals(state.toHtml(), RichTextState().setMarkdown(state.toMarkdown()).toHtml(), state.toMarkdown())
        }
    }

    @Test
    fun `blank lines beside a divider do not grow in Markdown`() {
        var state = html("<p>a</p><br><hr><br><br><p>b</p>")
        val first = state.toMarkdown()
        repeat(3) { state = RichTextState().setMarkdown(state.toMarkdown()) }
        assertEquals(1, Regex("<hr>").findAll(state.toHtml()).count(), first)
        assertEquals(RichTextState().setMarkdown(first).toHtml(), state.toHtml(), first)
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

    @Test
    fun `Markdown keeps items below a divider as items`() {
        val state = html("<ul><li>a<ul><li>bc</li></ul></li></ul>")
        state.selection = TextRange(state.text().indexOf('c'))
        state.insertDivider()
        assertEquals("- a\n    - b\n***\n- c", state.toMarkdown())
        assertEquals("<ul><li>a<ul><li>b</li></ul></li></ul><hr><ul><li>c</li></ul>", RichTextState().setMarkdown(state.toMarkdown()).toHtml())
    }

    @Test
    fun `items on both sides of a divider are not nested together`() {
        val state = html("<ul><li>a</li><li>b</li></ul><hr><ul><li>c</li></ul>")
        val html = state.toHtml()
        state.selection = TextRange(state.text().indexOf('b'), state.text().indexOf('c') + 1)
        assertFalse(state.canIncreaseListLevel)
        state.increaseListLevel()
        assertEquals(html, state.toHtml())
    }

    @Test
    fun `a paste over the start of the line below a divider stays on that line`() {
        val state = html("<p>a</p><hr><p>bcd</p>")
        state.selection = TextRange(5, 7)
        state.handleRecognizedPaste("x")
        assertEquals("<p>a</p><hr><p>xcd</p>", state.toHtml())
        assertEquals(state.text().indexOf('x') + 1, state.selection.min)
        assertConsistent(state)
    }

    @Test
    fun `deleting only a selected line break beside a divider removes the divider`() {
        listOf(TextRange(5, 6), TextRange(1, 2)).forEach { lineBreak ->
            val state = html("<p>a</p><hr><p>b</p>")
            state.selection = lineBreak
            state.delete(lineBreak)
            assertEquals("<p>a</p><p>b</p>", state.toHtml())
            assertConsistent(state)
            state.history.undo()
            assertEquals("<p>a</p><hr><p>b</p>", state.toHtml())
        }
    }

    @Test
    fun `content inserted inside a divider leaves it whole`() {
        for (position in 2..5) {
            val state = html("<p>a</p><hr><p>b</p>")
            state.insertHtml("<p>x</p>", position)
            assertEquals(1, Regex("<hr>").findAll(state.toHtml()).count())
            assertTrue("--" !in state.toHtml(), state.toHtml())
            assertEquals(1, Regex("---").findAll(state.text()).count())
            assertConsistent(state)
        }
    }

    @Test
    fun `a highlight with a text color does not show the text of a divider`() {
        val state = html("<p>a</p><hr><p>b</p>")
        val highlight = RichTextHighlight(TextRange(0, state.text().length), SpanStyle(color = Color.Red))
        val styles = state.annotatedString.withHighlights(listOf(highlight)).spanStyles
        assertEquals(Color.Transparent, styles.last { it.start <= 2 && it.end >= 5 }.item.color)
        assertEquals(Color.Red, styles.last { it.start <= 0 && it.end >= 1 }.item.color)
    }

    private fun RichTextState.type(text: String) = text.forEach { addTextAfterSelection(it.toString()) }

    @Test
    fun `text typed over a whole item beside a divider stays together`() {
        fun typeOver(html: String, from: String, end: Int) = html(html).let { state ->
            val start = state.text().indexOf(from)
            state.selection = TextRange(start, start + end)
            state.delete(state.selection)
            state.type("xyz")
            assertConsistent(state)
            state.toHtml()
        }
        assertEquals("<p>xyz</p><hr><p>c</p>", typeOver("<ul><li>ab</li></ul><hr><p>c</p>", "ab", 3))
        assertEquals("<p>q</p><p>xyz</p><hr><p>c</p>", typeOver("<p>q</p><ul><li>ab</li></ul><hr><p>c</p>", "ab", 3))
        assertEquals("<p>xyz</p><hr><p>c</p>", typeOver("<ol start=\"10\"><li>ab</li></ol><hr><p>c</p>", "ab", 3))
        assertEquals("<hr><p>xyzf</p>", typeOver("<hr><ul><li>bcd</li></ul><p>ef</p>", " • bcd", 8))
        assertEquals("<p>xyzc</p>", typeOver("<ol start=\"10\"><li>ab</li></ol><p>c</p>", "ab", 3))
        assertEquals("<ul><li>xyzd</li></ul>", typeOver("<ol start=\"10\"><li>ab</li></ol><ul><li>cd</li></ul>", "ab", 6))
        assertEquals("<ul><li>xyzcd</li></ul>", typeOver("<ul><li>ab</li><li>cd</li></ul>", "ab", 3))
    }

    @Test
    fun `a paste over a whole item beside a divider takes its place`() {
        fun pasteOver(html: String, from: String, length: Int, pasted: String) = html(html).let { state ->
            val start = state.text().indexOf(from)
            state.selection = TextRange(start, start + length)
            state.handleRecognizedPaste(pasted)
            assertConsistent(state)
            state.toHtml()
        }
        assertEquals("<p>xyz</p><hr><p>c</p>", pasteOver("<ul><li>ab</li></ul><hr><p>c</p>", "ab", 3, "xyz"))
        assertEquals("<p><b>xyz</b></p><hr><p>c</p>", pasteOver("<ol start=\"10\"><li>ab</li></ol><hr><p>c</p>", "ab", 3, "<b>xyz</b>"))
        assertEquals("<p>xyzc</p>", pasteOver("<ol start=\"10\"><li>ab</li></ol><p>c</p>", "ab", 3, "xyz"))
    }

    @Test
    fun `a divider above a whole list keeps its start number`() {
        val state = html("<ol start=\"5\"><li>ab</li><li>c</li></ol>")
        state.selection = TextRange(state.text().indexOf('a'))
        state.insertDivider()
        assertEquals("<hr><ol start=\"5\"><li>ab</li><li>c</li></ol>", state.toHtml())
        assertConsistent(state)

        val second = html("<ol start=\"5\"><li>ab</li><li>c</li></ol>")
        second.selection = TextRange(second.text().indexOf('c'))
        second.insertDivider()
        assertEquals("<ol start=\"5\"><li>ab</li></ol><hr><ol><li>c</li></ol>", second.toHtml())
    }

    @Test
    fun `deleting the first item from its marker on keeps the item below`() {
        // Kotlin JS reads a negative index of startsWith as 0, so this threw there and nowhere else.
        for (start in 0..1) {
            val state = html("<ul><li>ab</li><li>cd</li></ul>")
            state.removeTextRange(TextRange(start, 5))
            assertTrue("cd" in state.text(), state.text())
            assertTrue(state.selection.max <= state.text().indexOf('c'), "${state.selection}")
            assertConsistent(state)
        }
    }

    @Test
    fun `the toolbar knows the quote right behind a divider`() {
        val state = html("<blockquote><p>a</p><hr></blockquote><p>b</p>")
        state.selection = TextRange(5)
        assertTrue(state.isQuote)
    }

    @Test
    fun `content inserted inside a token leaves it whole`() {
        val state = html("<p>a <span data-trigger=\"mention\" data-id=\"1\">@name</span> b</p>")
        val token = state.text().indexOf('@')
        state.insertHtml("<b>x</b>", token + 2)
        assertTrue("@name" in state.text(), state.text())
        assertEquals("a x@name b", state.text())
    }

    @Test
    fun `a repeated character takes the style at the caret`() {
        val state = html("<p><b>ba</b>ac</p>")
        state.selection = TextRange(2)
        state.onTextFieldValueChange(TextFieldValue("baaac", TextRange(3)))
        assertEquals("<p><b>baa</b>ac</p>", state.toHtml())
    }

    @Test
    fun `blocks inserted beside a divider keep their format`() {
        listOf(
            "<ul><li>x</li><li>y</li></ul>", "<ul><li>x</li></ul>", "<h2>x</h2>", "<h2>x</h2><p>y</p>",
            "<pre><code>x</code></pre>", "<blockquote><p>x</p></blockquote>", "<p>x</p>", "<ol start=\"3\"><li>x</li><li>y</li></ol>",
        ).forEach { block ->
            for (isAbove in listOf(true, false)) {
                val state = html("<p>a</p><hr><p>b</p>", caret = if (isAbove) 2 else 5)
                state.insertHtmlAfterSelection(block)
                val expected = if (isAbove) "<p>a</p>$block<hr><p>b</p>" else "<p>a</p><hr>$block<p>b</p>"
                assertEquals(RichTextState().setHtml(expected).toHtml(), state.toHtml())
                assertConsistent(state)
                val last = if ('y' in block) 'y' else 'x'
                assertEquals(TextRange(state.text().indexOf(last) + 1), state.selection, "$block $isAbove")

                state.addTextAfterSelection("z")
                assertTrue("${last}z" in state.text(), state.text())
                state.history.undo()
                state.history.undo()
                assertEquals("<p>a</p><hr><p>b</p>", state.toHtml())
            }
        }
    }

    @Test
    fun `a paste beside the divider that starts a quote stays in the quote`() {
        for (caret in listOf(2, 5)) {
            val state = html("<p>a</p><blockquote><hr><p>b</p></blockquote>", caret = caret)
            state.insertHtmlAfterSelection("<h2>x</h2>")
            val quote = if (caret == 2) "<h2>x</h2><hr><p>b</p>" else "<hr><h2>x</h2><p>b</p>"
            assertEquals("<p>a</p><blockquote>$quote</blockquote>", state.toHtml())
            assertConsistent(state)
        }
    }

    @Test
    fun `a divider inserted beside a divider adds only that line`() {
        for (caret in listOf(2, 5)) {
            val state = html("<p>a</p><hr><p>b</p>", caret = caret)
            state.insertHtmlAfterSelection("<hr>")
            assertEquals("<p>a</p><hr><hr><p>b</p>", state.toHtml())
            assertConsistent(state)
        }
    }
}
