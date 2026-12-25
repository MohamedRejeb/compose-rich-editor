package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** With exactly the whole link selected, the text before it was taken for the link, so nothing changed. */
class SelectedLinkEditTest {

    private fun stateOf(link: String) = RichTextState().setHtml("<p>See $link now</p>")

    private val plain = "<a href=\"https://a.b\">link</a>"
    private val partlyBold = "<a href=\"https://a.b\">li<b>nk</b></a>"
    private val split = "<a href=\"https://a.b\">li</a><a href=\"https://a.b\"><b>nk</b></a>"

    /** Every selection inside the link at 4..8. A caret at an edge of the link is not in it. */
    private val selections =
        (4..8).flatMap { start -> (start..8).map { TextRange(start, it) } } - TextRange(4) - TextRange(8)

    @Test
    fun `a selected link gets the new address`() {
        for (link in listOf(plain, partlyBold)) for (selection in selections) {
            val state = stateOf(link)
            state.selection = selection
            assertTrue(state.isLink, "$link $selection")
            state.updateLink("https://c.d")
            assertEquals("https://c.d", state.selectedLinkUrl, "$link $selection")
            assertEquals(stateOf(link.replace("a.b", "c.d")).toHtml(), state.toHtml(), "$link $selection")
        }
    }

    @Test
    fun `a selected link is removed`() {
        for (link in listOf(plain, partlyBold)) for (selection in selections) {
            val state = stateOf(link)
            state.selection = selection
            state.removeLink()
            assertFalse(state.isLink, "$link $selection")
            assertFalse("<a" in state.toHtml(), "$link $selection")
            assertEquals("See link now", state.annotatedString.text)
        }
    }

    @Test
    fun `a selected link gives its text`() {
        for (link in listOf(plain, partlyBold)) for (selection in selections) {
            val state = stateOf(link)
            state.selection = selection
            assertEquals("link", state.selectedLinkText, "$link $selection")
        }
        val state = stateOf(plain)
        state.selection = TextRange(0, 8)
        assertNull(state.selectedLinkText)
    }

    @Test
    fun `every part of a link in the selection changes`() {
        val state = stateOf(split)
        state.selection = TextRange(4, 8)
        assertEquals("link", state.selectedLinkText)
        state.updateLink("https://c.d")
        assertEquals(stateOf(split.replace("a.b", "c.d")).toHtml(), state.toHtml())
        state.removeLink()
        assertFalse("<a" in state.toHtml())
    }

    @Test
    fun `a link with a part styled in the editor is one link`() {
        fun styled(part: TextRange) = stateOf(plain).also {
            it.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), part)
        }
        for (part in listOf(TextRange(6, 8), TextRange(5, 7), TextRange(4, 6))) for (selection in selections) {
            val state = styled(part)
            state.selection = selection
            assertEquals("link", state.selectedLinkText, "$part $selection")
            state.updateLink("https://c.d")
            assertFalse("a.b" in state.toHtml(), "$part $selection ${state.toHtml()}")
            assertEquals("link", state.selectedLinkText, "$part $selection")
            state.removeLink()
            assertFalse("<a" in state.toHtml(), "$part $selection ${state.toHtml()}")
            assertEquals("See link now", state.annotatedString.text)
        }
    }

    @Test
    fun `a link to another address in the selection stays`() {
        val state = RichTextState().setHtml("<p><a href=\"https://a.b\">one</a><a href=\"https://e.f\">two</a></p>")
        state.selection = TextRange(0, 6)
        assertEquals("https://a.b", state.selectedLinkUrl)
        assertEquals("one", state.selectedLinkText)
        state.updateLink("https://c.d")
        assertEquals(listOf("https://c.d", "https://e.f"), addresses(state))
        state.removeLink()
        assertEquals(listOf("https://e.f"), addresses(state))
        assertEquals("onetwo", state.annotatedString.text)
    }

    @Test
    fun `a link to another address inside the link stays`() {
        val state = stateOf(plain)
        state.addLinkToTextRange("https://e.f", TextRange(5, 7))
        state.selection = TextRange(5)
        assertEquals("https://a.b", state.selectedLinkUrl)
        assertFalse("in" in state.selectedLinkText.orEmpty(), state.selectedLinkText)
        state.updateLink("https://c.d")
        state.selection = TextRange(5, 7)
        assertEquals("https://e.f", state.selectedLinkUrl)
        assertEquals("in", state.selectedLinkText)
    }

    @Test
    fun `a link whose text was deleted can be edited`() {
        fun emptied() = RichTextState().setHtml("<p>$plain</p>").also {
            it.selection = TextRange(0, 4)
            it.removeSelectedText()
            assertTrue(it.isLink)
        }
        val updated = emptied()
        updated.updateLink("https://c.d")
        assertEquals("https://c.d", updated.selectedLinkUrl)
        val removed = emptied()
        removed.removeLink()
        assertFalse(removed.isLink)
    }

    @Test
    fun `a link added right after another can be edited`() {
        val state = RichTextState().setHtml("<p>a</p><p>b</p>")
        state.selection = TextRange(state.annotatedString.text.length)
        state.addLink("one", "https://a.b")
        state.addLink("two", "https://e.f")
        val start = state.annotatedString.text.indexOf("two")
        state.selection = TextRange(start, start + 3)
        assertEquals("two", state.selectedLinkText)
        state.updateLink("https://c.d")
        assertEquals("https://c.d", state.selectedLinkUrl)
        state.removeLink()
        assertFalse(state.isLink)
    }

    private fun addresses(state: RichTextState) =
        Regex("href=\"([^\"]*)\"").findAll(state.toHtml()).map { it.groupValues[1] }.toList()

    @Test
    fun `an update of a selected link can be undone`() {
        val state = stateOf(plain)
        val before = state.toHtml()
        state.selection = TextRange(4, 8)
        state.updateLink("https://c.d")
        assertTrue(state.history.undo())
        assertEquals(before, state.toHtml())
    }
}
