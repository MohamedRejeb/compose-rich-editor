package com.mohamedrejeb.richeditor.ui.viewer

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.DefaultUnorderedListStyleType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class ViewerEntryTest {

    private fun entriesOf(vararg blocks: RichTextBlock) = viewerEntries(RichTextDocument(blocks.toList()))

    private fun ordered(text: String, indent: Int = 0, start: Int? = null, quote: RichTextQuote? = null) =
        RichTextBlock(text, RichTextBlockType.ListItem(ordered = true, indent = indent, startNumber = start), quote = quote)

    private fun bullet(text: String, indent: Int = 0, checked: Boolean? = null, quote: RichTextQuote? = null) =
        RichTextBlock(text, RichTextBlockType.ListItem(ordered = false, indent = indent, checked = checked), quote = quote)

    private fun code(text: String, language: String? = null, start: Boolean = false, listDepth: Int = 0) =
        RichTextBlock(text, RichTextBlockType.CodeBlock(language, isBlockStart = start), listDepth = listDepth)

    private fun List<ViewerEntry>.labels() = map { (it.content as? ViewerContent.Text)?.marker?.label }

    @Test
    fun `lines of code form one block until another one starts`() {
        val entries = entriesOf(code("a", "kotlin"), code("", "kotlin"), code("b", "kotlin"), code("c", start = true))

        assertEquals(
            listOf<ViewerContent>(ViewerContent.Code("a\n\nb", "kotlin"), ViewerContent.Code("c", null)),
            entries.map { it.content },
        )
    }

    @Test
    fun `code at another list depth is another block`() {
        assertEquals(listOf(1, 0), entriesOf(code("a", listDepth = 1), code("b")).map { it.listDepth })
    }

    @Test
    fun `a list goes on across blocks inside its items`() {
        val entries = entriesOf(ordered("one"), code("x", listDepth = 1), ordered("two"), RichTextBlock("end"), ordered("one"))

        assertEquals(listOf("1.", null, "2.", null, "1."), entries.labels())
        assertEquals(listOf(0, 1, 0, 0, 0), entries.map { it.listDepth })
    }

    @Test
    fun `nested lists number on their own`() {
        val entries = entriesOf(
            ordered("a", start = 4), ordered("b", indent = 1), ordered("c", indent = 1), ordered("d"), ordered("e", indent = 1),
        )

        assertEquals(listOf("4.", "i.", "ii.", "5.", "i."), entries.labels())
    }

    @Test
    fun `a bullet at the same depth ends the numbers`() {
        assertEquals(listOf("1.", "•", "1."), entriesOf(ordered("a"), bullet("b"), ordered("c")).labels())
    }

    @Test
    fun `tasks keep their number and have no bullet`() {
        val numbered = RichTextBlock("b", RichTextBlockType.ListItem(ordered = true, checked = true))
        val entries = entriesOf(bullet("a", checked = false), numbered)

        assertEquals(
            listOf<ListMarker?>(ListMarker(null, false), ListMarker("1.", true)),
            entries.map { (it.content as ViewerContent.Text).marker },
        )
    }

    @Test
    fun `huge numbers and depths stay small`() {
        val roman = RichTextBlockType.ListItem(ordered = true, startNumber = Int.MAX_VALUE, listStyleType = "lower-roman")
        val entries = entriesOf(RichTextBlock("a", roman), bullet("b", indent = Int.MAX_VALUE), RichTextBlock("c", listDepth = Int.MAX_VALUE))

        assertEquals("2147483647.", entries.labels().first())
        assertEquals(DefaultUnorderedListStyleType.prefixes.last(), entries.labels()[1])
        assertEquals(listOf(0, MaxListDepth, MaxListDepth), entries.map { it.listDepth })
    }

    @Test
    fun `quoted blocks form one quote and nested ones sit inside it`() {
        val entries = entriesOf(
            RichTextBlock("a", quote = RichTextQuote(alert = RichTextAlert.Note)),
            RichTextBlock("b", quote = RichTextQuote(depth = 2)),
            RichTextBlock("c", quote = RichTextQuote(alert = RichTextAlert.Note)),
            RichTextBlock("d"),
        )

        assertEquals(2, entries.size)
        val outer = assertIs<ViewerContent.Quote>(entries[0].content)
        assertEquals(RichTextQuote(depth = 1, alert = RichTextAlert.Note), outer.quote)
        val inner = assertIs<ViewerContent.Quote>(outer.entries[1].content)
        assertEquals(RichTextQuote(depth = 2), inner.quote)
        assertEquals(listOf(ViewerGap.None, ViewerGap.Block, ViewerGap.Block), outer.entries.map { it.gap })
    }

    @Test
    fun `an alert whose first block is a nested quote keeps its kind`() {
        val entries = entriesOf(
            RichTextBlock("a", quote = RichTextQuote(depth = 2)),
            RichTextBlock("b", quote = RichTextQuote(alert = RichTextAlert.Tip)),
        )

        assertEquals(RichTextAlert.Tip, assertIs<ViewerContent.Quote>(entries.single().content).quote.alert)
    }

    @Test
    fun `quotes next to each other stay apart`() {
        fun count(second: RichTextQuote) =
            entriesOf(RichTextBlock("a", quote = RichTextQuote()), RichTextBlock("b", quote = second)).size

        assertEquals(1, count(RichTextQuote()))
        assertEquals(2, count(RichTextQuote(isQuoteStart = true)))
        assertEquals(2, count(RichTextQuote(alert = RichTextAlert.Tip)))
    }

    @Test
    fun `a quote in a list item is indented and the list goes on after it`() {
        val quote = RichTextQuote()
        val entries = entriesOf(
            ordered("a"),
            RichTextBlock("b", quote = quote, listDepth = 1),
            ordered("c", indent = 1, quote = quote),
            ordered("d"),
        )

        assertEquals(listOf(0, 1, 0), entries.map { it.listDepth })
        assertEquals(listOf("1.", null, "2."), entries.labels())
        val inQuote = assertIs<ViewerContent.Quote>(entries[1].content).entries
        assertEquals(listOf(0, 0), inQuote.map { it.listDepth })
    }

    @Test
    fun `a nested list in a quote outside a list keeps its depth inside the quote`() {
        val quote = RichTextQuote()
        val entry = entriesOf(bullet("a", quote = quote), bullet("b", indent = 1, quote = quote)).single()

        assertEquals(0, entry.listDepth)
        assertEquals(listOf(0, 1), assertIs<ViewerContent.Quote>(entry.content).entries.map { it.listDepth })
    }

    @Test
    fun `very deep quotes are drawn at the deepest level`() {
        var entries = entriesOf(
            RichTextBlock("a", quote = RichTextQuote(depth = Int.MAX_VALUE)),
            RichTextBlock("b", quote = RichTextQuote(depth = 100)),
        )
        repeat(MaxQuoteDepth) { entries = assertIs<ViewerContent.Quote>(entries.single().content).entries }

        assertEquals(listOf("a", "b"), entries.map { (it.content as ViewerContent.Text).block.text })
    }

    @Test
    fun `an image that is all of a paragraph is a block`() {
        val image = RichTextSpanMark.Image(0..0, url = "a.png")
        val link = RichTextSpanMark.Link(0..0, url = "https://a.b")

        assertEquals(
            ViewerContent.Image(image, "https://a.b"),
            entriesOf(RichTextBlock("\uFFFC", spans = listOf(image, link))).single().content,
        )
        assertIs<ViewerContent.Text>(entriesOf(RichTextBlock("\uFFFC a", spans = listOf(image))).single().content)
    }

    @Test
    fun `lines after a break in an item line up with its text and keep their marks`() {
        val item = RichTextBlock(
            text = "one\ntwo\n",
            type = RichTextBlockType.ListItem(ordered = false),
            spans = listOf(
                RichTextSpanMark.TextColor(1..1, 1),
                RichTextSpanMark.Bold(2..5),
                RichTextSpanMark.Italic(3..3),
                RichTextSpanMark.TextColor(0..6, 2),
            ),
        )

        val entries = viewerEntries(RichTextDocument(listOf(item)))

        assertEquals(listOf(0, 1, 1), entries.map { it.listDepth })
        assertEquals(listOf(true, false, false), entries.map { (it.content as ViewerContent.Text).marker != null })
        val blocks = entries.map { (it.content as ViewerContent.Text).block }
        assertEquals(listOf("one", "two", ""), blocks.map { it.text })
        assertEquals(
            listOf(
                listOf(RichTextSpanMark.TextColor(1..1, 1), RichTextSpanMark.Bold(2..2), RichTextSpanMark.TextColor(0..2, 2)),
                listOf(RichTextSpanMark.Bold(0..1), RichTextSpanMark.TextColor(0..2, 2)),
                emptyList(),
            ),
            blocks.map { it.spans },
        )
    }

    @Test
    fun `many equal marks over many lines count once`() {
        val text = "\n".repeat(20_000) + "a"
        val item = RichTextBlock(text, RichTextBlockType.ListItem(ordered = false), List(20_000) { RichTextSpanMark.Bold(text.indices) })

        val last = viewerEntries(RichTextDocument(listOf(item))).last().content as ViewerContent.Text

        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Bold(0..0)), last.block.spans)
    }

    @Test
    fun `an unknown block shows its text and one without text nothing`() {
        val type = RichTextBlockType.Unknown("poll", "{}")

        assertTrue(entriesOf(RichTextBlock(type = type)).isEmpty())
        assertIs<ViewerContent.Text>(entriesOf(RichTextBlock("question", type)).single().content)
    }

    @Test
    fun `spacing depends on what is above`() {
        val entries = entriesOf(
            RichTextBlock("a"), RichTextBlock("b", isLineBreak = true), bullet("c"), bullet("d"), code("e", listDepth = 1), bullet("f"),
        )

        assertEquals(
            listOf(ViewerGap.None, ViewerGap.None, ViewerGap.Block, ViewerGap.Item, ViewerGap.Block, ViewerGap.Block),
            entries.map { it.gap },
        )
    }
}
