package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.paragraph.RenderedQuote
import com.mohamedrejeb.richeditor.paragraph.between
import com.mohamedrejeb.richeditor.paragraph.type.ListMarkerStyleBehavior
import com.mohamedrejeb.richeditor.ui.QuoteStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class QuoteTest {

    private fun RichTextState.depths() = richParagraphList.map { it.quote?.depth ?: 0 }

    private fun RichTextState.text() = annotatedString.text

    private fun quoted(vararg text: String) =
        RichTextState().setHtml(text.joinToString("") { if (it.startsWith(">")) "<blockquote><p>${it.drop(1)}</p></blockquote>" else "<p>$it</p>" })

    private fun RichTextState.type(text: String) = text.forEach { addTextAfterSelection(it.toString()) }

    private fun RichTextState.backspace() {
        val caret = selection.min
        onTextFieldValueChange(
            TextFieldValue(text().removeRange(caret - 1, caret), TextRange(caret - 1)),
        )
    }

    @Test
    fun `a code block goes into a quote and out of it as a whole`() {
        val state = RichTextState().setHtml("<p>x</p><pre><code>a\nb\nc</code></pre><pre><code>d</code></pre>")
        state.selection = TextRange(state.text().indexOf('b'))

        state.toggleQuote()
        assertEquals(listOf(0, 1, 1, 1, 0), state.depths())
        state.toggleQuote()
        assertEquals(listOf(0, 0, 0, 0, 0), state.depths())

        state.addQuote()
        state.selection = TextRange(state.text().indexOf('a'))
        state.backspace()
        assertEquals(listOf(0, 0, 0, 0, 0), state.depths())
    }

    @Test
    fun `adding or removing a quote that changes nothing is no undo step`() {
        val state = quoted(">a", "b")
        state.history.clear()

        state.selection = TextRange(0)
        state.addQuote()
        state.selection = TextRange(state.text().length)
        state.removeQuote()

        assertFalse(state.history.canUndo)
        assertEquals(listOf(1, 0), state.depths())
    }

    @Test
    fun `the marker of a quoted item has the color of the quote`() {
        val state = RichTextState()
        state.config.quoteStyle = QuoteStyle(textColor = Color.Red)
        val html = "<blockquote><ul><li>a</li></ul></blockquote><ul><li>b</li></ul>"
        fun colors() = listOf("a", "b").map { text ->
            val marker = state.text().indexOf(text) - 2
            state.annotatedString.spanStyles.filter { marker >= it.start && marker < it.end }
                .mapNotNull { style -> style.item.color.takeIf { it != Color.Unspecified } }.lastOrNull()
        }

        state.setHtml(html)
        assertEquals(listOf(Color.Red, null), colors())
        state.config.listMarkerStyleBehavior = ListMarkerStyleBehavior.AlwaysDefault
        assertEquals(listOf(null, null), colors())
    }

    @Test
    fun `without the feature an item below a quote keeps its number`() {
        val html = "<ol><li>a<blockquote><ol><li>q</li></ol><p>x</p></blockquote></li><li>b</li></ol>"
        val withQuotes = RichTextState().setHtml(html)
        assertEquals("2", withQuotes.text().substringBefore(". b").last().toString())

        val state = RichTextState()
        state.config.features = RichTextFeature.All - RichTextFeature.Quote
        assertEquals("2", state.setHtml(html).text().substringBefore(". b").last().toString())
        assertEquals("2", state.setRichTextDocument(withQuotes.toRichTextDocument()).text().substringBefore(". b").last().toString())
    }

    /** Lists count on, start again or go on around a quote. What reads and what writes have to agree on it. */
    @Test
    fun `numbers stay the same in every short mix of lists and quotes`() {
        val item = RichTextBlockType.ListItem(ordered = true)
        val nested = RichTextBlockType.ListItem(ordered = true, indent = 1)
        val kinds = listOf(
            RichTextBlock("p"),
            RichTextBlock("i", item),
            RichTextBlock("p", quote = RichTextQuote()),
            RichTextBlock("i", item, quote = RichTextQuote()),
            RichTextBlock("n", nested, quote = RichTextQuote()),
        )
        val failures = mutableListOf<String>()

        fun check(blocks: List<RichTextBlock>) {
            val state = RichTextState().setRichTextDocument(RichTextDocument(blocks))
            val text = state.text()
            val other = mapOf(
                "document" to RichTextState().setRichTextDocument(state.toRichTextDocument()).text(),
                "HTML" to RichTextState().setHtml(state.toHtml()).text(),
            )
            other.forEach { (name, otherText) -> if (otherText != text) failures += "$name: $text -> $otherText for ${state.depths()}" }
        }

        fun build(blocks: List<RichTextBlock>, length: Int) {
            if (blocks.size == length) check(blocks) else kinds.forEach { build(blocks + it, length) }
        }
        build(emptyList(), length = 5)

        assertEquals(emptyList(), failures.take(10), "${failures.size} failures")
    }

    @Test
    fun `a list below a paragraph below a quoted list starts again`() {
        val html = "<ol><li>a<blockquote><ol><li>b</li></ol><p>p</p></blockquote></li></ol><p>P</p><ol><li>c</li></ol>"
        val state = RichTextState().setHtml(html)
        assertTrue(state.text().endsWith("1. c"), state.text())

        assertEquals(state.text(), RichTextState().setRichTextDocument(state.toRichTextDocument()).text())
    }

    @Test
    fun `a quote that starts below a nested one numbers its own list`() {
        val item = RichTextBlockType.ListItem(ordered = true)
        val state = RichTextState().setRichTextDocument(
            RichTextDocument(
                listOf(
                    RichTextBlock("a", item, quote = RichTextQuote()),
                    RichTextBlock("x", item.copy(indent = 1), quote = RichTextQuote(depth = 2)),
                    RichTextBlock("c", item, quote = RichTextQuote(isQuoteStart = true)),
                ),
            ),
        )
        assertTrue(state.text().endsWith("1. c"), state.text())
    }

    @Test
    fun `toggle puts the selected paragraphs in a quote and back in one undo step`() {
        val state = RichTextState().setText("a\nb\nc")
        state.history.clear()
        state.selection = TextRange(2, 5)

        state.toggleQuote()

        assertEquals(listOf(0, 1, 1), state.depths())
        assertTrue(state.isQuote)
        assertEquals(TextRange(2, 5), state.selection)
        assertEquals("<p>a</p><blockquote><p>b</p><p>c</p></blockquote>", state.toHtml())

        state.history.undo()
        assertEquals(listOf(0, 0, 0), state.depths())
        assertFalse(state.history.canUndo)
        state.history.redo()
        state.selection = TextRange(2, 5)

        state.toggleQuote()
        assertEquals(listOf(0, 0, 0), state.depths())
        assertFalse(state.isQuote)
    }

    @Test
    fun `a paragraph below a quote joins it`() {
        val state = RichTextState().setHtml(alertHtml + "<p>b</p>")
        state.selection = TextRange(state.text().length)

        state.addQuote()

        assertEquals(RichTextQuote(alert = RichTextAlert.Note), state.richParagraphList[1].quote)
        assertEquals(alertHtml.removeSuffix("</div>") + "<p>b</p></div>", state.toHtml())
    }

    @Test
    fun `lists start again at the edges of a quote`() {
        val state = RichTextState().setHtml("<ol><li>a</li><li>b</li><li>c</li></ol>")
        state.selection = TextRange(state.text().indexOf("b"))

        state.addQuote()
        assertEquals("1. a 1. b 1. c", state.text())
        assertTrue(state.isOrderedList)
        assertEquals("1. a 1. b 1. c", RichTextState().setHtml(state.toHtml()).text())

        state.removeQuote()
        assertEquals("1. a 2. b 3. c", state.text())
    }

    @Test
    fun `an ordered list right after a quoted one starts at 1`() {
        val state = RichTextState().setHtml(
            "<blockquote><ol><li>a</li><li>b</li></ol></blockquote><ol><li>c</li><li>d</li></ol>"
        )
        assertEquals("1. a 2. b 1. c 2. d", state.text())

        val again = RichTextState().setRichTextDocument(state.toRichTextDocument())
        assertEquals("1. a 2. b 1. c 2. d", again.text())
        state.selection = TextRange(state.text().length)
        state.type("\n")
        assertEquals("1. a 2. b 1. c 2. d 3. ", state.text())
    }

    @Test
    fun `Enter goes on in the quote and leaves it from an empty line`() {
        val state = quoted(">a")
        state.selection = TextRange(1)

        state.type("\n")
        assertEquals(listOf(1, 1), state.depths())

        state.type("\n")
        assertEquals(listOf(1, 0), state.depths())
        assertEquals("a ", state.text())
        assertFalse(state.isQuote)

        state.type("b")
        assertEquals("<blockquote><p>a</p></blockquote><p>b</p>", state.toHtml())
    }

    @Test
    fun `Enter on an empty line in the middle splits the quote`() {
        val state = RichTextState().setHtml("<blockquote><p>a</p><p></p><p>b</p></blockquote>")
        state.selection = TextRange(2)

        state.type("\n")

        assertEquals(listOf(1, 0, 1), state.depths())
        assertEquals("a  b", state.text())
    }

    @Test
    fun `Enter leaves the list in a quote first`() {
        val state = RichTextState().setHtml("<blockquote><ul><li>a</li></ul></blockquote>")
        state.selection = TextRange(state.text().length)

        state.type("\n\n")
        assertEquals(listOf(1, 1), state.depths())
        assertFalse(state.isList)

        state.type("\n")
        assertEquals(listOf(1, 0), state.depths())
    }

    @Test
    fun `Backspace at the start of a quote leaves it and keeps the line`() {
        val state = quoted("a", ">b", "c")
        state.selection = TextRange(2)

        state.backspace()
        assertEquals(listOf(0, 0, 0), state.depths())
        assertEquals("a b c", state.text())
        assertEquals(TextRange(2), state.selection)

        state.backspace()
        assertEquals("ab c", state.text())
    }

    @Test
    fun `Backspace inside a quote joins two lines`() {
        val state = RichTextState().setHtml("<blockquote><p>a</p><p>b</p></blockquote>")
        state.selection = TextRange(2)

        state.backspace()

        assertEquals("<blockquote><p>ab</p></blockquote>", state.toHtml())
    }

    @Test
    fun `the typed marker starts a quote when the shortcut is on`() {
        val off = RichTextState()
        off.type("> a")
        assertEquals("> a", off.text())

        val state = RichTextState().apply { config.quoteTypingShortcutsEnabled = true }
        state.type("> ")
        assertEquals(listOf(1), state.depths())
        assertEquals("", state.text())
        state.type("a")
        assertEquals("<blockquote><p>a</p></blockquote>", state.toHtml())
    }

    @Test
    fun `an editor without quotes has none`() {
        val state = RichTextState().apply { config.features = RichTextFeature.All - RichTextFeature.Quote }
        state.setHtml("<blockquote><p>a</p></blockquote>")
        assertEquals(listOf(0), state.depths())
        state.addQuote()
        assertEquals(listOf(0), state.depths())
    }

    @Test
    fun `pasted text stays in the quote it lands in`() {
        val state = quoted(">ab")
        state.insertHtml("<p>1</p><p>2</p>", position = 1)

        assertEquals("<blockquote><p>a1</p><p>2b</p></blockquote>", state.toHtml())
    }

    @Test
    fun `a copied quote is pasted as a quote`() {
        val state = RichTextState()
        state.insertHtml(quoted(">a", ">b").toHtml(), position = 0)

        assertEquals("<blockquote><p>a</p></blockquote><blockquote><p>b</p></blockquote>", state.toHtml())
    }

    @Test
    fun `HTML keeps every kind of quote`() {
        listOf(
            "<blockquote><p>a</p></blockquote>",
            "<blockquote><p>a</p></blockquote><blockquote><p>b</p></blockquote>",
            "<blockquote><p>a</p><blockquote><p>b</p></blockquote><p>c</p></blockquote>",
            "<blockquote><p>a</p><blockquote><p>b</p></blockquote><blockquote><p>c</p></blockquote></blockquote>",
            "<blockquote><blockquote><p>b</p></blockquote></blockquote><p>c</p>",
            "<blockquote><h2>a</h2><ul><li>b<ol><li>c</li></ol></li></ul><pre><code>d</code></pre></blockquote><pre><code>e</code></pre>",
            "<blockquote><p>a<br>b</p></blockquote><p>c<br>d</p>",
            "<ol><li>a</li></ol><blockquote><ol><li>b</li></ol></blockquote><p>c</p>",
            alertHtml,
            alertHtml + "<blockquote><p>a</p></blockquote>",
            "<blockquote>$alertHtml<p>b</p></blockquote>",
            alertHtml.removeSuffix("</div>") + "<blockquote><p>b</p></blockquote><p>c</p></div>",
        ).forEach { html ->
            val state = RichTextState().setHtml(html)
            assertEquals(html, state.toHtml())
            val document = state.toRichTextDocument()
            val again = RichTextState().setRichTextDocument(document)
            assertEquals(html, again.toHtml())
            assertEquals(document, again.toRichTextDocument())
        }
    }

    @Test
    fun `HTML without paragraphs in the quote is read`() {
        assertEquals("<blockquote><p>a</p></blockquote><p>b</p>", RichTextState().setHtml("<blockquote>a</blockquote>b").toHtml())
    }

    @Test
    fun `a very deep quote is kept to a limit`() {
        val html = "<blockquote>".repeat(5_000) + "a" + "</blockquote>".repeat(5_000)
        assertEquals(listOf(100), RichTextState().setHtml(html).depths())
        val document = RichTextDocument(listOf(RichTextBlock("a", quote = RichTextQuote(depth = Int.MAX_VALUE))))
        val state = RichTextState().setRichTextDocument(document)
        assertEquals(document, state.toRichTextDocument())
        assertEquals(100, state.toHtml().split("<blockquote>").size - 1)
    }

    @Test
    fun `a list goes on after a quote in one of its items`() {
        fun item(text: String, indent: Int = 0) =
            RichTextBlock(text, type = RichTextBlockType.ListItem(ordered = true, indent = indent))
        val document = RichTextDocument(
            listOf(
                item("a"),
                RichTextBlock("q", quote = RichTextQuote(), listDepth = 1),
                item("b"),
                item("r", indent = 1).copy(quote = RichTextQuote()),
                item("c"),
                item("s").copy(quote = RichTextQuote()),
                item("d"),
            ),
        )
        val state = RichTextState().setRichTextDocument(document)
        assertEquals("1. a q 2. b i. r 3. c 1. s 1. d", state.text())
    }

    @Test
    fun `items below a changed line break in a quote are numbered`() {
        val html = "<ol><li>a</li><li>b<br>c</li><li>d</li></ol>"
        fun state(html: String, caretBefore: String) =
            RichTextState().setHtml(html).apply { selection = TextRange(text().indexOf(caretBefore)) }

        val added = state(html, "b").apply { toggleQuote() }
        assertEquals("1. a 1. b c 1. d", added.text())
        assertEquals(added.text(), RichTextState().setHtml(added.toHtml()).text())

        val left = state("<blockquote>$html</blockquote>", "c").apply {
            removeTextRange(TextRange(selection.min, selection.min + 1))
            type(" ")
            selection = TextRange(selection.min - 1)
            type("\n")
        }
        assertEquals(left.text(), RichTextState().setHtml(left.toHtml()).text())
    }

    @Test
    fun `quoted paragraphs pasted into a quote stay on its level`() {
        val two = "<blockquote><p>x</p><p>y</p></blockquote>"
        fun pasted(html: String, at: Int, into: String) =
            RichTextState().setHtml(into).apply { insertHtml(html, at) }.toHtml()

        val target = "<blockquote><p>a</p><p>cd</p></blockquote>"
        assertEquals("<blockquote><p>a</p><p>cx</p><p>yd</p></blockquote>", pasted(two, 3, target))
        assertEquals(
            "<blockquote><p>a</p><p>x</p><p>y</p></blockquote>",
            pasted(two, 2, "<blockquote><p>a</p><p></p></blockquote>"),
        )
        // The outer level of the copy is the quote it lands in, and the inner one stays.
        assertEquals(
            "<blockquote><p>a</p><p>cx</p><blockquote><p>yd</p></blockquote></blockquote>",
            pasted("<blockquote><p>x</p><blockquote><p>y</p></blockquote></blockquote>", 3, target),
        )
        assertEquals(
            "<blockquote><p>a</p><p>cx</p><p>yd</p></blockquote>",
            pasted("<blockquote><blockquote><p>x</p></blockquote><p>y</p></blockquote>", 3, target),
        )
        assertEquals(
            "<blockquote><p>a</p><p>cx</p><blockquote><p>yd</p></blockquote></blockquote>",
            pasted("<p>x</p><blockquote><p>y</p></blockquote>", 3, target),
        )
    }

    @Test
    fun `a quote pasted into the deepest one is accepted`() {
        val document = RichTextDocument(listOf(RichTextBlock("a", quote = RichTextQuote(depth = Int.MAX_VALUE))))
        val state = RichTextState().setRichTextDocument(document)
        state.insertHtml("<p>b</p><blockquote><p>c</p></blockquote>", position = 1)
        assertEquals("ab c", state.text())
    }

    @Test
    fun `an ordered list goes on around the quotes in its items`() {
        fun loaded(html: String) = RichTextState().setHtml(html).also {
            assertEquals(it.text(), RichTextState().setHtml(it.toHtml()).text())
        }.text()

        assertEquals(
            "1. a 2. b",
            loaded("<ol><li><blockquote>a</blockquote></li><li><blockquote>b</blockquote></li></ol>"),
        )
        assertEquals("1. a 2. b 3. c", loaded("<ol><li><blockquote>a</blockquote></li><li>b</li><li>c</li></ol>"))
        assertEquals("1. a q 2. b", loaded("<ol><li>a<blockquote>q</blockquote></li><li>b</li></ol>"))
        assertEquals("1. a i. q 2. b", loaded("<ol><li><blockquote>a</blockquote><ol><li>q</li></ol></li><li>b</li></ol>"))
        assertEquals("1. a 1. b", loaded("<blockquote><ol><li>a</li></ol></blockquote><ol><li>b</li></ol>"))
    }

    @Test
    fun `the title of an alert stays when it says more than the kind`() {
        fun alert(title: String) =
            "<div class=\"markdown-alert markdown-alert-note\"><p class=\"markdown-alert-title\">$title</p><p>a</p></div>"

        assertEquals("a", RichTextState().setHtml(alert("Note")).text())
        assertEquals("a", RichTextState().setHtml(alert("<svg><path d=\"\"></path></svg>NOTE")).text())
        val custom = RichTextState().setHtml(alert("Before you <b>deploy</b>"))
        assertEquals("Before you deploy a", custom.text())
        assertEquals(custom.text(), RichTextState().setHtml(custom.toHtml()).text())

        val withoutQuotes = RichTextState().apply { config.features = RichTextFeature.All - RichTextFeature.Quote }
        assertEquals("Note a", withoutQuotes.setHtml(alert("Note")).text())
        assertEquals("Note a", withoutQuotes.setMarkdown(alert("Note")).text().trim())
    }

    @Test
    fun `Backspace below a nested quote joins the line above`() {
        val state = quotedNested()
        state.selection = TextRange(4)
        state.backspace()
        assertEquals("a bc", state.text())
        assertEquals(listOf(1, 2), state.depths())
    }

    @Test
    fun `code removes the line break before a quote`() {
        val removed = quoted("a", ">b").apply { selection = TextRange(2); removeTextRange(TextRange(1, 2)) }
        assertEquals("ab", removed.text())
        val replaced = quoted("a", ">b").apply { selection = TextRange(2); replaceTextRange(TextRange(1, 2), "-") }
        assertEquals("a-b", replaced.text())
    }

    @Test
    fun `a copy has the settings of quotes`() {
        val state = RichTextState()
        state.config.quoteStyle = QuoteStyle(barColor = Color.Red)
        state.config.quoteTypingShortcutsEnabled = true

        val copy = state.copy().config

        assertEquals(state.config.quoteStyle, copy.quoteStyle)
        assertTrue(copy.quoteTypingShortcutsEnabled)
    }

    @Test
    fun `only the quotes between two offsets are drawn`() {
        val quotes = List(5) { RenderedQuote(start = it * 10, lastOffset = it * 10 + 3, barColors = emptyList()) }
        fun starts(start: Int, end: Int) = quotes.between(start, end).map { it.start }
        assertEquals(listOf(10, 20), starts(13, 20))
        assertEquals(listOf(20), starts(14, 29))
        assertEquals(emptyList(), starts(14, 19))
        assertEquals(emptyList(), starts(44, 90))
        assertEquals(listOf(0, 10, 20, 30, 40), starts(0, 90))
    }

    @Test
    fun `Backspace on the empty first line of a quote leaves it`() {
        val state = quoted("a", "").apply { selection = TextRange(2); toggleQuote() }
        state.backspace()
        assertEquals("a ", state.text())
        assertEquals(listOf(0, 0), state.depths())
    }

    @Test
    fun `numbers below a quoted nested item are the same in a document`() {
        for (nested in listOf("<ol><li>b</li></ol>", "<ul><li>b</li></ul>")) {
            val state = RichTextState().setHtml("<ol><li>a$nested</li><li>c</li></ol>")
            state.selection = TextRange(state.text().indexOf("b"))
            state.toggleQuote()
            assertTrue(state.text().endsWith("1. c"))
            assertEquals(state.text(), RichTextState().setRichTextDocument(state.toRichTextDocument()).text())
        }
    }

    @Test
    fun `cutting a line of a quote and pasting it back changes nothing`() {
        val html = "<blockquote><p>a</p><p>b</p></blockquote>"
        val state = RichTextState().setHtml(html)
        val copied = state.toHtml(TextRange(1, 3))
        state.selection = TextRange(1, 3)
        state.removeSelectedText()
        state.insertHtml(copied, position = 1)
        assertEquals(html, state.toHtml())
    }

    @Test
    fun `removing the first line of a quote keeps it apart from the quote above`() {
        val state = RichTextState()
            .setHtml("<blockquote><p>p</p></blockquote><blockquote><p>a</p><p>b</p></blockquote>")
        state.selection = TextRange(2, 4)
        state.removeSelectedText()
        assertEquals("<blockquote><p>p</p></blockquote><blockquote><p>b</p></blockquote>", state.toHtml())
    }

    @Test
    fun `the name of an unknown alert is not written as text`() {
        val alert = RichTextQuote(alert = RichTextAlert("i agree"))
        val state = RichTextState().setRichTextDocument(RichTextDocument(listOf(RichTextBlock("a", quote = alert))))
        assertEquals("<div class=\"markdown-alert markdown-alert-i-agree\"><p>a</p></div>", state.toHtml())
        assertEquals(
            "Danger a",
            RichTextState().setHtml(
                "<div class=\"markdown-alert markdown-alert-danger\"><p class=\"markdown-alert-title\">Danger</p><p>a</p></div>",
            ).text(),
        )
    }

    @Test
    fun `new text is in no quote`() {
        for (text in listOf("hello", "", "q", "a\nb")) {
            val state = quoted(">q").setText(text)
            assertEquals(RichTextState().setText(text).toHtml(), state.toHtml())
            assertFalse(state.isQuote)
        }
        val joined = quoted("a", ">b").apply { selection = TextRange(2) }.setText("ab")
        assertEquals("<p>ab</p>", joined.toHtml())
        val list = "<ol><li>a</li></ol><blockquote><ol><li>b</li></ol></blockquote>"
        assertEquals("<p>x</p>", RichTextState().setHtml(list).setText("x").toHtml())
    }

    @Test
    fun `a quoted word pasted in front of text joins the text`() {
        val word = "<blockquote><p>x</p></blockquote>"
        assertEquals("<p>xa</p>", quoted("a").apply { insertHtml(word, 0) }.toHtml())
        assertEquals("<p>ax</p>", quoted("a").apply { insertHtml(word, 1) }.toHtml())
        assertEquals("<p>a</p>$word", quoted("a", "").apply { insertHtml(word, 2) }.toHtml())
    }

    private fun quotedNested() =
        RichTextState().setHtml("<blockquote><p>a</p><blockquote><p>b</p></blockquote><p>c</p></blockquote>")

    private companion object {
        const val alertHtml =
            "<div class=\"markdown-alert markdown-alert-note\"><p class=\"markdown-alert-title\">Note</p><p>a</p></div>"
    }

    @Test
    fun `a new line that code adds to an empty quoted line removes the bar`() {
        val state = RichTextState().setHtml("<p>a</p><blockquote><p>b</p><p></p></blockquote>")
        state.selection = TextRange(0)
        val lineEnd = state.annotatedString.text.length
        state.addTextAtIndex(lineEnd, "\n")
        assertEquals(1, state.richParagraphList.count { it.quote != null })
        assertEquals(state.copy().renderedQuotes, state.renderedQuotes)
    }

    @Test
    fun `items on both sides of a quote edge are not nested together`() {
        val state = RichTextState().setHtml("<ol><li>a</li><li>b</li></ol><blockquote><ol><li>c</li></ol></blockquote>")
        val html = state.toHtml()
        val text = state.annotatedString.text
        state.selection = TextRange(text.indexOf('b'), text.indexOf('c') + 1)
        assertFalse(state.canIncreaseListLevel)
        state.increaseListLevel()
        assertEquals(html, state.toHtml())
        state.selection = TextRange(text.indexOf('b'))
        assertTrue(state.canIncreaseListLevel)
    }
}
