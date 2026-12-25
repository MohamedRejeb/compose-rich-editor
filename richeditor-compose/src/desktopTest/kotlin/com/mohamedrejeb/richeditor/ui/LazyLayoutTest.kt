package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.documentLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.math.abs

/** An editor that lays out only a part must do the same as one that lays out everything. */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class LazyLayoutTest {

    @Test
    fun `only a part of a long document is laid out`() = runLongEditor { state ->
        val laidOut = assertNotNull(state.textLayoutResult).layoutInput.text.length
        assertTrue(laidOut < state.annotatedString.length / 3, "$laidOut of ${state.annotatedString.length}")
        assertEquals(state.annotatedString.text, state.textFieldState.text.toString())
    }

    @Test
    fun `a short document and an editor without it are laid out as a whole`() {
        runLongEditor(paragraphs = 91) { state ->
            assertEquals(state.annotatedString.length, assertNotNull(state.textLayoutResult).layoutInput.text.length)
        }
        runLongEditor(lazy = false) { state ->
            assertEquals(state.annotatedString.length, assertNotNull(state.textLayoutResult).layoutInput.text.length)
            assertNull(state.textLayoutOwner?.window)
        }
    }

    @Test
    fun `typing in the middle changes only that place`() = runLongEditor { state ->
        val before = state.annotatedString.text
        val at = before.indexOf("Paragraph 200 ")
        click(state, at)
        onNodeWithTag(EDITOR).performTextInput("new ")
        waitForIdle()
        assertEquals(before.replaceRange(at, at, "new "), state.annotatedString.text)
    }

    @Test
    fun `a click on an empty line puts the caret on it`() = runLongEditor { state ->
        val empty = state.annotatedString.text.indexOf("Paragraph 202 ") - 1
        click(state, empty)
        assertEquals(TextRange(empty), state.selection)
    }

    @Test
    fun `a drag past the screen keeps its start`() {
        for (down in listOf(true, false)) runLongEditor { state ->
            val start = state.annotatedString.text.indexOf("Paragraph 200 ") + 5
            show(state, start)
            fun move(y: Float) {
                onNodeWithTag(EDITOR).performMouseInput { moveTo(Offset(40f, y)) }
                waitForIdle()
            }
            onNodeWithTag(EDITOR).performMouseInput { moveTo(placeOf(state, start)); press() }
            waitForIdle()
            repeat(60) { move(if (down) 420f + it else -20f - it) }
            onNodeWithTag(EDITOR).performMouseInput { release() }
            waitForIdle()
            assertTrue(state.selection.length > 1_000, "${state.selection}")
            assertEquals(start, if (down) state.selection.min else state.selection.max)
        }
    }

    @Test
    fun `a screen reader gets the whole text and cannot lose a part of it`() = runLongEditor { state ->
        val text = state.annotatedString.text
        val node = onNodeWithTag(EDITOR)
        val read = node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text
        assertEquals(text, read)

        val at = text.indexOf("Paragraph 300 ")
        node.performSemanticsAction(SemanticsActions.SetSelection) { it(at, at + 9, false) }
        waitForIdle()
        assertEquals(TextRange(at, at + 9), state.selection)
        assertEquals(TextRange(at, at + 9), node.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])

        // What an accessibility service does to change a word.
        node.performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(read!!.replace("Paragraph 300 ", "Changed "))) }
        waitForIdle()
        assertEquals(text.replace("Paragraph 300 ", "Changed "), state.annotatedString.text)
    }

    @Test
    fun `everything from the caret to the end can be deleted`() = runLongEditor { state ->
        val before = state.annotatedString.text
        val at = before.indexOf("Paragraph 200 ") + 5
        click(state, at)
        onNodeWithTag(EDITOR).performKeyInput {
            withKeysDown(listOf(Key.ShiftLeft, Key.CtrlLeft)) { pressKey(Key.MoveEnd) }
        }
        waitForIdle()
        state.selection = TextRange(at, before.length)
        waitForIdle()
        onNodeWithTag(EDITOR).performKeyInput { pressKey(Key.Backspace) }
        waitForIdle()
        assertEquals(before.substring(0, at), state.annotatedString.text)
        onNodeWithTag(EDITOR).performTextInput("x")
        waitForIdle()
        assertEquals(before.substring(0, at) + "x", state.annotatedString.text)
    }

    @Test
    fun `page keys go as far as in an editor that lays out everything`() {
        fun carets(lazy: Boolean): List<Int> {
            val carets = mutableListOf<Int>()
            runLongEditor(lazy = lazy) { state ->
                click(state, state.annotatedString.text.indexOf("Paragraph 200 "))
                for (key in listOf(Key.PageDown, Key.PageDown, Key.PageDown, Key.PageDown, Key.PageUp, Key.PageUp)) {
                    onNodeWithTag(EDITOR).performKeyInput { pressKey(key) }
                    waitForIdle()
                    carets += state.selection.end
                }
                // The caret is far from the screen, and nothing around it is laid out.
                state.scrollState.dispatchRawDelta(-100_000f)
                waitForIdle()
                onNodeWithTag(EDITOR).performKeyInput { pressKey(Key.PageDown) }
                waitForIdle()
                carets += state.selection.end
            }
            return carets
        }
        assertEquals(carets(lazy = false), carets(lazy = true))
    }

    @Test
    fun `a click with Shift far away selects as in an editor that lays out everything`() {
        fun selection(lazy: Boolean): TextRange {
            var selection = TextRange.Zero
            runLongEditor(lazy = lazy) { state ->
                val text = state.annotatedString.text
                click(state, text.indexOf("Paragraph 100 "))
                val end = text.indexOf("Paragraph 300 ") + 5
                scrollTo(state, end)
                onNodeWithTag(EDITOR).performKeyInput { keyDown(Key.ShiftLeft) }
                onNodeWithTag(EDITOR).performMouseInput { click(placeOf(state, end)) }
                onNodeWithTag(EDITOR).performKeyInput { keyUp(Key.ShiftLeft) }
                waitForIdle()
                selection = state.selection
                assertEquals(text.indexOf("Paragraph 100 "), selection.start)
            }
            return selection
        }
        assertEquals(selection(lazy = false), selection(lazy = true))
    }

    @Test
    fun `scrolling away from the caret stays there when guessed heights were wrong`() = runLongEditor { state ->
        click(state, state.annotatedString.text.indexOf("Paragraph 100 "))
        repeat(4) {
            state.scrollState.dispatchRawDelta(900f)
            val scroll = state.scrollState.value
            waitForIdle()
            assertTrue(abs(state.scrollState.value - scroll) < 200, "$scroll became ${state.scrollState.value}")
        }
    }

    @Test
    fun `the text is as high as in an editor that lays out everything`() {
        fun height(lazy: Boolean): Int {
            var height = 0
            runLongEditor(lazy = lazy) { state ->
                waitForIdle()
                height = state.scrollState.maxValue
                state.scrollState.dispatchRawDelta(height / 2f)
                waitForIdle()
                assertEquals(height, state.scrollState.maxValue)
            }
            return height
        }
        assertEquals(height(lazy = false), height(lazy = true))
    }

    @Test
    fun `an undo keeps the known heights`() = runLongEditor { state ->
        val at = state.annotatedString.text.indexOf("Paragraph 200 ")
        click(state, at)
        onNodeWithTag(EDITOR).performTextInput("x")
        waitForIdle()
        val scroll = state.scrollState.value
        state.history.undo()
        waitForIdle()
        assertEquals(scroll, state.scrollState.value)
    }

    private fun DesktopComposeUiTest.show(state: RichTextState, offset: Int) {
        state.selection = TextRange(offset)
        waitForIdle()
        repeat(5) {
            val layout = state.documentLayout()!!
            val top = layout.getLineTop(layout.getLineForOffset(offset))
            state.scrollState.dispatchRawDelta(top - 200f - state.scrollState.value)
            waitForIdle()
        }
        // Away from it, so the click has something to do.
        state.selection = TextRange(offset + 30)
        waitForIdle()
    }

    /** Scrolls without the caret, in steps, because the place of what is not laid out is a guess. */
    private fun DesktopComposeUiTest.scrollTo(state: RichTextState, offset: Int) {
        repeat(20) {
            val y = placeOf(state, offset).y
            if (y in 100f..300f && state.textLayoutOwner?.window?.map?.isHidden(TextRange(offset)) != true) return
            state.scrollState.dispatchRawDelta(if (abs(y) < 700) y - 200 else if (y > 0) 500f else -500f)
            waitForIdle()
        }
    }

    private fun placeOf(state: RichTextState, offset: Int): Offset =
        state.documentLayout()!!.getCursorRect(offset).center - Offset(0f, state.scrollState.value.toFloat())

    private fun DesktopComposeUiTest.click(state: RichTextState, offset: Int) {
        show(state, offset)
        onNodeWithTag(EDITOR).performMouseInput { click(placeOf(state, offset)) }
        waitForIdle()
    }

    private fun runLongEditor(
        paragraphs: Int = 401,
        lazy: Boolean = true,
        test: DesktopComposeUiTest.(RichTextState) -> Unit,
    ) = runDesktopComposeUiTest {
        val state = RichTextState()
        state.config.lazyLayoutEnabled = lazy
        state.setText(
            (0 until paragraphs).joinToString("\n") {
                if (it % 2 == 1) "" else "Paragraph $it with words that are long enough to fill more than one line of this editor"
            }
        )
        setContent { BasicRichTextEditor(state, Modifier.fillMaxWidth().height(400.dp).testTag(EDITOR)) }
        waitForIdle()
        test(state)
    }

    private companion object {
        const val EDITOR = "editor"
    }
}
