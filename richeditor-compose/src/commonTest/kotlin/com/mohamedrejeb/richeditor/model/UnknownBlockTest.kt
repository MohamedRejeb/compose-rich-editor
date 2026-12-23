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
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalRichTextApi::class)
class UnknownBlockTest {

    private val poll = RichTextBlock(text = "Lunch?", type = RichTextBlockType.Unknown("poll", """{"type":"poll","text":"Lunch?","votes":3}"""))
    private val video = RichTextBlock(text = "", type = RichTextBlockType.Unknown("video", """{"type":"video","url":"a"}"""))
    private val a = RichTextBlock(text = "a")
    private val b = RichTextBlock(text = "b")

    private fun load(vararg blocks: RichTextBlock) = RichTextState().setRichTextDocument(RichTextDocument(blocks.toList()))

    private val RichTextState.blocks: List<RichTextBlock> get() = toRichTextDocument().blocks

    private fun RichTextState.type(text: String, at: Int, replacing: Int = 0) {
        val old = textFieldValue.text
        onTextFieldValueChange(TextFieldValue(old.replaceRange(at, at + replacing, text), selection = TextRange(at + text.length)))
    }

    private fun assertKept(vararg blocks: RichTextBlock) {
        val state = load(*blocks)
        assertEquals(blocks.toList(), state.blocks)
        assertEquals(blocks.toList(), state.copy().blocks, "copy")
        assertEquals(blocks.toList(), state.toRichTextDocument(TextRange(0, state.annotatedString.text.length)).blocks, "range")
        assertEquals(blocks.toList(), state.saveAndRestore().blocks, "saved")
        assertEquals(blocks.toList(), RichTextState().setRichTextDocument(state.toRichTextDocument()).blocks)
    }

    @Suppress("UNCHECKED_CAST")
    private fun RichTextState.saveAndRestore(): RichTextState {
        val saver = RichTextState.Saver as Saver<RichTextState, Any>
        val saved = with(saver) { SaverScope { true }.save(this@saveAndRestore) }
        return saver.restore(saved!!)!!
    }

    @Test
    fun unknownBlocksAreKept() {
        assertKept(poll, a)
        assertKept(a, poll, b)
        assertKept(a, video, b)
        assertKept(video, video, a)
        assertKept(a, video)
        assertKept(a, poll.copy(quote = RichTextQuote()), video.copy(quote = RichTextQuote()))
        assertKept(a, poll.copy(text = " a  \t<b> *c* "), b)
        assertKept(a, poll.copy(text = "one\ntwo\r\nthree"), b)
        val item = RichTextBlockType.ListItem(ordered = true)
        assertKept(a.copy(type = item), poll.copy(listDepth = 1), video.copy(listDepth = 1), b.copy(type = item))
    }

    @Test
    fun anUnknownBlockIsShownAsItsText() {
        val state = load(a, poll, video, b)

        assertEquals("a\nLunch?\n\nb", state.toText())
        val text = load(a, RichTextBlock("Lunch?"), RichTextBlock(""), b)
        assertEquals(text.toMarkdown(), state.toMarkdown())
        assertEquals(text.toHtml(), state.toHtml())
    }

    @Test
    fun aRangeWithAPartOfAnUnknownBlockIsText() {
        assertEquals(listOf(RichTextBlock("Lunch")), load(poll).toRichTextDocument(TextRange(0, 5)).blocks)
        assertEquals(listOf(poll), load(poll, a).toRichTextDocument(TextRange(0, 6)).blocks)
        assertEquals(listOf(a), load(a, video, b).toRichTextDocument(TextRange(0, 1)).blocks)
        assertEquals(listOf(video, b), load(a, video, b).toRichTextDocument(TextRange(2, 4)).blocks)
    }

    @Test
    fun changedTextIsAParagraphUntilItIsUndone() {
        val state = load(a, poll, b)
        state.type("!", at = 8)
        assertEquals(listOf(a, RichTextBlock("Lunch?!"), b), state.blocks)

        state.history.undo()
        assertEquals(listOf(a, poll, b), state.blocks)
    }

    @Test
    fun formattedTextIsAParagraph() {
        val state = load(poll)
        state.selection = TextRange(0, 5)
        state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
        assertEquals(listOf(RichTextBlock("Lunch?", spans = listOf(RichTextSpanMark.Bold(0..4)))), state.blocks)

        val list = load(poll)
        list.toggleUnorderedList()
        assertEquals(listOf(RichTextBlock("Lunch?", RichTextBlockType.ListItem(ordered = false))), list.blocks)
        list.toggleUnorderedList()
        assertEquals(listOf(poll), list.blocks)
    }

    @Test
    fun linesAroundAnUnknownBlockCanChange() {
        val below = load(poll)
        below.type("\n", at = 6)
        assertEquals(listOf(poll, RichTextBlock("")), below.blocks)
        below.type("x", at = 7)
        assertEquals(listOf(poll, RichTextBlock("x")), below.blocks)

        val above = load(poll)
        above.type("\n", at = 0)
        assertEquals(listOf(RichTextBlock(""), poll), above.blocks)
        above.type("", at = 0, replacing = 1)
        assertEquals(listOf(poll), above.blocks)

        val middle = load(poll)
        middle.type("\n", at = 3)
        assertEquals(listOf(RichTextBlock("Lun"), RichTextBlock("ch?")), middle.blocks)
    }

    @Test
    fun aBlockWithoutTextStaysAboveWhatIsTypedOnItsLine() {
        val state = load(a, video)
        state.type("x", at = 2)
        assertEquals(listOf(a, video, RichTextBlock("x")), state.blocks)
        assertEquals("a\nx", state.toText())
        assertEquals(load(a, RichTextBlock("x")).toMarkdown(), state.toMarkdown())
        state.type("\ny", at = 3)
        assertEquals(listOf(a, video, RichTextBlock("x"), RichTextBlock("y")), state.blocks)
        state.type("", at = 2, replacing = 1)
        assertEquals(listOf(a, video, RichTextBlock("y")), state.blocks)

        val quoted = video.copy(quote = RichTextQuote(isQuoteStart = true))
        val inQuote = load(a, quoted)
        inQuote.type("x", at = 2)
        assertEquals(listOf(a, quoted, RichTextBlock("x", quote = RichTextQuote())), inQuote.blocks)
    }

    @Test
    fun aBlockWithoutTextStaysAboveAListItemOrADivider() {
        val typed = load(video)
        typed.type("-", at = 0)
        typed.type(" ", at = 1)
        assertEquals(listOf(video, RichTextBlock("", RichTextBlockType.ListItem(ordered = false))), typed.blocks)

        val numbered = load(a.copy(type = RichTextBlockType.ListItem(ordered = true)), video)
        numbered.selection = TextRange(numbered.annotatedString.text.length)
        numbered.toggleOrderedList()
        assertEquals(RichTextBlock("", RichTextBlockType.ListItem(ordered = true, startNumber = 2)), numbered.blocks[2])
        assertEquals(numbered.blocks, RichTextState().setRichTextDocument(numbered.toRichTextDocument()).blocks)

        val pasted = load(video)
        pasted.insertMarkdown("| a |\n| --- |", position = 0)
        assertEquals(video, pasted.blocks.first())
        assertEquals(2, pasted.blocks.size)
    }

    @Test
    fun enterOnABlockWithoutTextInAQuoteOrAnItemKeepsIt() {
        val quoted = load(a.copy(quote = RichTextQuote(isQuoteStart = true)), video.copy(quote = RichTextQuote()))
        quoted.type("\n", at = 2)
        assertEquals(1, quoted.blocks.count { it.type is RichTextBlockType.Unknown })

        val inItem = load(a.copy(type = RichTextBlockType.ListItem(ordered = false)), video.copy(listDepth = 1))
        val end = inItem.annotatedString.text.length
        inItem.type("\n", at = end)
        assertEquals(1, inItem.blocks.count { it.type is RichTextBlockType.Unknown })
    }

    @Test
    fun featuresDoNotRemoveAnUnknownBlock() {
        val state = RichTextState()
        state.config.features = setOf(RichTextFeature.Bold)
        state.setRichTextDocument(RichTextDocument(listOf(a, poll.copy(quote = RichTextQuote(isQuoteStart = true)), video)))
        assertEquals(listOf(a, poll, video), state.blocks)
    }

    @Test
    fun anEditedUnknownBlockIsRestoredAsItWas() {
        val state = load(a, poll, video)
        state.type("!", at = 8)
        state.type("x", at = state.annotatedString.text.length)

        val restored = state.saveAndRestore()
        assertEquals(listOf(a, RichTextBlock("Lunch?!"), video, RichTextBlock("x")), restored.blocks)
        assertEquals(state.selection, restored.selection)
        restored.type("", at = 8, replacing = 1)
        assertEquals(listOf(a, poll, video, RichTextBlock("x")), restored.blocks)
    }
}
