package com.mohamedrejeb.richeditor.image

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrackedTextRangeTest {

    private fun tracked(old: String, range: TextRange, new: String, caret: Int): TrackedTextRange =
        TrackedTextRange(AnnotatedString(old), range).apply { update(AnnotatedString(new), caret) }

    @Test
    fun textAddedBeforeMovesTheRange() {
        assertEquals(TextRange(8), tracked("Hello", TextRange(5), "My Hello", caret = 3).range)
    }

    @Test
    fun textTypedAtThePlaceGoesBehindIt() {
        assertEquals(TextRange(5), tracked("Hello", TextRange(5), "Hello world", caret = 11).range)
    }

    @Test
    fun textRemovedAroundThePlaceMovesItToTheCut() {
        assertEquals(TextRange(1), tracked("Hello", TextRange(3), "Ho", caret = 1).range)
    }

    @Test
    fun aSelectionStaysUnchangedUntilItsTextIsEdited() {
        val range = tracked("one two three", TextRange(4, 7), "one! two three", caret = 4)
        assertEquals(TextRange(5, 8), range.range)
        assertTrue(range.isUnchanged)

        range.update(AnnotatedString("one! to three"), caret = 6)
        assertEquals(TextRange(5, 7), range.range)
        assertFalse(range.isUnchanged)
    }

    @Test
    fun aListMadeOfTheParagraphsKeepsThePlaceInItsParagraph() {
        for (offset in 0..3) {
            val state = RichTextState().setMarkdown("abc\n\ndef")
            val place = state.annotatedString.text.indexOf("def") + offset
            val range = TrackedTextRange(state.annotatedString, TextRange(place))

            state.selection = TextRange(0, state.annotatedString.text.length)
            state.toggleUnorderedList()
            range.update(state.annotatedString, caret = state.selection.min)

            // The start of the paragraph can also be in front of its marker, which the insertion corrects.
            val expected = state.annotatedString.text.indexOf("def") + offset
            assertTrue(range.range.min == expected || offset == 0 && range.range.min == expected - 2, "$offset: ${range.range}")
        }
    }
}
