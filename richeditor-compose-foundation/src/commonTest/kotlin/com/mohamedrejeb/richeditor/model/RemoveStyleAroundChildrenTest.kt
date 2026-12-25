package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import androidx.compose.ui.unit.isSpecified
import kotlin.test.Test
import kotlin.test.assertEquals

/** Removing a style from text whose span holds a link or code moved text in front of it, or into the link. */
class RemoveStyleAroundChildrenTest {

    private val bold = SpanStyle(fontWeight = FontWeight.Bold)
    private val heading = "<h1>Hello <a href=\"https://a.b\">link</a> <code>c</code> end</h1>"

    /** What each character is: its text, link, code, bold and italic. */
    private fun RichTextState.characters(): List<String> =
        richParagraphList.flatMap { paragraph -> paragraph.children.flatMap { charactersOf(it, emptySet()) } }

    private fun charactersOf(span: RichSpan, outer: Set<String>): List<String> {
        val full = span.fullSpanStyle
        val marks = outer + when (val style = span.richSpanStyle) {
            is RichSpanStyle.Link -> setOf("link ${style.url}")
            is RichSpanStyle.Code -> setOf("code")
            else -> emptySet()
        }
        val styles = listOfNotNull(
            "bold".takeIf { full.fontWeight == FontWeight.Bold },
            "italic".takeIf { full.fontStyle == FontStyle.Italic },
        )
        return span.text.map { "$it ${marks.sorted()} $styles" } + span.children.flatMap { charactersOf(it, marks) }
    }

    /** Removes bold from every range of [html] and checks that nothing else changes. */
    private fun assertOnlyBoldChanges(html: String) {
        val before = RichTextState().setHtml(html)
        val text = before.annotatedString.text
        for (start in text.indices) for (end in start + 1..text.length) {
            val state = RichTextState().setHtml(html)
            state.removeSpanStyle(bold, TextRange(start, end))

            val expected = before.characters().mapIndexed { index, character ->
                if (index in start until end) character.replace("bold, ", "").replace("bold", "") else character
            }
            assertEquals(expected, state.characters(), "$html without bold in $start..$end")
            assertEquals(text, state.annotatedString.text)
        }
    }

    @Test
    fun `text loses bold in a heading with a link and code`() = assertOnlyBoldChanges(heading)

    @Test
    fun `text loses bold around a link and code`() =
        assertOnlyBoldChanges("<p>a <b>bc <a href=\"https://a.b\">de</a> <code>f</code> <i>g</i> h</b> i</p>")

    @Test
    fun `text loses bold inside a link`() {
        assertOnlyBoldChanges("<p><b>a <a href=\"https://a.b\">b<i>c</i>d</a> e</b></p>")
        assertOnlyBoldChanges("<p><b>a <a href=\"https://a.b\">b<code>c</code>d</a> e</b></p>")
        assertOnlyBoldChanges("<p><a href=\"https://a.b\">a<b>b<i>c</i> d</b> e</a> f</p>")
    }

    /** A relative font size inside the same one is drawn at twice the size. */
    private fun assertNoNestedFontSize(span: RichSpan, outer: Boolean, message: String) {
        val hasSize = span.spanStyle.fontSize.isSpecified
        assertEquals(false, outer && hasSize, message)
        span.children.forEach { assertNoNestedFontSize(it, outer || hasSize, message) }
    }

    @Test
    fun `text in a heading keeps its size when it loses a style`() {
        val italic = SpanStyle(fontStyle = FontStyle.Italic)
        for (html in listOf(
            heading,
            "<h1>x <a href=\"https://a.b\">a<i>bcd</i>e</a> f</h1>",
            "<h1><a href=\"https://a.b\">a<code>bcd</code>e</a> f</h1>",
            "<h1>a <i>bcd</i> e</h1>",
        )) {
            val length = RichTextState().setHtml(html).annotatedString.text.length
            for (style in listOf(bold, italic)) for (start in 0 until length) for (end in start + 1..length) {
                val state = RichTextState().setHtml(html)
                state.removeSpanStyle(style, TextRange(start, end))
                val message = "$html without $style in $start..$end"
                val paragraph = state.richParagraphList.single()
                paragraph.children.forEach { assertNoNestedFontSize(it, false, message) }

                state.selection = TextRange(0)
                state.setHeadingStyle(HeadingStyle.Normal)
                paragraph.children.forEach { assertNoNestedFontSize(it, true, "$message, then no heading") }
            }
        }
    }

    @Test
    fun `an image is not repeated when it loses bold`() {
        val image = "<img src=\"https://a.b/c.png\" width=\"10\" height=\"10\">"
        for (html in listOf("<p><b>$image</b></p>", "<p><b>a $image b</b></p>", "<h1>a $image b</h1>")) {
            val state = RichTextState().setHtml(html)
            val text = state.annotatedString.text
            repeat(2) {
                state.removeSpanStyle(bold, TextRange(0, text.length))
                assertEquals(text, state.annotatedString.text, html)
                assertEquals(1, state.toHtml().split("<img").size - 1, state.toHtml())
                state.addSpanStyle(bold, TextRange(0, text.length))
                assertEquals(text, state.annotatedString.text, html)
            }
        }
    }

    @Test
    fun `a mention is not repeated when it loses bold`() {
        val mention = "<span data-trigger=\"mention\" data-id=\"1\">@Bob</span>"
        val state = RichTextState()
        state.registerTrigger(Trigger(id = "mention", char = '@'))
        state.setHtml("<p><b>a $mention b</b></p>")
        fun tokens() = state.richParagraphList.single().children.sumOf(::countTokens)
        assertEquals(1, tokens())

        state.removeSpanStyle(bold, TextRange(0, 8))
        assertEquals("a @Bob b", state.annotatedString.text)
        assertEquals(1, tokens())
    }

    private fun countTokens(span: RichSpan): Int =
        (if (span.richSpanStyle is RichSpanStyle.Token) 1 else 0) + span.children.sumOf(::countTokens)

    @Test
    fun `a link does not end up inside itself`() {
        val state = RichTextState().setHtml("<p><b><a href=\"https://a.b\">link</a></b></p>")
        state.addSpanStyle(SpanStyle(fontStyle = FontStyle.Italic), TextRange(1, 3))
        state.removeSpanStyle(bold, TextRange(1, 3))
        assertEquals("link", state.annotatedString.text)
        assertEquals(false, Regex("<a [^>]*><a").containsMatchIn(state.toHtml()), state.toHtml())
    }

    @Test
    fun `a link added after a last link can lose bold`() {
        val state = RichTextState().setHtml("<p>hello</p><p>see <a href=\"https://a.b\">x</a></p>")
        state.selection = TextRange(state.annotatedString.text.length)
        state.addLink("yz", "https://c.d")
        val text = state.annotatedString.text
        val start = text.indexOf("yz")
        state.addSpanStyle(bold, TextRange(start, start + 2))
        state.removeSpanStyle(bold, TextRange(start, start + 1))
        assertEquals(text, state.annotatedString.text)
        state.removeSpanStyle(bold, TextRange(start, start + 2))
        assertEquals(text, state.annotatedString.text)
    }

    @Test
    fun `a blank line loses the style that is removed from the lines around it`() {
        val italic = SpanStyle(fontStyle = FontStyle.Italic)
        for (html in listOf("<p>a</p><p></p><p>b</p>", "<ul><li>a</li><li></li><li>b</li></ul>")) {
            val state = RichTextState().setHtml(html)
            val text = state.annotatedString.text
            state.selection = TextRange(0, text.length)
            state.toggleSpanStyle(bold)
            state.toggleSpanStyle(italic)
            state.toggleSpanStyle(bold)
            assertEquals(text, state.annotatedString.text)

            state.selection = TextRange(state.richParagraphList[1].getFirstNonEmptyChild()?.textRange?.min ?: 2)
            state.addTextAfterSelection("X")
            val typed = state.characters().single { it.startsWith("X") }
            assertEquals("X [] [italic]", typed, html)
        }
    }

    @Test
    fun `a blank line loses the code that is removed from the lines around it`() {
        val state = RichTextState().setHtml("<p>a</p><p></p><p>b</p>")
        state.selection = TextRange(0, state.annotatedString.text.length)
        state.toggleCodeSpan()
        state.toggleCodeSpan()
        state.selection = TextRange(2)
        state.addTextAfterSelection("X")
        assertEquals("X [] []", state.characters().single { it.startsWith("X") })
    }

    @Test
    fun `typing without bold in a heading keeps the text in order`() {
        for (caret in 0..6) {
            val state = RichTextState().setHtml(heading)
            val text = state.annotatedString.text
            state.selection = TextRange(caret)
            state.toggleSpanStyle(bold)
            val typed = text.substring(0, caret) + "X" + text.substring(caret)
            state.onTextFieldValueChange(TextFieldValue(typed, TextRange(caret + 1)))

            assertEquals(typed, state.annotatedString.text)
            assertEquals(typed, state.characters().joinToString("") { it.take(1) })
        }
    }

    @Test
    fun `everything typed without bold inside a bold part of a link is not bold`() {
        val html = "<p><a href=\"https://a.b\">a<b>bcd</b>e</a> f</p>"
        fun loaded() = RichTextState().setHtml(html)
        fun styledInEditor() = RichTextState().setHtml(html.replace("<b>", "").replace("</b>", ""))
            .also { it.addSpanStyle(bold, TextRange(1, 4)) }
        // After a part styled in the editor (caret 4) new text is not bold, so the toggle would switch it on.
        for ((create, carets) in listOf(::loaded to 2..4, ::styledInEditor to 2..3)) for (caret in carets) {
            val state = create()
            state.selection = TextRange(caret)
            state.toggleSpanStyle(bold)
            for (typed in listOf("X", "Y", "Z")) state.addTextAfterSelection(typed)

            val before = RichTextState().setHtml(html).characters()
            val added = listOf("X", "Y", "Z").map { "$it [link https://a.b] []" }
            assertEquals(before.take(caret) + added + before.drop(caret), state.characters(), "caret at $caret")
            state.selection = TextRange(caret + 1)
            state.updateLink("https://c.d")
            assertEquals(false, "a.b" in state.toHtml(), state.toHtml())
        }
    }

    @Test
    fun `Enter after text typed without bold in a link keeps the link`() {
        val state = RichTextState().setHtml("<p><a href=\"https://a.b\">a<b>bcd</b>e</a> f</p>")
        state.selection = TextRange(2)
        state.toggleSpanStyle(bold)
        for (typed in listOf("X", "\n")) state.addTextAfterSelection(typed)
        assertEquals(2, state.richParagraphList.size)
        assertEquals("abXcde f", state.characters().joinToString("") { it.take(1) })
        assertEquals(6, state.characters().count { "link https://a.b" in it }, state.characters().toString())
    }

    @Test
    fun `text typed with bold and the link switched off is plain`() {
        val state = RichTextState().setHtml("<p><a href=\"https://a.b\">a<b>bcd</b>e</a> f</p>")
        state.selection = TextRange(2)
        state.clearSpanStyles()
        state.clearRichSpans()
        for (typed in listOf("X", "Y")) state.addTextAfterSelection(typed)
        assertEquals("abXYcde f", state.annotatedString.text)
        assertEquals("X [] []", state.characters()[2])
    }

    @Test
    fun `everything typed without bold in a link with two styles is not bold`() {
        val state = RichTextState().setHtml("<p><a href=\"https://a.b\">abcde</a></p>")
        state.addSpanStyle(bold, TextRange(1, 4))
        state.addSpanStyle(SpanStyle(fontStyle = FontStyle.Italic), TextRange(2, 3))
        state.selection = TextRange(3)
        state.toggleSpanStyle(bold)
        for (typed in listOf("X", "Y")) state.addTextAfterSelection(typed)
        assertEquals("abcXYde", state.annotatedString.text)
        for (index in 3..4) assertEquals(false, "bold" in state.characters()[index], state.characters().toString())
    }

    @Test
    fun `text that replaces plain text before a link with a bold start is plain`() {
        val state = RichTextState().setHtml("<p>See <a href=\"https://a.b\"><b>my</b> link</a></p>")
        state.selection = TextRange(0, 4)
        state.onTextFieldValueChange(TextFieldValue("Qmy link", TextRange(1)))
        assertEquals("Q [] []", state.characters().first())
    }

    @Test
    fun `text that replaces plain text before a link with code at its start is plain`() {
        for (code in listOf("<code>my</code>", "<code><b>my</b></code>")) {
            val state = RichTextState().setHtml("<p>See <a href=\"https://a.b\">$code link</a></p>")
            state.selection = TextRange(0, 4)
            state.onTextFieldValueChange(TextFieldValue("Qmy link", TextRange(1)))
            assertEquals("Q [] []", state.characters().first())
            assertEquals(7, state.characters().count { "link https://a.b" in it }, state.characters().toString())
        }
    }

    @Test
    fun `a link can be removed from text that lost bold inside it`() {
        val state = RichTextState().setHtml("<p><a href=\"https://a.b\">a<b>bcd</b>e</a></p>")
        state.selection = TextRange(1, 4)
        state.toggleSpanStyle(bold)
        state.clearRichSpans()
        assertEquals(listOf("b [] []", "c [] []", "d [] []"), state.characters().subList(1, 4))
    }

    @Test
    fun `code can be removed from text that lost bold inside it`() {
        val state = RichTextState().setHtml("<p><code>ab<b>cd</b></code> xyz</p>")
        state.selection = TextRange(2, 4)
        state.toggleSpanStyle(bold)
        state.toggleCodeSpan()
        assertEquals(
            RichTextState().setHtml("<p><code>ab</code>cd xyz</p>").characters(),
            state.characters(),
        )
    }

    @Test
    fun `text that replaces plain text after bold code or a bold link is plain`() {
        for (tag in listOf("<code>ab<b>cd</b></code>", "<a href=\"https://a.b\">ab<b>cd</b></a>")) {
            val state = RichTextState().setHtml("<p>$tag xyz</p>")
            state.selection = TextRange(4, 7)
            state.onTextFieldValueChange(TextFieldValue("abcdQz", TextRange(5)))
            assertEquals("Q [] []", state.characters()[4], tag)
        }
    }

    @Test
    fun `everything typed without bold in a bold part of code is not bold`() {
        val state = RichTextState().setHtml("<p><code>a<b>bcd</b>e</code></p>")
        state.selection = TextRange(2)
        state.toggleSpanStyle(bold)
        for (typed in listOf("X", "Y")) state.addTextAfterSelection(typed)
        assertEquals(listOf("X [code] []", "Y [code] []"), state.characters().subList(2, 4))
    }

    @Test
    fun `text loses bold when its list marker is selected with it`() {
        val state = RichTextState().setHtml("<ol><li><b>one <a href=\"https://a.b\">two</a> three</b></li></ol>")
        val text = state.annotatedString.text
        state.removeSpanStyle(bold, TextRange(0, text.indexOf("two")))
        assertEquals(text, state.annotatedString.text)
        assertEquals(
            RichTextState().setHtml("<ol><li>one <b><a href=\"https://a.b\">two</a> three</b></li></ol>").characters(),
            state.characters(),
        )
    }

    @Test
    fun `a toggle in a heading can be toggled back`() {
        val state = RichTextState().setHtml(heading)
        val html = state.toHtml()
        state.selection = TextRange(0, 5)
        state.toggleSpanStyle(bold)
        state.toggleSpanStyle(bold)
        assertEquals(html, state.toHtml())
    }
}
