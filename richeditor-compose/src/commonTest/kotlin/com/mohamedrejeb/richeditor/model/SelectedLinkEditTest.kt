package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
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
    fun `an update of a selected link can be undone`() {
        val state = stateOf(plain)
        val before = state.toHtml()
        state.selection = TextRange(4, 8)
        state.updateLink("https://c.d")
        assertTrue(state.history.undo())
        assertEquals(before, state.toHtml())
    }
}
