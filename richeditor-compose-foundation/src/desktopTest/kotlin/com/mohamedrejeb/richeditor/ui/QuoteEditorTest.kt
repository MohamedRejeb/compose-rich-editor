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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.codeBlockBaseStyle
import com.mohamedrejeb.richeditor.model.codeTexts
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class QuoteEditorTest {

    @Test
    fun `keys leave a quote`() = editorTest("<p>a</p><blockquote><p>b</p></blockquote>") { state ->
        state.selection = TextRange(2)
        waitForIdle()
        press(Key.Backspace)
        assertEquals("<p>a</p><p>b</p>", state.toHtml())
        assertEquals("a b", state.textFieldState.text.toString())

        state.toggleQuote()
        state.selection = TextRange(3)
        waitForIdle()
        press(Key.Enter)
        press(Key.Enter)
        onNodeWithTag(EditorTag).performTextInput("c")
        waitForIdle()
        assertEquals("<p>a</p><blockquote><p>b</p></blockquote><p>c</p>", state.toHtml())
    }

    @Test
    fun `Backspace on the empty first line of a quote leaves it`() =
        editorTest("<p>a</p><blockquote><p></p><p>b</p></blockquote>") { state ->
            state.selection = TextRange(2)
            waitForIdle()
            press(Key.Backspace)
            assertEquals("<p>a</p><p><br></p><blockquote><p>b</p></blockquote>", state.toHtml())
            press(Key.Backspace)
            assertEquals("<p>a</p><blockquote><p>b</p></blockquote>", state.toHtml())
        }

    @Test
    fun `Backspace before the first character leaves the quote there`() =
        editorTest("<blockquote><p>a</p></blockquote>") { state ->
            state.selection = TextRange.Zero
            waitForIdle()
            press(Key.Backspace)
            assertEquals("<p>a</p>", state.toHtml())
            state.history.undo()
            assertEquals("<blockquote><p>a</p></blockquote>", state.toHtml())
        }

    @Test
    fun `each quote has a bar and room before its text`() =
        editorTest("<p>a</p><blockquote><p>b</p><blockquote><p>c</p></blockquote></blockquote>") { state ->
            state.config.quoteStyle = QuoteStyle(barColor = Color.Red, barWidth = 4.dp, contentPadding = 6.dp)
            waitForIdle()
            val layout = checkNotNull(state.textLayoutResult)
            assertEquals(listOf(0f, 10f, 20f), listOf(0, 2, 4).map { layout.getHorizontalPosition(it, usePrimaryDirection = true) })

            val pixels = onNodeWithTag(EditorTag).captureToImage().toPixelMap()
            fun isBar(x: Int, line: Int) = pixels[x, ((layout.getLineTop(line) + layout.getLineBottom(line)) / 2).toInt()] == Color.Red
            assertEquals(listOf(false, true, true), listOf(0, 1, 2).map { isBar(2, it) })
            assertEquals(listOf(false, false, true), listOf(0, 1, 2).map { isBar(12, it) })
        }

    @Test
    fun `quotes below the last line are not drawn`() =
        editorTest("<p>a</p><blockquote><p>b</p></blockquote>", singleLine = true) { state ->
            onNodeWithTag(EditorTag).captureToImage()
            assertEquals("a b", state.annotatedString.text)
        }

    @Test
    fun `bars are drawn where the editor is scrolled to`() =
        editorTest("<blockquote>" + "<p>a</p>".repeat(100) + "</blockquote>" + "<p>b</p>".repeat(2)) { state ->
            state.config.quoteStyle = QuoteStyle(barColor = Color.Red, barWidth = 4.dp, contentPadding = 6.dp)
            fun redRows() = onNodeWithTag(EditorTag).captureToImage().toPixelMap().let { pixels ->
                (0 until pixels.height).count { pixels[2, it] == Color.Red }
            }
            runOnIdle { runBlocking { state.scrollState.scrollTo(0) } }
            assertEquals(200, redRows())
            runOnIdle { runBlocking { state.scrollState.scrollTo(state.scrollState.maxValue / 2) } }
            assertEquals(200, redRows())
            runOnIdle { runBlocking { state.scrollState.scrollTo(state.scrollState.maxValue) } }
            val layout = checkNotNull(state.textLayoutResult)
            assertEquals(layout.getLineBottom(99) - state.scrollState.maxValue, redRows().toFloat(), 1f)
        }

    @Test
    fun `code in a quote takes the color of the quote and its own size once`() {
        val state = RichTextState()
        state.config.codeBlockTextStyle = SpanStyle(fontSize = 2.em)
        state.config.quoteStyle = QuoteStyle(textColor = Color.Red)
        state.setHtml("<blockquote><pre><code>a</code></pre></blockquote>")

        val code = state.renderedCodeBlocks.codeTexts(state.annotatedString, emptyList(), state.config.codeBlockBaseStyle())

        assertEquals(listOf(SpanStyle(color = Color.Red)), code.single().spanStyles.map { it.item }.filter { it != SpanStyle() })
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
