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
import kotlin.random.Random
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

        val typed = load(a, video)
        typed.type("xyz", at = 2)
        assertEquals(listOf(RichTextBlock("yz")), typed.toRichTextDocument(TextRange(3, 5)).blocks)
        assertEquals(listOf(video, RichTextBlock("xy")), typed.toRichTextDocument(TextRange(2, 4)).blocks)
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

    /** Loads [blocks], puts a divider on the line of the video at 2, changes the empty line below it, and removes it. */
    private fun removeDividerOnVideo(
        vararg blocks: RichTextBlock,
        isDelete: Boolean = false,
        change: RichTextState.(lineBelow: Int) -> Unit = {},
    ): RichTextState {
        val state = RichTextState(coalesceWindowMs = -1).setRichTextDocument(RichTextDocument(blocks.toList()))
        state.selection = TextRange(2)
        state.insertDivider()
        val lineBelow = state.annotatedString.text.indexOf("---") + 4
        state.change(lineBelow)
        assertEquals(RichTextBlockType.Divider, state.blocks[2].type)
        val before = state.blocks

        val at = if (isDelete) 1 else lineBelow - 1
        state.selection = TextRange(if (isDelete) at else lineBelow)
        state.type("", at = at, replacing = 1)
        val after = state.blocks
        state.history.undo()
        assertEquals(before, state.blocks)
        state.history.redo()
        assertEquals(after, state.blocks)
        return state
    }

    @Test
    fun aBlockWithoutTextMovesToTheEmptyLineBelowARemovedDivider() {
        listOf(b, poll, video).forEach { below ->
            val state = removeDividerOnVideo(a, video, below)
            assertEquals(listOf(a, video, below), state.blocks)
            assertEquals(TextRange(2), state.selection)
        }
        val deleted = removeDividerOnVideo(a, video, b, isDelete = true)
        assertEquals(listOf(a, video, b), deleted.blocks)
        assertEquals(TextRange(1), deleted.selection)
    }

    @Test
    fun aBlockWithoutTextKeepsItsLineWhenARemovedDividerHasNoEmptyLineBelow() {
        fun removeEmptyLine(isDelete: Boolean, below: RichTextBlock) =
            removeDividerOnVideo(a, video, below, isDelete = isDelete) { lineBelow ->
                selection = TextRange(lineBelow)
                type("", at = lineBelow, replacing = 1)
            }
        listOf(b, poll, video).forEach { below ->
            val state = removeEmptyLine(isDelete = false, below)
            assertEquals(listOf(a, video, below), state.blocks)
            assertEquals(TextRange(3), state.selection)
            assertEquals(listOf(a, video, below), removeEmptyLine(isDelete = true, below).blocks)
        }

        val typed = removeDividerOnVideo(a, video) { type("x", at = it) }
        typed.type("y", at = typed.selection.min)
        assertEquals(listOf(a, video, RichTextBlock("yx")), typed.blocks)
    }

    @Test
    fun aBlockWithoutTextStaysInItsQuoteWhenTheDividerOnItsLineIsRemoved() {
        val quoted = video.copy(quote = RichTextQuote())
        val state = removeDividerOnVideo(a, quoted) {
            selection = TextRange(it)
            removeQuote()
        }
        assertEquals(listOf(a, quoted, RichTextBlock("")), state.blocks)
    }

    @Test
    fun aRangeExportHasNoLineForABlockWithoutTextAtTheEnd() {
        val state = load(a, video)
        val range = TextRange(0, 2)
        val text = load(a, RichTextBlock(""))
        assertEquals(text.toHtml(range), state.toHtml(range))
        assertEquals(text.toMarkdown(range), state.toMarkdown(range))
        assertEquals(text.toText(range), state.toText(range))
        assertEquals(listOf(a, video), state.toRichTextDocument(range).blocks)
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
    fun aListGoesOnBelowABlockWithoutTextThatBecameANestedItem() {
        val number = RichTextBlockType.ListItem(ordered = true)
        val inItem = video.copy(listDepth = 1)
        val state = load(a.copy(type = number), inItem, b.copy(type = number))
        val line = state.annotatedString.text.indexOf('a') + 2
        state.type("-", at = line)
        state.type(" ", at = line + 1)

        val nested = RichTextBlock("", RichTextBlockType.ListItem(ordered = false, indent = 1))
        assertEquals(listOf(a.copy(type = number), inItem, nested, b.copy(type = number)), state.blocks)
        assertEquals("2. b", RichTextState().setRichTextDocument(state.toRichTextDocument()).toText().lines().last())
    }

    @Test
    fun aDeletedLineTakesOnlyItsOwnBlock() {
        fun delete(vararg blocks: RichTextBlock, start: Int = 0, end: Int) =
            load(*blocks).apply { type("", at = start, replacing = end - start) }.blocks

        val vote = RichTextBlock(text = "Lunch?", type = RichTextBlockType.Unknown("poll", """{"type":"poll","votes":9}"""))
        assertEquals(listOf(poll, a), delete(video, poll, a, end = 1))
        assertEquals(listOf(poll, a), delete(video, b, poll, a, end = 3))
        assertEquals(listOf(a), delete(video, a, end = 1))
        assertEquals(listOf(video, a), delete(b, video, a, end = 2))
        assertEquals(listOf(video), delete(video, RichTextBlock(""), end = 1))
        assertEquals(listOf(RichTextBlock("")), delete(video, a, end = 2))
        assertEquals(listOf(RichTextBlock("")), delete(a, video, end = 2))
        assertEquals(listOf(RichTextBlock("")), delete(a, video, b, end = 4))

        val two = load(vote, poll, a)
        two.type("", at = 0, replacing = 6)
        assertEquals(listOf(RichTextBlock(""), poll, a), two.blocks)
        two.type("", at = 0, replacing = 1)
        assertEquals(listOf(poll, a), two.blocks)
    }

    @Test
    fun whatIsInsertedAtTheStartGoesAboveTheBlock() {
        val divider = RichTextBlock("", type = RichTextBlockType.Divider)
        fun insert(insert: RichTextState.() -> Unit) = load(poll, a).apply { selection = TextRange(0) }.apply(insert).blocks

        assertEquals(listOf(divider, poll, a), insert { insertDivider() })
        assertEquals(listOf(b, RichTextBlock("c"), poll, a), insert { insertHtml("<p>b</p><p>c</p><p></p>", position = 0) })
        assertEquals(listOf(b, poll, a), insert { type("b\n", at = 0) })
        assertEquals(listOf(b, RichTextBlock("c"), poll, a), insert { type("b\nc\n", at = 0) })

        val single = load(poll)
        single.insertMarkdown("**b**", position = 0)
        assertEquals("bLunch?", single.blocks.single().text)
        single.type("", at = 0, replacing = 1)
        assertEquals(listOf(poll), single.blocks)

        val onVideo = load(a, video, b).apply { selection = TextRange(2) }
        onVideo.insertDivider()
        assertEquals(1, onVideo.blocks.count { it.type is RichTextBlockType.Unknown })
        assertEquals(1, onVideo.blocks.count { it.type is RichTextBlockType.Divider })
    }

    @Test
    fun setTextReplacesUnknownBlocks() {
        assertEquals(listOf(RichTextBlock("x")), load(video, poll).setText("x").blocks)
        assertEquals(listOf(RichTextBlock("")), load(video).setText("").blocks)
        assertEquals(listOf(RichTextBlock("Lunch?")), load(poll).setText("Lunch?").blocks)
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

    @Test
    fun unknownBlocksAreRestoredBelowAnEditedFormula() {
        val formula = RichTextBlock(type = RichTextBlockType.Math("x"))
        val state = load(formula, poll, video)
        state.type("\n", at = 4)

        assertEquals(listOf(formula, poll, video), state.saveAndRestore().blocks)

        val table = load(video, a)
        table.insertMarkdown("| b |\n| --- |", position = 0)
        table.type("x", at = 2)
        assertEquals(3, table.blocks.size)
        assertEquals(table.blocks, table.saveAndRestore().blocks)
    }

    @Test
    fun aBlockWithoutTextStaysInTheItemOfALineAboveIt() {
        val item = RichTextBlockType.ListItem(ordered = false)
        val inItem = video.copy(listDepth = 1)
        val state = load(a.copy(type = item), b.copy(isLineBreak = true), inItem)
        val end = state.annotatedString.text.length
        state.type("-", at = end)
        state.type(" ", at = end + 1)

        assertEquals(inItem, state.blocks[2])
        assertEquals(RichTextBlock("", RichTextBlockType.ListItem(ordered = false, indent = 1)), state.blocks[3])
    }

    @Test
    fun randomEditsNeverDoubleABlockAndLoadAgain() {
        repeat(100) { seed ->
            val random = Random(seed)
            val number = RichTextBlockType.ListItem(ordered = true)
            val state = load(a.copy(type = number), video.copy(listDepth = 1), poll, b.copy(quote = RichTextQuote()), video.copy(type = RichTextBlockType.Unknown("map", "{}"), quote = RichTextQuote()), a)
            repeat(12) {
                val length = state.annotatedString.text.length
                val at = random.nextInt(length + 1)
                state.selection = TextRange(at)
                when (random.nextInt(8)) {
                    0, 1 -> state.type("", at = at, replacing = random.nextInt(minOf(4, length - at) + 1))
                    2, 3 -> state.type("\n", at = at)
                    4 -> state.type("x", at = at)
                    5 -> state.insertDivider()
                    6 -> state.toggleOrderedList()
                    else -> state.toggleQuote()
                }
                val blocks = state.blocks
                val unknown = blocks.map { it.type }.filterIsInstance<RichTextBlockType.Unknown>().map { it.type }
                assertEquals(unknown.distinct(), unknown, "seed $seed")
                assertEquals(blocks, RichTextState().setRichTextDocument(RichTextDocument(blocks)).blocks, "seed $seed")
                val restored = state.saveAndRestore().blocks.map { it.type }.filterIsInstance<RichTextBlockType.Unknown>()
                assertEquals(unknown, restored.map { it.type }, "seed $seed")
            }
        }
    }
}
