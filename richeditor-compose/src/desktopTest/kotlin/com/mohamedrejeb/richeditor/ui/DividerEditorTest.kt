package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class DividerEditorTest {

    @Test
    fun `Backspace and Delete remove a divider beside the caret`() = editorTest("<p>a</p><hr><p>b</p>") { state ->
        state.selection = TextRange(6)
        waitForIdle()
        press(Key.Backspace)
        assertEquals("<p>a</p><p>b</p>", state.toHtml())
        state.history.undo()

        state.selection = TextRange(1)
        waitForIdle()
        press(Key.Delete)
        assertEquals("<p>a</p><p>b</p>", state.toHtml())
        assertEquals("a b", state.textFieldState.text.toString())
        assertEquals(TextRange(1), state.selection)
        state.history.undo()
        assertEquals("<p>a</p><hr><p>b</p>", state.toHtml())
    }

    @Test
    fun `Backspace on an empty line below a divider removes the divider`() =
        editorTest("<p>a</p><hr><p></p>") { state ->
            state.selection = TextRange(state.annotatedString.length)
            waitForIdle()
            press(Key.Backspace)
            assertEquals("<p>a</p><p><br></p>", state.toHtml())
        }

    @Test
    fun `Delete on an empty line above a divider removes the line`() =
        editorTest("<p>a</p><p></p><hr><p>b</p>") { state ->
            state.selection = TextRange(2)
            waitForIdle()
            press(Key.Delete)
            assertEquals("<p>a</p><hr><p>b</p>", state.toHtml())
        }

    @Test
    fun `typing beside a divider goes to a line of its own`() = editorTest("<p>a</p><hr><p>b</p>") { state ->
        state.selection = TextRange(5)
        waitForIdle()
        onNodeWithTag(EditorTag).performTextInput("c")
        onNodeWithTag(EditorTag).performTextInput("d")
        waitForIdle()
        assertEquals("<p>a</p><hr><p>cd</p><p>b</p>", state.toHtml())
        assertEquals("a --- cd b", state.textFieldState.text.toString())
        assertEquals(TextRange(8), state.selection)
    }

    @Test
    fun `a divider is a line across the editor without its text`() = editorTest("<p>a</p><hr><p>b</p>") { state ->
        state.config.dividerColor = Color.Red
        waitForIdle()
        val layout = checkNotNull(state.textLayoutResult)
        val pixels = onNodeWithTag(EditorTag).captureToImage().toPixelMap()
        val rows = layout.getLineTop(1).toInt() until layout.getLineBottom(1).toInt()
        for (x in listOf(1, 150, 298)) assertEquals(1, rows.count { pixels[x, it] != Color.White }, "at $x")
    }

    private fun DesktopComposeUiTest.press(key: Key) {
        onNodeWithTag(EditorTag).performKeyInput { pressKey(key) }
        waitForIdle()
    }

    private fun editorTest(
        html: String,
        singleLine: Boolean = false,
        block: DesktopComposeUiTest.(RichTextState) -> Unit,
    ) = runDesktopComposeUiTest(width = 300, height = 200) {
        val state = RichTextState()
        setContent {
            BasicRichTextEditor(
                state = state,
                modifier = Modifier.background(Color.White).fillMaxSize().testTag(EditorTag),
                singleLine = singleLine,
            )
        }
        state.setHtml(html)
        onNodeWithTag(EditorTag).requestFocus()
        waitForIdle()
        block(state)
    }

    private companion object {
        const val EditorTag = "editor"
    }
}
