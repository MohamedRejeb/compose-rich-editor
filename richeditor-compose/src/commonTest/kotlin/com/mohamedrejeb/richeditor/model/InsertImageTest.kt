package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class InsertImageTest {

    private fun image(url: String = "a.png") = RichSpanStyle.Image(model = url)

    private fun RichTextState.indexOf(text: String) = annotatedString.text.indexOf(text)

    @Test
    fun insertsAtEveryPositionAndUndoRestoresTheText() {
        for (markdown in listOf("Hello **bold** text", "- one\n- two", "1. one\n2. two", "> quote\n\nafter", "# Title\n\ntext", "")) {
            val length = RichTextState().setMarkdown(markdown).annotatedString.text.length
            for (position in 0..length) {
                val state = RichTextState().setMarkdown(markdown)
                val before = state.toHtml()
                val textBefore = state.toText()
                state.insertImage(image(), position)

                assertEquals(1, state.toHtml().split("<img").size - 1, "$markdown at $position: ${state.toHtml()}")
                assertEquals(textBefore, state.toText().replace("\uFFFD", ""), "$markdown at $position")
                assertEquals(length + 1, state.annotatedString.text.length)
                assertEquals(state.annotatedString.text, state.textFieldState.text.toString())
                state.history.undo()
                assertEquals(before, state.toHtml(), "$markdown at $position")
                assertFalse(state.history.canUndo)
            }
        }
    }

    @Test
    fun theImageAtTheStartOfAListItemStaysInThatItem() {
        for (offset in 0..2) {
            val state = RichTextState().setMarkdown("- one\n- two")
            state.insertImage(image(), state.indexOf("two") - offset)
            assertEquals("- one\n- ![](a.png)two", state.toMarkdown())
        }
    }

    @Test
    fun goesAfterTheSelectionAndKeepsIt() {
        val state = RichTextState().setText("one two")
        state.selection = TextRange(0, 3)
        state.insertImage(image())
        assertEquals("one![](a.png) two", state.toMarkdown())
    }

    @Test
    fun theCaretStaysWithItsText() {
        fun caretAfter(caret: Int): Int {
            val state = RichTextState().setText("one two")
            state.selection = TextRange(caret)
            state.insertImage(image(), position = 3)
            return state.selection.min
        }
        assertEquals(1, caretAfter(1))
        assertEquals(4, caretAfter(3))
        assertEquals(6, caretAfter(5))
    }

    @Test
    fun severalImagesReplaceTheRangeAsOneUndoStep() {
        val state = RichTextState().setText("one two three")
        state.replaceWithImages(TextRange(4, 7), listOf(image("a.png"), image("b.png")))
        assertEquals("one ![](a.png)![](b.png) three", state.toMarkdown())
        state.history.undo()
        assertEquals("one two three", state.toText())
        assertFalse(state.history.canUndo)
        state.history.redo()
        assertEquals("one ![](a.png)![](b.png) three", state.toMarkdown())
    }

    @Test
    fun doesNothingInCodeOrWithoutTheFeature() {
        val code = RichTextState().setMarkdown("```\ncode\n```")
        code.insertImage(image(), 2)
        assertEquals("code", code.toText())
        assertFalse(code.history.canUndo)

        val restricted = RichTextState().setText("text")
        restricted.config.features = RichTextFeature.All - RichTextFeature.Image
        restricted.insertImage(image(), 2)
        assertEquals("text", restricted.toText())
        assertFalse(restricted.history.canUndo)
    }

    @Test
    fun typingGoesOnBehindTheImage() {
        val state = RichTextState().setText("a")
        state.insertImage(image())
        state.addTextAfterSelection("b")
        assertEquals("a![](a.png)b", state.toMarkdown())
    }

    @Test
    fun anImageWithoutASizeHasNoneInHtml() {
        val image = image()
        assertEquals(0.sp, image.width)
        assertEquals(0.sp, image.height)
        val state = RichTextState()
        state.insertImage(image)
        assertTrue("width" !in state.toHtml(), state.toHtml())
    }
}
