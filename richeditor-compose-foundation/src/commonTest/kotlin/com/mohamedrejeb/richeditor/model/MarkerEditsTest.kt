package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class MarkerEditsTest {

    @Test
    fun `markers are replaced in the order of the text`() {
        val edits = MarkerEdits(TextFieldValue("9. a 10. b 11. c", TextRange(9, 16)))

        edits.replaceMarker(contentStart = 3, oldLength = 3, newMarker = "")
        assertEquals(13, edits.textLength)
        edits.replaceMarker(contentStart = 6, oldLength = 4, newMarker = "1. ")
        edits.replaceMarker(contentStart = 11, oldLength = 4, newMarker = "2. ")

        assertEquals(TextFieldValue("a 1. b 2. c", TextRange(5, 11)), edits.result())
    }

    @Test
    fun `a marker before the last one can be replaced too`() {
        val edits = MarkerEdits(TextFieldValue("1. a 2. b", TextRange(0)))

        edits.replaceMarker(contentStart = 8, oldLength = 3, newMarker = "ii. ")
        edits.replaceMarker(contentStart = 3, oldLength = 3, newMarker = "")

        assertEquals("a ii. b", edits.result().text)
    }

    @Test
    fun `nothing changes without a replacement`() {
        val value = TextFieldValue("1. a", TextRange(4))

        assertSame(value, MarkerEdits(value).result())
    }
}
