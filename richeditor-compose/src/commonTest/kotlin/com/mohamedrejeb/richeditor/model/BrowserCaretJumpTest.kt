package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.platform.currentPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** On web, the browser reports its own caret, which is at the end, after code changed the text. */
class BrowserCaretJumpTest {

    private fun jumps(state: RichTextState, edit: TextFieldBuffer.() -> Unit): Boolean {
        var result = false
        state.textFieldState.edit {
            edit()
            result = state.isBrowserCaretJump(this)
            revertAllChanges()
        }
        return result
    }

    private fun changedByCode() = RichTextState().apply {
        setText("one two")
        selection = TextRange(2)
        browserCaretJumps.clear()
        expectBrowserCaretJump(textLength = 7)
    }

    private fun TextFieldBuffer.sameTextWithCaretAt(index: Int) {
        val text = asCharSequence().toString()
        replace(0, length, text)
        selection = TextRange(index)
    }

    @Test
    fun theSameTextWithTheCaretAtTheEndIsTheBrowser() {
        val state = changedByCode()
        assertTrue(jumps(state) { sameTextWithCaretAt(length) })
        assertEquals(TextRange(2), state.selection)
    }

    @Test
    fun onlyTheFirstOneIsTheBrowser() {
        val state = changedByCode()
        jumps(state) { sameTextWithCaretAt(length) }
        assertFalse(jumps(state) { sameTextWithCaretAt(length) })
    }

    @Test
    fun theUserPutsTheCaretElsewhere() =
        assertFalse(jumps(changedByCode()) { sameTextWithCaretAt(3) })

    @Test
    fun theUserPutsTheCaretAtTheEnd() =
        assertFalse(jumps(changedByCode()) { selection = TextRange(length) })

    @Test
    fun theUserTypes() =
        assertFalse(jumps(changedByCode()) { append("x") })

    @Test
    fun withoutAChangeByCodeItIsTheUser() {
        val state = changedByCode()
        state.browserCaretJumps.clear()
        assertFalse(jumps(state) { sameTextWithCaretAt(length) })
    }

    @Test
    fun aReportForTheTextBeforeIsTheBrowserToo() {
        val state = changedByCode()
        state.setText("one two three")
        state.selection = TextRange(2)
        state.browserCaretJumps.clear()
        state.expectBrowserCaretJump(textLength = 7)
        state.expectBrowserCaretJump(textLength = 13)

        assertTrue(jumps(state) { sameTextWithCaretAt(7) })
        assertTrue(jumps(state) { sameTextWithCaretAt(length) })
        assertFalse(jumps(state) { sameTextWithCaretAt(length) })
    }

    @Test
    fun onlyAChangeOfTheTextOnWebLetsTheBrowserMoveItsCaret() {
        val state = RichTextState()
        state.setText("one two")
        assertEquals(currentPlatform.isWeb, state.browserCaretJumps.isNotEmpty())

        state.browserCaretJumps.clear()
        state.selection = TextRange(2)
        assertTrue(state.browserCaretJumps.isEmpty())
    }

    @Test
    fun aReportForALongerTextBeforeDoesNotUseUpTheNext() {
        val state = changedByCode()
        state.browserCaretJumps.clear()
        state.expectBrowserCaretJump(textLength = 13)
        state.expectBrowserCaretJump(textLength = 7)

        assertTrue(jumps(state) { sameTextWithCaretAt(length) })
        assertTrue(jumps(state) { sameTextWithCaretAt(length) })
    }
}
