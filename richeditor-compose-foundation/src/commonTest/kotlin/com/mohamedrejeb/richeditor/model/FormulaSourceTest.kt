package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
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
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.model.trigger.Trigger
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
        assertEquals(listOf(RichTextSpanMark.Bold(0..2), RichTextSpanMark.Math(0..2)), html.blocks.single().spans, state.toHtml())
    }

    @Test
    fun textBesideAFormulaIsNotInIt() {
        val state = RichTextState().setRichTextDocument(document(text("x", RichTextSpanMark.Math(0..0))))
        state.type("a", at = 3)
        assertEquals(document(text("xa", RichTextSpanMark.Math(0..0))), state.toRichTextDocument())
        state.type("b", at = 0)
        assertEquals(document(text("bxa", RichTextSpanMark.Math(1..1))), state.toRichTextDocument())
    }

    @Test
    fun textTypedAnywhereAroundFormulasKeepsThem() {
        val markdown = "\$x\$ a \\(v\\)\\(w\\) b\n\n**\$c\$**\n\n1. \$d\$\n2. [\$e\$](https://a.b)\n\n> \$f\$"
        val length = RichTextState().setMarkdown(markdown).textFieldValue.text.length
        for (at in 0..length) {
            val state = RichTextState().setMarkdown(markdown)
            val formulas = Regex("\\$[a-z]\\$").findAll(state.textFieldValue.text).toList()
            state.type("z", at)
            val kept = state.toRichTextDocument().blocks.flatMap { block ->
                block.spans.filterIsInstance<RichTextSpanMark.Math>().map { block.text.substring(it.range) }
            }
            formulas.forEach { formula ->
                val isInside = at > formula.range.first && at <= formula.range.last
                if (!isInside) assertTrue(formula.value.trim('$') in kept, "${formula.value} at $at in $kept")
            }
        }
    }

    @Test
    fun textBelowAFormulaIsNoMarkdown() {
        val lines = listOf("use 2*3*4", "- item", "<b>a</b>", "![a](https://a.b/c.png)", "# b &amp; \$y\$", "", "$$")
        val state = RichTextState().setRichTextDocument(document(math("x")))
        state.type(lines.joinToString("") { "\n$it" }, at = state.textFieldValue.text.length)
        assertEquals(document(math("x"), *lines.map { text(it) }.toTypedArray()), state.toRichTextDocument())
        state.type("- c\n", at = 0)
        assertEquals(document(text("- c"), math("x"), *lines.map { text(it) }.toTypedArray()), state.toRichTextDocument())
    }

    @Test
    fun aFormulaInALinkStaysOne() {
        val url = "https://a.b"
        fun state() = RichTextState().setMarkdown("see \$xyz\$ here")
        fun assertLinked(state: RichTextState, link: IntRange) {
            val expected = document(text("see xyz here", RichTextSpanMark.Link(link, url), RichTextSpanMark.Math(4..6)))
            assertEquals(expected, state.toRichTextDocument())
            assertEquals(expected, RichTextState().setHtml(state.toHtml()).toRichTextDocument(), state.toHtml())
            assertEquals(expected, RichTextState().setMarkdown(state.toMarkdown()).toRichTextDocument(), state.toMarkdown())
        }
        assertLinked(state().apply { addLinkToTextRange(url, TextRange(0, 14)) }, 0..11)
        assertLinked(state().apply { addLinkToTextRange(url, TextRange(4, 9)) }, 4..6)
        assertLinked(state().apply { addLinkToTextRange(url, TextRange(6, 7)) }, 4..6)
        val nested = document(text("see x", RichTextSpanMark.Link(0..4, url), RichTextSpanMark.Math(4..4)))
        val html = RichTextState().setHtml("<p>see <span data-type=\"inline-math\" data-latex=\"x\"></span></p>")
        html.selection = TextRange(0, 7)
        html.addLinkToSelection(url)
        assertEquals(nested, html.toRichTextDocument())
        val bold = RichTextState().setMarkdown("**see \$x\$**")
        bold.addLinkToTextRange(url, TextRange(0, 7))
        assertEquals(listOf(RichTextSpanMark.Bold(0..4)) + nested.blocks.single().spans, bold.toRichTextDocument().blocks.single().spans)
        val code = RichTextState().setHtml("<p>see <code>x</code></p>")
        code.addLinkToTextRange(url, TextRange(0, 5))
        assertTrue(url in code.toHtml(), code.toHtml())
        assertLinked(state().apply { addSpanStyle(SpanStyle(), TextRange(6, 7)); addLinkToTextRange(url, TextRange(2, 7)) }, 2..6)

        val state = state()
        state.selection = TextRange(0, 14)
        state.addLinkToSelection(url)
        assertLinked(state, 0..11)
        state.history.undo()
        assertEquals("see \$xyz\$ here", state.toMarkdown())
        state.history.redo()
        assertLinked(state, 0..11)
        assertEquals(url, state.selectedLinkUrl)
        state.removeLink()
        assertEquals("see \$xyz\$ here", state.toMarkdown())
    }

    @Test
    fun textInPlaceOfAFormulaIsNotInItsStyle() {
        val state = RichTextState().setMarkdown("\$x\$")
        state.selection = TextRange(0, 3)
        state.type("hello", at = 0, replacing = 3)
        assertTrue(state.richParagraphList.single().children.none { it.richSpanStyle is FormulaSource })
        state.type("", at = 0, replacing = 5)
        state.type("a", at = 0)
        assertEquals("a", state.toMarkdown())
    }

    @Test
    fun aBacktickInAFormulaDoesNotOpenCode() {
        val code = "<code>&lt;img src=x&gt;</code>"
        val formula = "<span data-latex=\"a`b\"></span>"
        listOf("<p>$formula $code</p>", "<p>$code $formula</p>", "<p>$formula</p><p>$code</p>", "<p>$code</p><p>$formula</p>", "<blockquote><p>$formula</p><p>$code</p></blockquote>").forEach {
            val markdown = RichTextState().setHtml(it).toMarkdown()
            assertEquals(2, markdown.count { char -> char == '`' }, markdown)
        }
    }

    @Test
    fun aFormulaNeedsNoEmptyLineAroundIt() {
        fun read(markdown: String) = RichTextState().setMarkdown(markdown).toRichTextDocument()
        assertEquals(document(text("a"), math("x")), read("a\n$$\nx\n$$"))
        assertEquals(document(math("x"), text("b")), read("$$\nx\n$$\nb"))
        assertEquals(document(text("a"), math("x"), text("b")), read("a\n$$\nx\n$$\nb"))
        assertEquals(document(text("a"), math("x"), text("b")), read("a\n$\$x$$\nb"))
        assertEquals(document(math("a"), math("b")), read("$\$a$$\n$\$b$$"))
        assertEquals(document(text("a"), math("x")), read("a\n\\[\nx\n\\]"))
        val quote = RichTextQuote()
        val quoted = read("> a\n> $$\n> x\n> $$").blocks
        assertEquals(listOf(RichTextBlockType.Paragraph, RichTextBlockType.Math("x")), quoted.map { it.type })
        assertEquals(listOf(quote.depth, quote.depth), quoted.map { it.quote?.depth })
        val item = read("1. a\n   $$\n   x\n   $$\n2. b").blocks
        assertEquals(listOf("a", "", "b"), item.map { it.text })
        assertEquals(math("x", listDepth = 1), item[1])

        // As the editor writes lines that were typed.
        val typed = RichTextState().setHtml("<p>a</p><p>$$</p><p>x</p><p>$$</p><p>b</p>").toMarkdown()
        assertEquals("a\n$$\nx\n$$\nb", typed)
        assertEquals(document(text("a"), math("x"), text("b")), read(typed))
    }

    @Test
    fun dollarSignsInTwoParagraphsAreText() {
        val state = RichTextState().setHtml("<p>a \$5</p><p>b 6\$.</p>")
        assertEquals(document(text("a \$5"), text("b 6\$.")), RichTextState().setMarkdown(state.toMarkdown()).toRichTextDocument())
    }

    @Test
    fun contentInsertedInAFormulaIsAPartOfIt() {
        fun state() = RichTextState().setMarkdown("a \$xy\$ b")
        val expected = document(text("a xzzy b", RichTextSpanMark.Math(2..5)))
        assertEquals(expected, state().apply { insertHtml("<p><b>zz</b></p>", 4) }.toRichTextDocument())
        assertEquals(expected, state().apply { insertMarkdown("**zz**", 4) }.toRichTextDocument())
        val bold = state().apply { addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(4, 5)); insertHtml("zz", 4) }
        assertTrue(RichTextSpanMark.Math(2..5) in bold.toRichTextDocument().blocks.single().spans)
        val beside = state().apply { insertHtml("zz", 2) }
        assertEquals(document(text("a zzxy b", RichTextSpanMark.Math(4..5))), beside.toRichTextDocument())
        val behind = state().apply { insertHtml("zz", 6) }
        assertEquals(document(text("a xyzz b", RichTextSpanMark.Math(2..3))), behind.toRichTextDocument())
    }

    @Test
    fun contentThatIsNoSourceStaysWhatItIs() {
        fun state() = RichTextState().setMarkdown("a \$xy\$ b")
        for (at in 3..5) {
            val state = state().apply { selection = TextRange(at); addLink("LINK", "https://l.k") }
            assertEquals("a \$xy\$LINK b", state.textFieldValue.text)
            assertEquals(TextRange(10), state.selection)
            assertEquals("a \\(xy\\)[LINK](https://l.k) b", state.toMarkdown())
        }
        val image = state().apply { insertHtml("<img src=\"https://a.b/c.png\">", 4) }.toRichTextDocument()
        assertTrue(image.blocks.any { block -> block.spans.any { it is RichTextSpanMark.Image } }, "$image")
        val divider = state().apply { insertHtml("<hr>", 4) }.toRichTextDocument()
        assertTrue(divider.blocks.any { it.type == RichTextBlockType.Divider }, "$divider")
        val picture = RichTextState().setHtml("<p><img src=\"https://a.b/c.png\" data-latex=\"x\"></p>").toRichTextDocument()
        assertTrue(picture.blocks.single().spans.single() is RichTextSpanMark.Image, "$picture")
    }

    @Test
    fun anEmptyLineInAFormulaKeepsIt() {
        val source = "$$\nx\ny\n$$"
        // Enter behind each line, and an empty formula. Empty lines at the edges are no part of it, as in Markdown.
        val edits = listOf<Pair<String, RichTextState.() -> Unit>>(
            "x\ny" to { type("\n", at = 2) },
            "x\n\ny" to { type("\n", at = 4) },
            "x\ny" to { type("\n", at = 6) },
            "" to { type("", at = 3, replacing = 3) },
            "" to { type("", at = 2, replacing = 4) },
        )
        edits.forEach { (latex, edit) ->
            val state = RichTextState().setMarkdown(source)
            state.edit()
            val expected = document(math(latex))
            assertEquals(expected, state.toRichTextDocument())
            assertEquals(expected, RichTextState().setHtml(state.toHtml()).toRichTextDocument())
            assertEquals(expected, RichTextState().setMarkdown(state.toMarkdown()).toRichTextDocument())
        }
    }

    @Test
    fun aPartlyStyledFormulaLeavesTheTextBesideItAlone() {
        val marker = object : RichSpanStyle {
            override fun getSpanStyle(config: RichTextConfig): SpanStyle = SpanStyle()
        }
        val state = RichTextState().setMarkdown("a [link](https://a.b) \$xy\$ ==m==")
        state.addRichSpan(marker, TextRange(3, 5))
        val before = state.toHtml()
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(8, 9))
        assertEquals(before.replace("<span data-type", "<b><span data-type").replace("xy\$</span>", "xy\$</span></b>"), state.toHtml())
    }

    @Test
    fun aFormulaRightBelowAListIsBelowIt() {
        for (source in listOf("$$\nx\n$$", "\\[\nx\n\\]", "$$ x $$")) for (below in listOf("", "\nd", "\n- d")) {
            val blocks = RichTextState().setMarkdown("- c\n$source$below").toRichTextDocument().blocks
            val formula = blocks.single { it.type is RichTextBlockType.Math }
            assertEquals(math("x"), formula, "$source$below: $blocks")
            assertEquals(1, blocks.indexOf(formula), "$blocks")
        }
        assertEquals(math("x", listDepth = 1), RichTextState().setMarkdown("- c\n  $$\n  x\n  $$").toRichTextDocument().blocks[1])
        val typed = RichTextState().setHtml("<ul><li>c</li></ul><p>$$</p><p>x</p><p>$$</p>")
        assertEquals(math("x"), RichTextState().setMarkdown(typed.toMarkdown()).toRichTextDocument().blocks[1])
    }

    @Test
    fun aFormulaIsRestoredWithItsCaret() {
        val state = RichTextState().setMarkdown("$$\nx\ny\n$$")
        state.type("\n", at = 4)
        @Suppress("UNCHECKED_CAST")
        val saver = RichTextState.Saver as Saver<RichTextState, Any>
        val restored = saver.restore(with(saver) { SaverScope { true }.save(state) }!!)!!
        assertEquals(state.textFieldValue.text, restored.textFieldValue.text)
        assertEquals(TextRange(5), restored.selection)
    }

    @Test
    fun codeHasNoFormulas() {
        val code = RichTextBlock("x", RichTextBlockType.CodeBlock(), listOf(RichTextSpanMark.Math(0..0)))
        val state = RichTextState().setRichTextDocument(document(code))
        assertEquals("x", state.toRichTextDocument().blocks.single().text)
    }

    /** Each visible letter with the link, the code and the formula it is in. The dollar signs of a broken formula are left out. */
    private fun RichTextState.letters(withFormulas: Boolean): List<String> = toRichTextDocument().blocks.flatMap { block ->
        block.text.mapIndexedNotNull { index, char ->
            val kinds = block.spans.filter { index in it.range }.mapNotNull { mark ->
                when (mark) {
                    is RichTextSpanMark.Link -> mark.url
                    is RichTextSpanMark.CodeSpan -> "code"
                    is RichTextSpanMark.Math -> "math".takeIf { withFormulas }
                    else -> null
                }
            }
            "$char${kinds.sorted()}".takeUnless { char.isWhitespace() || char == '$' }
        }
    }

    @Test
    fun anEditLeavesTheLinksAroundItAlone() {
        val sources = listOf(
            "s [\$x\$](https://a.b) [`cd`](https://a.b) h \$z\$",
            "s [a **b** \$x\$ `cd` _e_ f](https://a.b) h `k` \$z\$",
            "**s [\$xy\$ g](https://a.b)** [**`cd` e**](https://a.b)",
        )
        val edits = listOf<Pair<String, RichTextState.(Int) -> Unit>>(
            "type" to { type(" ", at = it) },
            "new line" to { type("\n", at = it) },
            "new line and back" to { type("\n", at = it); type("", at = it, replacing = 1) },
            "delete 1" to { type("", at = it, replacing = 1) },
            "delete 2" to { type("", at = it, replacing = 2) },
            "delete 5" to { type("", at = it, replacing = 5) },
            "paste" to { insertHtml("<p> </p><p> </p>", it) },
            "bold" to { selection = TextRange(it, it + 1); toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)) },
        )
        for (source in sources) {
            val text = RichTextState().setMarkdown(source).textFieldValue.text
            for ((name, edit) in edits) for (at in 0 until text.length) {
                val removed = at until at + if (name.startsWith("delete")) name.last().digitToInt() else 1
                if (removed.last > text.lastIndex) continue
                // A formula that lost a dollar sign, or has a line break in it, is text.
                val inFormula = Regex("[$][a-z]+[$]").findAll(text).any { formula -> removed.any { it in formula.range } }
                val state = RichTextState().setMarkdown(source)
                val expected = state.letters(!inFormula).toMutableList()
                fun letters(text: String) = text.count { !it.isWhitespace() && it != '$' }
                if (name.startsWith("delete")) repeat(letters(text.substring(removed))) { expected.removeAt(letters(text.take(at))) }
                state.edit(at)
                assertEquals(expected, state.letters(!inFormula), "$name at $at of $text")
                assertEquals(expected, RichTextState().setHtml(state.toHtml()).letters(!inFormula), "$name at $at of $text, HTML")
            }
        }
    }

    @Test
    fun aLinkInFrontOfAFormulaIsBesideIt() {
        val formula = "<span data-type=\"inline-math\" data-latex=\"x\"></span>"
        for (html in listOf("<p>a $formula b</p>", "<p><b>a $formula</b> b</p>", "<p><b>$formula</b> b</p>", "<p><b><i>$formula $formula</i></b></p>")) {
            val text = RichTextState().setHtml(html).textFieldValue.text
            val bold = RichTextState().setHtml(html).toRichTextDocument().blocks.single().spans.filterIsInstance<RichTextSpanMark.Bold>()
            for (at in 0..text.length) {
                val state = RichTextState().setHtml(html)
                state.selection = TextRange(at)
                state.addLink("LINK", "https://l.k")
                val block = state.toRichTextDocument().blocks.single()
                assertEquals(
                    text.count { it == '$' } / 2,
                    block.spans.count { it is RichTextSpanMark.Math && block.text.substring(it.range) == "x" },
                    "$html at $at: $block",
                )
                assertEquals("LINK", block.spans.filterIsInstance<RichTextSpanMark.Link>().joinToString { block.text.substring(it.range) })
                assertEquals(bold.isEmpty(), block.spans.none { it is RichTextSpanMark.Bold }, "$html at $at: $block")
            }
        }
    }

    @Test
    fun aLinkOrCodeStyledInStepsIsWrittenOnce() {
        val bold = SpanStyle(fontWeight = FontWeight.Bold)
        for (html in listOf("<a href=\"https://a.b\">abc</a>", "<code>abc</code>")) {
            val state = RichTextState().setHtml("<p>$html</p>")
            state.addSpanStyle(bold, TextRange(2, 3))
            state.addSpanStyle(bold, TextRange(0, 3))
            val tag = html.substring(0, 2)
            assertEquals(1, state.toHtml().split(tag).size - 1, state.toHtml())
        }
    }

    @Test
    fun formattingIsRemovedAndTheFormulaStays() {
        val state = RichTextState().setMarkdown("**\$xyz\$**")
        state.removeSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(2, 3))
        assertTrue(RichTextSpanMark.Math(0..2) in state.toRichTextDocument().blocks.single().spans)
        state.selection = TextRange(0, 5)
        assertTrue(state.isRichSpan<RichSpanStyle.Default>())
        state.removeSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(0, 2))
        state.removeSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(3, 5))
        state.clearRichSpans()
        assertEquals("\$xyz\$", state.toMarkdown())
    }

    @Test
    fun manyLinesThatEndNoFormulaAreReadOnce() {
        val count = 20_000
        listOf("$\$a", "```x", "~~~~", "~~~x").forEach { line ->
            val state = RichTextState().setRichTextDocument(document(math(List(count) { line }.joinToString("\n"))))
            val source = (state.richParagraphList.first().type as CodeBlock).source!!
            var reads = 0
            val lines = object : AbstractList<String>() {
                override val size = count
                override fun get(index: Int) = line.also { reads++ }
            }
            assertEquals(List(count) { line }, source.read(lines).map { it.text })
            assertTrue(reads < count * 10, "$line: $reads")
        }
    }

    @Test
    fun aFormulaJoinedOntoCodeIsCode() {
        val state = RichTextState().setMarkdown("```kt\na = 1\n```\n\n\$x\$ b")
        state.type("", at = 5, replacing = 1)
        assertEquals("a = 1\$x\$ b", state.annotatedString.text)
        assertEquals("```kt\na = 1\$x\$ b\n```", state.toMarkdown())
        val block = state.toRichTextDocument().blocks.single()
        assertEquals("a = 1\$x\$ b", block.text)
        assertEquals(emptyList(), block.spans)
        assertEquals(block, RichTextState().setHtml(state.toHtml()).toRichTextDocument().blocks.single())
    }

    @Test
    fun pricesAreText() {
        val state = RichTextState().setMarkdown("It costs \$5 and \$10")
        assertEquals(document(text("It costs \$5 and \$10")), state.toRichTextDocument())
    }

    @Test
    fun aStyledFormulaOpensNoTrigger() {
        val state = RichTextState().setMarkdown("\$x + y\$")
        state.registerTrigger(Trigger(id = "user", char = '@'))
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(1, 2))
        state.type("@", at = 5)
        assertEquals(null, state.activeTriggerQuery)
    }

    @Test
    fun aFormulaIsWrittenOnceWhenTheQuotesEnd() {
        val quote = RichTextQuote(depth = 100)
        val formulas = List(3_000) { math("x\ny", quote = quote) }
        val markdown = RichTextState().setRichTextDocument(RichTextDocument(formulas)).toMarkdown()
        assertEquals(6_000, Regex("[$]{2}").findAll(markdown).count())
    }

    @Test
    fun anythingInsertedOutsideOfAFormulaLeavesItAlone() {
        val inserts = listOf<RichTextState.(Int) -> Unit>(
            { type("q", it) },
            { insertHtml("<b>q</b>", it) },
            { insertHtml("<p>q</p><p>r</p>", it) },
            { selection = TextRange(it); addLink("LINK", "https://l.k"); type(" ", it + 4) },
            {
                type("@m", it)
                if (it == 0) assertTrue(activeTriggerQuery != null)
                if (activeTriggerQuery != null) insertToken("user", "1", "@mo")
                type("q", selection.min)
            },
        )
        val markdown = "\\(v\\)\\(w\\) a\n\n1. **\\(x\\)**\n2. b \\(y\\)\n\n\\(z\\)"
        val text = RichTextState().setMarkdown(markdown).textFieldValue.text
        for (at in 0..text.length) inserts.forEachIndexed { index, insert ->
            val state = RichTextState().setMarkdown(markdown)
            state.registerTrigger(Trigger(id = "user", char = '@'))
            state.insert(at)
            val kept = state.toRichTextDocument().blocks.flatMap { block ->
                block.spans.filterIsInstance<RichTextSpanMark.Math>().map { block.text.substring(it.range) }
            }
            Regex("[$][a-z][$]").findAll(text).forEach { formula ->
                if (at !in formula.range.first + 1..formula.range.last)
                    assertEquals(1, kept.count { it == formula.value.trim('$') }, "insert $index at $at: $kept")
            }
        }
    }

    @Test
    fun aFormulaInATextIsOnOneLine() {
        val state = RichTextState().setRichTextDocument(document(text("a\n```\nb", RichTextSpanMark.Math(0..6))))
        assertTrue('\n' !in state.toMarkdown(), state.toMarkdown())
    }

    @Test
    fun theEndOfAFormulaCanBeCorrected() {
        val state = RichTextState().setMarkdown("a \$x^2\$ b")
        state.type("", at = 6, replacing = 1)
        state.type("", at = 5, replacing = 1)
        state.type("3", at = 5)
        state.type("$", at = 6)
        state.type("c", at = 7)
        assertEquals(document(text("a x^3c b", RichTextSpanMark.Math(2..4))), state.toRichTextDocument())
        state.type("", at = 6, replacing = 1)
        state.type("$", at = 6)
        state.type("4", at = 6)
        assertEquals(document(text("a x^34c b", RichTextSpanMark.Math(2..5))), state.toRichTextDocument())
    }

    @Test
    fun aBrokenFormulaLeavesTheNextOneAlone() {
        val state = RichTextState().setMarkdown("\\(v\\)\\(w\\)")
        state.type("", at = 2, replacing = 1)
        assertEquals(document(text("\$vw", RichTextSpanMark.Math(2..2))), state.toRichTextDocument())
    }

    @Test
    fun aPartlyStyledFormulaIsEditedAsOne() {
        val bold = SpanStyle(fontWeight = FontWeight.Bold)
        val edits = listOf<RichTextState.(Int) -> Unit>({ type("q", it) }, { insertHtml("q", it) }, { addLinkToTextRange("https://a.b", TextRange(it, it + 1)) })
        listOf("a \$xyz\$ b", "**a \$xyz\$ b**").forEachIndexed { index, markdown ->
            for (start in 0..8) for (end in start + 1..9) for (at in 0..8) edits.forEachIndexed { edit, action ->
                val state = RichTextState().setMarkdown(markdown)
                if (index == 0) state.addSpanStyle(bold, TextRange(start, end)) else state.removeSpanStyle(bold, TextRange(start, end))
                state.action(at)
                val block = state.toRichTextDocument().blocks.single()
                val expected = if (edit == 2 || at !in 3..6) "xyz" else "xyz".replaceRange(at - 3, at - 3, "q")
                val name = "$markdown $start..$end at $at, edit $edit"
                assertEquals(listOf(expected), block.spans.filterIsInstance<RichTextSpanMark.Math>().map { block.text.substring(it.range) }, name)
                val links = block.spans.filterIsInstance<RichTextSpanMark.Link>().map { block.text.substring(it.range) }
                if (edit == 2) assertEquals(listOf(if (at in 2..6) "xyz" else block.text[if (at < 2) at else at - 2].toString()), links, name)
            }
        }
    }

    @Test
    fun formattingAndLinksAroundRichSpansKeepThem() {
        val markdown = "a [\$x\$](https://a.b) [`c`](https://a.b) **\$y\$** `d` ![i](https://a.b/c.png) [e](https://a.b) \$z\$\n\nbelow"
        fun RichTextState.kinds() = toRichTextDocument().blocks.map { block ->
            block.spans.filter { it !is RichTextSpanMark.Bold && it !is RichTextSpanMark.Italic }.map { it.toString() }.sorted()
        }
        val length = RichTextState().setMarkdown(markdown).textFieldValue.text.length
        val kinds = RichTextState().setMarkdown(markdown).kinds()
        for (start in 0 until length) for (end in start + 1..length) {
            val state = RichTextState().setMarkdown(markdown)
            state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(start, end))
            assertEquals(kinds, state.kinds(), "bold $start..$end")
        }
        for (at in 0..length) {
            val state = RichTextState().setMarkdown(markdown)
            val text = state.textFieldValue.text
            state.selection = TextRange(at)
            state.addLink("LINK", "https://l.k")
            // Behind the formula when the caret is in one.
            val expected = Regex("[$][a-z][$]").findAll(text).firstOrNull { at in it.range.first + 1..it.range.last }?.let { it.range.last + 1 } ?: at
            if (text.getOrNull(at - 1) != '\uFFFC' && text.getOrNull(at) != '\uFFFC')
                assertEquals(text.replaceRange(expected, expected, "LINK"), state.textFieldValue.text, "link at $at")
        }
    }

    @Test
    fun aFormulaNamesItsLanguageForCodeBlocks() {
        val state = RichTextState().setMarkdown("$$\nx\n$$")
        val block = state.renderedCodeBlocks.single()
        assertEquals("math", block.language)
        assertEquals("$$\nx\n$$", block.code)
        assertEquals("x", block.source?.latexIn(block.code))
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
        assertEquals(document(text("a b")), RichTextState().setHtml("<p>a <span data-latex=\" \">b</span></p>").toRichTextDocument())
        val html = "<p>a <span data-latex=\"x\"><b>any</b><br>thing</span> b</p><div data-type=\"block-math\" data-latex=\"y\nz\"></div><p>c</p>"
        assertEquals(expected, RichTextState().setHtml(html).toRichTextDocument())
    }

    @Test
    fun aFormulaThatLooksLikeTheAddressOfALinkIsWrittenAsCode() {
        val state = RichTextState().setRichTextDocument(document(math("[a]: b")))
        assertEquals("```math\n[a]: b\n```", state.toMarkdown())
        assertKept(document(math("[a]: b")))
    }

    @Test
    fun removeLinkRemovesTheLinkOfAFormula() {
        val state = RichTextState().setRichTextDocument(
            document(text("x", RichTextSpanMark.Link(0..0, "https://a.b"), RichTextSpanMark.Math(0..0))),
        )
        state.selection = TextRange(1, 2)
        state.removeLink()
        assertEquals(document(text("x", RichTextSpanMark.Math(0..0))), state.toRichTextDocument())
    }
}
