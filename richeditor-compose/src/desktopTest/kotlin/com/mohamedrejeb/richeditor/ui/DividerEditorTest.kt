package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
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
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.RichTextSuggestedEditDriver
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    @Test
    fun `a URL pasted behind a divider becomes a link`() = editorTest("<p>a</p><hr><p>b</p>") { state ->
        state.config.autoLinkEnabled = true
        state.selection = TextRange(5)
        waitForIdle()
        onNodeWithTag(EditorTag).performTextInput("https://a.b")
        waitForIdle()
        assertTrue("<hr><p><a href=\"https://a.b\"" in state.toHtml(), state.toHtml())
    }

    @Test
    fun `centered text does not shorten the line`() = runDesktopComposeUiTest(width = 300, height = 200) {
        val state = RichTextState().setHtml("<p>a</p><hr><p>b</p>")
        state.config.dividerColor = Color.Red
        setContent {
            BasicRichTextEditor(
                state = state,
                textStyle = TextStyle(textAlign = TextAlign.Center),
                modifier = Modifier.background(Color.White).fillMaxSize().testTag(EditorTag),
            )
        }
        val pixels = onNodeWithTag(EditorTag).captureToImage().toPixelMap()
        assertEquals(1, (0 until 200).count { y -> (0 until 300).all { x -> pixels[x, y] == Color.Red } })
    }

    @Test
    fun `a line stays inside the padding of the editor`() = LayoutDirection.entries.forEach { direction -> runDesktopComposeUiTest(width = 300, height = 200) {
        val state = RichTextState().setHtml("<p>a</p><hr>".repeat(40))
        state.config.dividerColor = Color.Red
        val padding = PaddingValues(start = 20.dp, top = 30.dp, end = 40.dp, bottom = 30.dp)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) { BasicRichTextEditor(
                state = state,
                contentPadding = padding,
                decorationBox = { innerTextField -> Box(Modifier.padding(padding)) { innerTextField() } },
                modifier = Modifier.background(Color.White).fillMaxSize().testTag(EditorTag),
            ) }
        }
        for (scroll in listOf(0, state.scrollState.maxValue / 2, state.scrollState.maxValue)) {
            runOnIdle { runBlocking { state.scrollState.scrollTo(scroll) } }
            val pixels = onNodeWithTag(EditorTag).captureToImage().toPixelMap()
            val red = (0 until 200).flatMap { y -> (0 until 300).filter { x -> pixels[x, y] == Color.Red }.map { x -> x to y } }
            assertEquals(if (direction == LayoutDirection.Ltr) 20 to 259 else 40 to 279, red.minOf { it.first } to red.maxOf { it.first })
            assertTrue(red.all { it.second in 30 until 170 })
        }
    } }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun composeBesideDivider(position: Int, change: RichTextState.() -> Unit, check: (RichTextState) -> Unit) =
        runDesktopComposeUiTest(width = 300, height = 200) {
            val state = RichTextState().setHtml("<p>a</p><hr><p>b</p>")
            var request: PlatformTextInputMethodRequest? = null
            setContent {
                InterceptPlatformTextInput({ newRequest, _ -> request = newRequest; awaitCancellation() }) {
                    BasicRichTextEditor(state = state, modifier = Modifier.fillMaxSize().testTag(EditorTag))
                }
            }
            onNodeWithTag(EditorTag).requestFocus()
            state.selection = TextRange(position)
            waitForIdle()
            runOnIdle { checkNotNull(request).editText { setComposingText("ni", 1) } }
            waitForIdle()
            runOnIdle {
                assertTrue(state.composition != null)
                state.change()
                check(state)
            }
        }

    @Test
    fun `paragraph functions change a composed word and not the divider beside it`() {
        val changes = listOf<Pair<RichTextState.() -> Unit, String>>(
            Pair({ toggleUnorderedList() }, "<ul><li>ni</li></ul>"),
            Pair({ toggleOrderedList() }, "<ol><li>ni</li></ol>"),
            Pair({ addTaskList() }, "ni</li></ul>"),
            Pair({ setHeadingStyle(HeadingStyle.H1) }, "<h1>ni</h1>"),
            Pair({ addParagraphStyle(ParagraphStyle(textAlign = TextAlign.Center)) }, "<p style=\"text-align: center;\">ni</p>"),
            Pair({ toggleParagraphStyle(ParagraphStyle(textAlign = TextAlign.Center)) }, "<p style=\"text-align: center;\">ni</p>"),
            Pair({ toggleQuote() }, "<blockquote><p>ni</p></blockquote>"),
            Pair({ insertDivider() }, "<p>ni</p><hr>"),
            Pair({ insertMarkdownAfterSelection("x") }, "<p>nix</p>"),
            Pair({ insertHtmlAfterSelection("<p>x</p>") }, "<p>nix</p>"),
            Pair({ insertHtml("<p>x</p>", selection.min) }, "<p>nix</p>"),
            Pair({ insertMarkdown("x", annotatedString.length) }, "<p>bx</p>"),
            Pair({ suggestMarkdown("x") }, "<p>nix</p>"),
            // The composition ends before the first piece arrives, for example because a button took the focus.
            Pair({
                val edit = RichTextSuggestedEditDriver(this, selection)
                textFieldState.edit { }
                separateDividersAfterInput()
                edit.show("x")
                edit.finish()
            }, "<p>nix</p>"),
        )
        for (position in listOf(5, 2)) changes.forEachIndexed { index, (change, expected) ->
            composeBesideDivider(position, change) { state ->
                val html = state.toHtml()
                val message = "$index at $position: $html"
                assertTrue(expected in html, message)
                assertTrue(if (position == 2) html.indexOf("ni") < html.indexOf("<hr>") else html.indexOf("<hr>") < html.indexOf("ni"), message)
                assertFalse("<blockquote><hr>" in html || "<hr></blockquote>" in html, message)
                assertEquals(state.annotatedString.text, state.textFieldState.text.toString(), message)
                state.history.undo()
                assertTrue("<p>ni</p>" in state.toHtml(), "$message, undone: ${state.toHtml()}")
            }
        }
    }

    @Test
    fun `new styles and a copy keep the caret behind a composed word`() {
        for (position in listOf(5, 2)) {
            for (change in listOf<RichTextState.() -> Unit>({ invalidateStyles() }, { config.linkColor = Color.Red }))
                composeBesideDivider(position, change) { state ->
                    assertTrue(state.composition != null)
                    assertEquals(TextRange(position + 2), state.selection)
                }
            composeBesideDivider(position, {}) { state ->
                val copy = state.copy()
                assertEquals("ni", copy.annotatedString.text.substring(0, copy.selection.min).takeLast(2))
                assertEquals(state.toHtml(), copy.toHtml())
            }
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun `a composed word beside a divider stays whole`() {
        for ((position, expected) in listOf(5 to "a --- に b", 2 to "a に --- b")) runDesktopComposeUiTest(width = 300, height = 200) {
            val state = RichTextState().setHtml("<p>a</p><hr><p>b</p>")
            var request: PlatformTextInputMethodRequest? = null
            setContent {
                InterceptPlatformTextInput({ newRequest, _ -> request = newRequest; awaitCancellation() }) {
                    BasicRichTextEditor(state = state, modifier = Modifier.fillMaxSize().testTag(EditorTag))
                }
            }
            onNodeWithTag(EditorTag).requestFocus()
            state.selection = TextRange(position)
            waitForIdle()
            for (composed in listOf("n", "ni", "に")) {
                runOnIdle { checkNotNull(request).editText { setComposingText(composed, 1) } }
                waitForIdle()
                assertEquals(1, state.annotatedString.text.split(composed).size - 1, "$composed at $position")
                // An app can save at any time.
                assertTrue("<p>$composed</p>" in state.toHtml() && "<hr>" in state.toHtml(), state.toHtml())
                assertTrue(composed in state.toMarkdown().lines(), state.toMarkdown())
                assertTrue(state.toRichTextDocument().blocks.any { it.text == composed }, "$composed at $position")
                assertTrue(composed in state.toText().lines(), state.toText())
                val saved = checkNotNull(with(RichTextState.saverFor { RichTextState() }) { SaverScope { true }.save(state) })
                val restored = checkNotNull(RichTextState.saverFor { RichTextState() }.restore(saved))
                assertEquals(composed, restored.annotatedString.text.substring(0, restored.selection.min).takeLast(composed.length))
            }
            runOnIdle { checkNotNull(request).editText { finishComposingText() } }
            waitForIdle()
            assertEquals(expected, state.annotatedString.text)
            assertEquals(expected, state.textFieldState.text.toString())
            val caret = state.selection
            while (state.history.canUndo) {
                state.history.undo()
                waitForIdle()
                assertTrue(state.selection.min == position || state.annotatedString.text[state.selection.min] == ' ', "${state.annotatedString.text} ${state.selection}")
            }
            assertEquals("<p>a</p><hr><p>b</p>", state.toHtml())
            while (state.history.canRedo) state.history.redo()
            assertEquals(expected, state.annotatedString.text)
            assertEquals(caret, state.selection)
        }
    }

    @Test
    fun `redo puts the caret behind text typed beside a divider`() = editorTest("<p>a</p><hr><p>b</p>") { state ->
        state.selection = TextRange(5)
        waitForIdle()
        onNodeWithTag(EditorTag).performTextInput("x")
        waitForIdle()
        assertEquals(TextRange(7), state.selection)
        state.history.undo()
        assertEquals(TextRange(5), state.selection)
        state.history.redo()
        assertEquals("a --- x b", state.annotatedString.text)
        assertEquals(TextRange(7), state.selection)
    }

    @Test
    fun `redo below a divider keeps the numbers of a list`() = editorTest("<ol><li>a</li></ol><hr><ol><li>b</li><li>c</li></ol>") { state ->
        state.selection = TextRange(state.annotatedString.text.indexOf("---"))
        waitForIdle()
        press(Key.Backspace)
        val html = state.toHtml()
        val text = state.annotatedString.text
        val caret = state.selection
        state.history.undo()
        state.history.redo()
        assertEquals(html, state.toHtml())
        assertEquals(text, state.annotatedString.text)
        assertEquals(caret, state.selection)
    }

    @Test
    fun `an edit away from a divider keeps the staged styles and does no second pass`() = editorTest("<p>a</p><hr>") { state ->
        state.config.inlineTypingShortcutsEnabled = true
        state.selection = TextRange(1)
        waitForIdle()
        for (letter in " **bold**") onNodeWithTag(EditorTag).performTextInput(letter.toString())
        waitForIdle()
        for (letter in " on") onNodeWithTag(EditorTag).performTextInput(letter.toString())
        waitForIdle()
        assertEquals("<p>a <b>bold</b> on</p><hr>", state.toHtml())
        assertEquals(0, state.inputsBesideDivider)
    }

    @Test
    fun `a style staged beside a divider stays when the text gets its own line`() = editorTest("<p>a</p><hr>") { state ->
        state.config.inlineTypingShortcutsEnabled = true
        state.selection = TextRange(5)
        waitForIdle()
        for (letter in "**b** on") {
            onNodeWithTag(EditorTag).performTextInput(letter.toString())
            waitForIdle()
        }
        assertEquals("<p>a</p><hr><p><b>b</b> on</p>", state.toHtml())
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
