package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The editor shows a formula as its source between dollar signs. */
@OptIn(ExperimentalRichTextApi::class)
class FormulaSourceTest {

    private fun document(vararg blocks: RichTextBlock) = RichTextDocument(blocks.toList())

    private fun math(latex: String, quote: RichTextQuote? = null, listDepth: Int = 0) =
        RichTextBlock(type = RichTextBlockType.Math(latex), quote = quote, listDepth = listDepth)

    private fun text(text: String, vararg spans: RichTextSpanMark) = RichTextBlock(text = text, spans = spans.toList())

    private fun assertKept(document: RichTextDocument) {
        val state = RichTextState().setRichTextDocument(document)
        assertEquals(document, state.toRichTextDocument(), "document")
        assertEquals(document, RichTextState().setHtml(state.toHtml()).toRichTextDocument(), "HTML: ${state.toHtml()}")
        assertEquals(document, RichTextState().setMarkdown(state.toMarkdown()).toRichTextDocument(), "Markdown: ${state.toMarkdown()}")
        assertEquals(document, state.copy().toRichTextDocument(), "copy")
    }

    private fun RichTextState.type(text: String, at: Int, replacing: Int = 0) {
        val old = textFieldValue.text
        onTextFieldValueChange(
            TextFieldValue(old.replaceRange(at, at + replacing, text), selection = TextRange(at + text.length)),
        )
    }

    @Test
    fun formulasAreKept() {
        assertKept(document(math("x^2")))
        assertKept(document(text("above"), math("a &= b \\\\\nc &< d"), text("below")))
        assertKept(document(math("a"), math("b")))
        assertKept(document(math("x\n\ny")))
        assertKept(document(math("<b>&amp;\"'")))
        assertKept(document(math("x", quote = RichTextQuote()), text("below")))
        assertKept(document(text(""), math("x"), text("")))
    }

    @Test
    fun formulasInTextAreKept() {
        assertKept(document(text("the area x^2 of it", RichTextSpanMark.Math(9..11))))
        assertKept(document(text("x", RichTextSpanMark.Math(0..0))))
        assertKept(document(text("ab", RichTextSpanMark.Math(0..0), RichTextSpanMark.Math(1..1))))
        assertKept(document(text("costs \$5 for x", RichTextSpanMark.Math(13..13))))
        assertKept(document(text("a<=", RichTextSpanMark.Math(0..2)), text("costs \$5"), text("x", RichTextSpanMark.Math(0..0))))
        assertKept(document(text("bold x here", RichTextSpanMark.Bold(0..5), RichTextSpanMark.Math(5..5))))
        assertKept(document(text("see x", RichTextSpanMark.Link(0..4, "https://a.b"), RichTextSpanMark.Math(4..4))))
        assertKept(document(RichTextBlock(text = "Of x", headingLevel = 2, spans = listOf(RichTextSpanMark.Math(3..3)))))
    }

    @Test
    fun formulasInListsAreKept() {
        val item = RichTextBlockType.ListItem(ordered = true)
        assertKept(
            document(
                RichTextBlock(text = "one x", type = item, spans = listOf(RichTextSpanMark.Math(4..4))),
                math("y", listDepth = 1),
                RichTextBlock(text = "two", type = item),
            ),
        )
    }

    @Test
    fun theSourceIsShown() {
        val state = RichTextState().setMarkdown("Area \$x\$\n\n$$\ny\n$$")
        assertEquals("Area \$x\$ $$ y $$", state.toText().replace('\n', ' '))
        assertEquals("Area \$x\$\n\n$$\ny\n$$", state.toMarkdown())
        assertEquals(
            "<p>Area <span data-type=\"inline-math\" data-latex=\"x\">\$x\$</span></p>" +
                "<div data-type=\"block-math\" data-latex=\"y\">$\$y$$</div>",
            state.toHtml(),
        )
    }

    @Test
    fun aChangedFormulaIsReadAgain() {
        val state = RichTextState().setRichTextDocument(document(math("x"), text("y", RichTextSpanMark.Math(0..0))))
        state.type("^2", at = 4)
        assertEquals("$$ x^2 $$ \$y\$", state.annotatedString.text)
        state.type("+1", at = 12)
        val expected = document(math("x^2"), text("y+1", RichTextSpanMark.Math(0..2)))
        assertEquals(expected, state.toRichTextDocument())
        assertEquals(expected, RichTextState().setHtml(state.toHtml()).toRichTextDocument())
        assertEquals("$$\nx^2\n$$\n\n\$y+1\$", state.toMarkdown())
        state.history.undo()
        state.history.undo()
        assertEquals(document(math("x"), text("y", RichTextSpanMark.Math(0..0))), state.toRichTextDocument())
    }

    @Test
    fun aFormulaWithoutItsEndIsText() {
        val state = RichTextState().setRichTextDocument(document(math("x"), text("y", RichTextSpanMark.Math(0..0))))
        state.type("", at = 6, replacing = 1)
        state.type("", at = 9, replacing = 1)
        val expected = document(text("$$"), text("x"), text("$"), text("\$y"))
        assertEquals(expected, state.toRichTextDocument())
        assertEquals(expected, RichTextState().setHtml(state.toHtml()).toRichTextDocument())
        // The end is typed again.
        state.type("$", at = 6)
        state.type("$", at = 10)
        assertEquals(document(math("x"), text("y", RichTextSpanMark.Math(0..0))), state.toRichTextDocument())
        assertEquals(state.toRichTextDocument(), RichTextState().setHtml(state.toHtml()).toRichTextDocument())
    }

    @Test
    fun aPartOfAFormulaCanBeBold() {
        val state = RichTextState().setRichTextDocument(document(text("xyz", RichTextSpanMark.Math(0..2))))
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(2, 3))
        assertTrue(RichTextSpanMark.Math(0..2) in state.toRichTextDocument().blocks.single().spans)
        val html = RichTextState().setHtml(state.toHtml()).toRichTextDocument()
        assertTrue(RichTextSpanMark.Math(0..2) in html.blocks.single().spans, state.toHtml())
    }

    @Test
    fun textBesideAFormulaIsNotInIt() {
        val state = RichTextState().setRichTextDocument(document(text("x", RichTextSpanMark.Math(0..0))))
        state.type("a", at = 3)
        assertEquals(document(text("xa", RichTextSpanMark.Math(0..0))), state.toRichTextDocument())
    }

    @Test
    fun aFormulaTypedBetweenTwoDollarSignsIsOneWhenItIsLoaded() {
        val state = RichTextState().setHtml("<blockquote><p>$$</p><p>x &lt; y</p><p>z</p><p>$$</p></blockquote>")
        assertEquals("> $$\n> x < y\n> z\n> $$", state.toMarkdown())
        assertEquals(document(math("x < y\nz", quote = RichTextQuote())), RichTextState().setMarkdown(state.toMarkdown()).toRichTextDocument())
        assertEquals("costs \$5 or $6", RichTextState().setText("costs \$5 or $6").toMarkdown())
    }

    @Test
    fun withoutTheFeatureTheSourceIsText() {
        fun state() = RichTextState().also { it.config.features = RichTextFeature.All - RichTextFeature.Math }
        assertEquals(document(text("x and y")), state().setMarkdown("\$x\$ and y").toRichTextDocument())
        assertEquals("$$\nx\n$$", state().setMarkdown("$$\nx\n$$").toMarkdown())
        assertEquals(document(text("x^2")), state().setHtml("<div data-type=\"block-math\" data-latex=\"x^2\"></div>").toRichTextDocument())
        assertEquals(document(text("x")), state().setRichTextDocument(document(math("x"))).toRichTextDocument())
    }

    @Test
    fun formulasOfOtherEditorsAreRead() {
        val expected = document(text("a x b", RichTextSpanMark.Math(2..2)), math("y\nz"), text("c"))
        val html = "<p>a <span data-latex=\"x\"><b>any</b><br>thing</span> b</p><div data-type=\"block-math\" data-latex=\"y\nz\"></div><p>c</p>"
        assertEquals(expected, RichTextState().setHtml(html).toRichTextDocument())
    }
}
