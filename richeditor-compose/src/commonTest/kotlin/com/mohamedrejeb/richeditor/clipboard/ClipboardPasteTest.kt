package com.mohamedrejeb.richeditor.clipboard

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the web clipboard handlers paste. They write to the state themselves, so nothing of the editor does this for them. */
@OptIn(ExperimentalRichTextApi::class)
class ClipboardPasteTest {

    private fun stateOf(markdown: String, selection: TextRange) = RichTextState().apply {
        setMarkdown(markdown)
        this.selection = selection
    }

    private fun RichTextState.paste(html: String? = null, text: String? = null, maxLength: Int = Int.MAX_VALUE) =
        pasteFromClipboard(html = html, plainText = text, maxLength = maxLength)

    @Test
    fun plainTextOverASelectionIsOneUndoStepAndKeepsItsStyle() {
        val state = stateOf("one **two** three", TextRange(4, 7))

        assertTrue(state.paste(text = "new"))

        assertEquals("one **new** three", state.toMarkdown())
        assertEquals(TextRange(7), state.selection)
        state.history.undo()
        assertEquals("one **two** three", state.toMarkdown())
        assertFalse(state.history.canUndo)
    }

    @Test
    fun anAddressPastedOverALinkReplacesTheLink() {
        val state = stateOf("see https://a.com", TextRange(4))
        state.addLinkToTextRange(url = "https://a.com", textRange = TextRange(4, 17))
        state.selection = TextRange(4, 17)

        state.paste(text = "https://b.com")

        assertEquals("see https://b.com", state.annotatedString.text)
        state.selection = TextRange(15)
        assertEquals("https://b.com", state.selectedLinkUrl)
    }

    @Test
    fun aMentionIsReplacedWhole() {
        val state = stateOf("", TextRange.Zero)
        state.setHtml("<span data-trigger=\"user\" data-id=\"1\">@john</span>")
        assertEquals("@john", state.annotatedString.text)
        state.selection = TextRange(0, 5)

        state.paste(text = "@jane")

        assertEquals("@jane", state.annotatedString.text)
    }

    @Test
    fun aSpacePastedOverAParagraphBreakJoinsTheParagraphs() {
        val state = stateOf("one\n\ntwo", TextRange.Zero)
        state.selection = TextRange(0, state.annotatedString.text.length)

        state.paste(text = "one two")

        assertEquals("one two", state.toText())
    }

    @Test
    fun htmlOverASelectionIsOneUndoStep() {
        val state = stateOf("one two three", TextRange(4, 7))

        assertTrue(state.paste(html = "<b>new</b>", text = "new"))

        assertEquals("one **new** three", state.toMarkdown())
        state.history.undo()
        assertEquals("one two three", state.toMarkdown())
        assertFalse(state.history.canUndo)
    }

    @Test
    fun aPasteThatIsTooLongDoesNothing() {
        listOf(
            { state: RichTextState -> state.paste(text = "12345678", maxLength = 10) },
            { state: RichTextState -> state.paste(html = "<b>12345678</b>", text = "12345678", maxLength = 10) },
            // The two formats of the clipboard need not hold the same text.
            { state: RichTextState -> state.paste(html = "<b>12345678</b>", text = "1", maxLength = 10) },
        ).forEach { paste ->
            val state = stateOf("abcdef", TextRange(1, 3))

            assertTrue(paste(state), "handled, so that the browser does not paste it either")

            assertEquals("abcdef", state.annotatedString.text)
            assertEquals(TextRange(1, 3), state.selection)
            assertFalse(state.history.canUndo)
        }
    }

    @Test
    fun aPasteUpToTheLimitFits() {
        val plain = stateOf("abcdef", TextRange(1, 3))
        plain.paste(text = "123456", maxLength = 10)
        assertEquals("a123456def", plain.annotatedString.text)

        val rich = stateOf("abcdef", TextRange(1, 3))
        rich.paste(html = "<b>123456</b>", text = "123456", maxLength = 10)
        assertEquals("a**123456**def", rich.toMarkdown())
    }

    @Test
    fun listMarkersCountForTheLimit() {
        val html = "<ul><li>ab</li><li>cd</li></ul>"
        val state = stateOf("", TextRange.Zero)
        state.paste(html = html, text = "ab\ncd", maxLength = 5)
        assertEquals("", state.annotatedString.text)

        state.paste(html = html, text = "ab\ncd")
        assertTrue(state.annotatedString.text.length > 5)
    }

    @Test
    fun lineBreaksOfWindowsStartParagraphs() {
        val state = stateOf("", TextRange.Zero)

        state.paste(text = "one\r\ntwo")

        assertEquals("one\ntwo", state.toText())
    }

    @Test
    fun withoutRichPasteOnlyTheTextIsPasted() {
        val state = stateOf("**bold**", TextRange(4))
        state.config.richClipboardEnabled = false

        state.paste(html = "<i>x</i>", text = "x")

        assertEquals("**boldx**", state.toMarkdown())
        assertFalse(state.paste(html = "<i>x</i>", text = null))
    }

    @Test
    fun aPastedAddressBecomesALink() {
        val state = stateOf("see ", TextRange(4))
        state.addTextAfterSelection("x ")

        state.paste(text = "https://example.com")

        assertTrue(state.toMarkdown().contains("https://example.com"))
        state.selection = TextRange(state.annotatedString.text.length - 2)
        assertTrue(state.isLink)
        assertEquals(FontWeight.Normal, state.currentSpanStyle.fontWeight ?: FontWeight.Normal)
    }

    @Test
    fun anEmptyClipboardIsNotHandled() {
        val state = stateOf("abc", TextRange(0, 3))

        assertFalse(state.paste())
        assertFalse(state.paste(html = "", text = " "))

        assertEquals("abc", state.annotatedString.text)
    }
}
