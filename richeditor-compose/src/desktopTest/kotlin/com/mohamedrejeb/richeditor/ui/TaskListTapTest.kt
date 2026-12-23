package com.mohamedrejeb.richeditor.ui

import com.mohamedrejeb.richeditor.paragraph.type.Checked
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.TaskBoxLength
import com.mohamedrejeb.richeditor.paragraph.type.assertTask
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.runBlocking

/**
 * Issue 126: a tap or a click on the marker of a task list item checks or unchecks it.
 *
 * The marker is text, so the editor finds it by the position of the press in the text
 * layout: the line of the marker and the horizontal span of its characters. The toggle runs
 * when the pointer comes up close to where it went down, before the long press timeout. A
 * read-only or disabled editor does not toggle, and neither does a drag, a long press, or a
 * tap on the text of the item.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class TaskListTapTest {

    private enum class Input { Touch, Mouse }

    @Test
    fun `a tap on the marker checks the item`() = forEachInput { input ->
        runEditorTest { state ->
            tap(input, state, state.markerCenter(item = 0))

            assertEquals(listOf(true, true, false), state.checkedStates())
            assertEquals("$Checked todo $Checked done ☐ nested", state.annotatedString.text)
        }
    }

    @Test
    fun `a tap on the marker of a checked item unchecks it`() = forEachInput { input ->
        runEditorTest { state ->
            tap(input, state, state.markerCenter(item = 1))

            assertEquals(listOf(false, false, false), state.checkedStates())
        }
    }

    @Test
    fun `a tap on the marker of a nested item toggles that item`() = forEachInput { input ->
        runEditorTest { state ->
            tap(input, state, state.markerCenter(item = 2))

            assertEquals(listOf(false, true, true), state.checkedStates())
        }
    }

    @Test
    fun `two taps on the marker restore the state`() = forEachInput { input ->
        runEditorTest { state ->
            tap(input, state, state.markerCenter(item = 0))
            tap(input, state, state.markerCenter(item = 0))

            assertEquals(listOf(false, true, false), state.checkedStates())
        }
    }

    @Test
    fun `a tap on the marker leaves a collapsed caret on the tapped item`() = forEachInput { input ->
        runEditorTest { state ->
            tap(input, state, state.markerCenter(item = 1))

            val item = state.richParagraphList[1]
            val itemStart = item.type.startRichSpan.textRange.min
            val itemEnd = itemStart + "$Checked done".length
            assertTrue(state.selection.collapsed, "selection ${state.selection}")
            assertTrue(state.selection.start in itemStart..itemEnd, "selection ${state.selection}")
        }
    }

    @Test
    fun `a tap on the marker is one undo step`() = forEachInput { input ->
        runEditorTest { state ->
            state.history.clear()

            tap(input, state, state.markerCenter(item = 0))
            assertTrue(state.history.canUndo)
            state.history.undo()
            waitForIdle()

            assertEquals(listOf(false, true, false), state.checkedStates())
            assertFalse(state.history.canUndo)
        }
    }

    @Test
    fun `a tap on the text of an item does not toggle it`() = forEachInput { input ->
        runEditorTest { state ->
            val textStart = state.richParagraphList[0].type.startRichSpan.textRange.max

            tap(input, state, state.layout().getBoundingBox(textStart + 1).center)

            assertEquals(listOf(false, true, false), state.checkedStates())
        }
    }

    @Test
    fun `a tap level with a nested marker but before it does not toggle`() = forEachInput { input ->
        runEditorTest { state ->
            val marker = state.markerCenter(item = 2)
            val markerStart = state.layout().getHorizontalPosition(
                state.richParagraphList[2].type.startRichSpan.textRange.min,
                usePrimaryDirection = true,
            )
            assertTrue(markerStart > 4f, "Expected the nested marker to be indented, was at $markerStart")

            tap(input, state, Offset(x = markerStart / 2f, y = marker.y))

            assertEquals(listOf(false, true, false), state.checkedStates())
        }
    }

    @Test
    fun `a tap on the marker in a read-only editor does not toggle`() = forEachInput { input ->
        runEditorTest(readOnly = true) { state ->
            tap(input, state, state.markerCenter(item = 0))

            assertEquals(listOf(false, true, false), state.checkedStates())
        }
    }

    @Test
    fun `a tap on the marker in a disabled editor does not toggle`() = forEachInput { input ->
        runEditorTest(enabled = false) { state ->
            tap(input, state, state.markerCenter(item = 0))

            assertEquals(listOf(false, true, false), state.checkedStates())
        }
    }

    @Test
    fun `a click with the secondary mouse button on the marker does not toggle`() = runEditorTest { state ->
        val position = nodePositionOf(state, state.markerCenter(item = 0))

        onNodeWithTag(EDITOR_TAG).performMouseInput { rightClick(position) }
        waitForIdle()

        assertEquals(listOf(false, true, false), state.checkedStates())
    }

    @Test
    fun `a click with Shift on the marker selects up to it and does not toggle`() = runEditorTest { state ->
        tap(Input.Mouse, state, state.layout().getBoundingBox(4).center)
        // Longer than a double click.
        mainClock.advanceTimeBy(LONG_PRESS_MILLIS)
        val position = nodePositionOf(state, state.markerCenter(item = 2))

        onNodeWithTag(EDITOR_TAG).performKeyInput { keyDown(Key.ShiftLeft) }
        onNodeWithTag(EDITOR_TAG).performMouseInput { click(position) }
        onNodeWithTag(EDITOR_TAG).performKeyInput { keyUp(Key.ShiftLeft) }
        waitForIdle()

        assertFalse(state.selection.collapsed, "Expected the click to extend the selection")
        assertEquals(listOf(false, true, false), state.checkedStates())
    }

    @Test
    fun `a drag that starts on the marker does not toggle`() = runEditorTest { state ->
        val press = nodePositionOf(state, state.markerCenter(item = 0))

        onNodeWithTag(EDITOR_TAG).performTouchInput {
            down(press)
            moveBy(Offset(x = 0f, y = DRAG_DISTANCE))
            up()
        }
        waitForIdle()

        assertEquals(listOf(false, true, false), state.checkedStates())
    }

    @Test
    fun `a long press on the marker does not toggle`() = runEditorTest { state ->
        val press = nodePositionOf(state, state.markerCenter(item = 0))

        onNodeWithTag(EDITOR_TAG).performTouchInput {
            down(press)
            advanceEventTime(LONG_PRESS_MILLIS)
            up()
        }
        waitForIdle()

        assertEquals(listOf(false, true, false), state.checkedStates())
    }

    @Test
    fun `a tap on the marker toggles inside a padded decoration`() = forEachInput { input ->
        runEditorTest(padded = true) { state ->
            tap(input, state, state.markerCenter(item = 2))

            assertEquals(listOf(false, true, true), state.checkedStates())
        }
    }

    // The decoration does not fill the width, so the editor is as narrow as its minimum
    // width and the indented marker of the nested item is alone on its line.
    @Test
    fun `a tap on a marker that wraps onto its own line toggles the item`() = forEachInput { input ->
        runEditorTest(padded = true, fillDecoration = false) { state ->
            val marker = state.richParagraphList[2].type.startRichSpan.textRange
            val layout = state.layout()
            assertTrue(
                layout.getLineForOffset(marker.min) < layout.getLineForOffset(marker.max),
                "Expected the marker to be alone on its line",
            )

            tap(input, state, state.markerCenter(item = 2))

            assertEquals(listOf(false, true, true), state.checkedStates())
        }
    }

    @Test
    fun `a tap on the marker toggles in a scrolled editor`() = forEachInput { input ->
        val markdown = (1..SCROLLED_ITEM_COUNT).joinToString(separator = "\n") { "- [ ] item $it" }
        runEditorTest(markdown = markdown, height = SCROLLED_EDITOR_HEIGHT) { state ->
            runBlocking { state.scrollState.scrollTo(state.scrollState.maxValue) }
            waitForIdle()
            assertTrue(state.scrollState.value > 0, "Expected the editor to scroll")
            val last = SCROLLED_ITEM_COUNT - 1

            tap(input, state, state.markerCenter(item = last))

            assertEquals(
                List(SCROLLED_ITEM_COUNT) { it == last },
                state.checkedStates(),
            )
        }
    }

    @Test
    fun `a tap on the box of a numbered task toggles it and one on its number does not`() = forEachInput { input ->
        runEditorTest(markdown = "1. [ ] a\n2. [ ] b") { state ->
            val numberStart = state.richParagraphList[1].type.startRichSpan.textRange.min
            tap(input, state, state.layout().getBoundingBox(numberStart).center)
            assertEquals(listOf(false, false), state.checkedStates())

            tap(input, state, state.markerCenter(item = 1))
            assertEquals(listOf(false, true), state.checkedStates())
        }
    }

    @Test
    fun `a box typed with text below moves only its own text`() =
        runEditorTest(markdown = "1. a\n2. b\n\nend") { state ->
            val editor = onNodeWithTag(EDITOR_TAG)
            editor.requestFocus()
            waitForIdle()
            state.selection = TextRange("1. a".length)
            waitForIdle()
            editor.performKeyInput { pressKey(Key.Backspace) }

            "[x] !".forEach {
                editor.performTextInput(it.toString())
                waitForIdle()
            }

            assertEquals("1. $Checked ! 2. b  end", state.annotatedString.text)
            assertEquals(TextRange("1. $Checked !".length), state.selection)
        }

    @Test
    fun `a box typed with a soft keyboard above an empty line leaves that line empty`() {
        listOf(
            "[ ]" to "☐ go  end",
            "1. [ ]" to "1. ☐ go  end",
        ).forEach { (typed, expected) ->
            runEditorTest(markdown = "x") { state ->
                state.setText("\n\nend")
                val editor = onNodeWithTag(EDITOR_TAG)
                editor.requestFocus()
                state.selection = TextRange.Zero
                waitForIdle()

                // No key event, like the commits of a soft keyboard.
                "$typed go".forEach {
                    editor.performTextInput(it.toString())
                    waitForIdle()
                }

                assertEquals(expected, state.annotatedString.text)
                assertEquals(TextRange(expected.length - "  end".length), state.selection)
            }
        }
    }

    @Test
    fun `a box typed in a numbered item with a line break keeps the numbers below`() =
        runEditorTest { state ->
            state.setHtml("<ol><li>A<br>B</li><li>C</li></ol>")
            val editor = onNodeWithTag(EDITOR_TAG)
            editor.requestFocus()
            waitForIdle()
            state.selection = TextRange("1. A".length)
            waitForIdle()
            editor.performKeyInput { pressKey(Key.Backspace) }

            "[ ] ".forEach {
                editor.performTextInput(it.toString())
                waitForIdle()
            }

            assertEquals("1. ☐  B 2. C", state.annotatedString.text)
            val reloaded = RichTextState().apply { setHtml(state.toHtml()) }
            assertEquals("1. ☐  B 2. C", reloaded.annotatedString.text)
        }

    @Test
    fun `a tap in a single-line editor with tasks below its line`() = forEachInput { input ->
        runEditorTest(markdown = "- [ ] a\n- [ ] b\n- [ ] c", singleLine = true) { state ->
            val textStart = state.richParagraphList[0].type.startRichSpan.textRange.max
            tap(input, state, state.layout().getBoundingBox(textStart).center)
            assertEquals(listOf(false, false, false), state.checkedStates())

            tap(input, state, state.markerCenter(item = 0))
            assertEquals(listOf(true, false, false), state.checkedStates())
        }
    }

    @Test
    fun `a tap in a single-line editor that scrolled sideways hits what is drawn there`() = forEachInput { input ->
        LayoutDirection.entries.forEach { direction ->
            val word = if (direction == LayoutDirection.Ltr) "word " else "\u05D0\u05D1\u05D2 "
            runEditorTest(
                markdown = "- [ ] " + word.repeat(WORDS_WIDER_THAN_EDITOR),
                singleLine = true,
                layoutDirection = direction,
            ) { state ->
                val box = state.markerCenter(item = 0)
                runBlocking { state.scrollState.scrollTo(0) }
                waitForIdle()
                // Text that runs right to left starts at the right end of the scrolled line.
                val startOfView = if (direction == LayoutDirection.Ltr) 0 else state.scrollState.maxValue
                val whereTheBoxWas = nodePositionOf(state, box) - Offset(x = startOfView.toFloat(), y = 0f)
                assertTrue(state.scrollState.maxValue > 100, "Expected the editor to scroll sideways")

                runBlocking { state.scrollState.scrollTo(state.scrollState.maxValue) }
                waitForIdle()
                tapNode(input, whereTheBoxWas)
                assertEquals(listOf(false), state.checkedStates(), "$direction: the box is out of view")

                runBlocking { state.scrollState.scrollTo(SMALL_SCROLL) }
                waitForIdle()
                val moved = if (direction == LayoutDirection.Ltr) -SMALL_SCROLL else SMALL_SCROLL
                tapNode(input, whereTheBoxWas + Offset(x = moved.toFloat(), y = 0f))
                assertEquals(listOf(true), state.checkedStates(), "$direction: the box moved")
            }
        }
    }

    @Test
    fun `a swipe that starts on the marker and scrolls a parent does not toggle`() {
        // The parent scrolls by whole pixels, so some of these end a little less than the touch
        // slop away from where they started inside the editor.
        listOf(-10f, 10f, -10.3f, 10.3f, -10.7f, 10.7f).forEach { distance ->
            val scroll = ScrollState(initial = 200)
            runEditorTest(
                markdown = List(SCROLLED_ITEM_COUNT) { "- [ ] item $it" }.joinToString("\n"),
                parentModifier = Modifier.height(SCROLLED_EDITOR_HEIGHT * 2).verticalScroll(scroll),
            ) { state ->
                runBlocking { scroll.scrollTo(200) }
                waitForIdle()
                val editor = onNodeWithTag(EDITOR_TAG).fetchSemanticsNode().positionInRoot
                val press = editor + nodePositionOf(state, state.markerCenter(item = SWIPED_ITEM))
                assertTrue(press.y in 80f..160f, "Expected the box to be in view, was at ${press.y}")
                val step = Offset(x = 0f, y = distance)

                // The editor moves with the finger, so the finger hardly moves inside it.
                onRoot().performTouchInput { down(press) }
                repeat(8) {
                    onRoot().performTouchInput { moveBy(step) }
                    waitForIdle()
                }
                onRoot().performTouchInput { up() }
                waitForIdle()

                assertTrue(scroll.value != 200, "Expected the parent to scroll")
                assertEquals(List(SCROLLED_ITEM_COUNT) { false }, state.checkedStates(), "steps of $distance")
            }
        }
    }

    @Test
    fun `a press that another element used does not check`() =
        runEditorTest(
            parentModifier = Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    // Like a scrolling parent that stops its fling.
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            },
        ) { state ->
            tap(Input.Touch, state, state.markerCenter(item = 0))

            assertEquals(listOf(false, true, false), state.checkedStates())
        }

    /**
     * Runs every input even when one fails, so a failure names all the inputs it affects.
     */
    private fun forEachInput(block: (Input) -> Unit) {
        val failures = Input.entries.mapNotNull { input ->
            runCatching { block(input) }
                .exceptionOrNull()
                ?.let { cause -> input to cause }
        }
        if (failures.isEmpty()) return

        fail(
            message = failures.joinToString(separator = "\n") { (input, cause) -> "$input: ${cause.message}" },
            cause = failures.first().second,
        )
    }

    private fun runEditorTest(
        markdown: String = DOCUMENT_MARKDOWN,
        readOnly: Boolean = false,
        enabled: Boolean = true,
        padded: Boolean = false,
        fillDecoration: Boolean = true,
        height: Dp? = null,
        singleLine: Boolean = false,
        parentModifier: Modifier = Modifier,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        block: DesktopComposeUiTest.(state: RichTextState) -> Unit,
    ) = runDesktopComposeUiTest(width = 480, height = 480) {
        val state = RichTextState()
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                Box(modifier = parentModifier) {
                    BasicRichTextEditor(
                        state = state,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(height?.let { Modifier.height(it) } ?: Modifier)
                            .testTag(EDITOR_TAG),
                        enabled = enabled,
                        readOnly = readOnly,
                        singleLine = singleLine,
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .then(if (fillDecoration) Modifier.fillMaxWidth() else Modifier)
                                    .then(if (padded) Modifier.padding(DECORATION_PADDING) else Modifier),
                                propagateMinConstraints = fillDecoration,
                            ) {
                                innerTextField()
                            }
                        },
                    )
                }
            }
        }
        state.setMarkdown(markdown)
        waitForIdle()

        block(state)
    }

    private fun DesktopComposeUiTest.tap(input: Input, state: RichTextState, inText: Offset) {
        tapNode(input, nodePositionOf(state, inText))
    }

    private fun DesktopComposeUiTest.tapNode(input: Input, position: Offset) {
        when (input) {
            Input.Touch -> onNodeWithTag(EDITOR_TAG).performTouchInput { click(position) }
            Input.Mouse -> onNodeWithTag(EDITOR_TAG).performMouseInput { click(position) }
        }
        waitForIdle()
    }

    /**
     * Converts a position in the text layout to one in the editor node: the decoration moves
     * the text inside the node, and scrolling moves it up.
     */
    private fun DesktopComposeUiTest.nodePositionOf(state: RichTextState, inText: Offset): Offset {
        val node = onNodeWithTag(EDITOR_TAG).fetchSemanticsNode().positionInWindow
        val textOrigin = state.textFieldWindowPosition - node
        return Offset(
            x = inText.x + textOrigin.x,
            y = inText.y + textOrigin.y - state.scrollState.value,
        )
    }

    private fun RichTextState.layout() = checkNotNull(textLayoutResult)

    private fun RichTextState.checkedStates(): List<Boolean> =
        richParagraphList.map { assertTask(it.type).checked == true }

    /** The center of the ballot box of the item, in the text layout. */
    private fun RichTextState.markerCenter(item: Int): Offset =
        layout().getBoundingBox(richParagraphList[item].type.startRichSpan.textRange.max - TaskBoxLength).center

    private companion object {
        const val EDITOR_TAG = "editor"
        const val DOCUMENT_MARKDOWN = "- [ ] todo\n- [x] done\n  - [ ] nested"
        const val DRAG_DISTANCE = 120f
        const val LONG_PRESS_MILLIS = 1_000L
        const val SCROLLED_ITEM_COUNT = 40
        const val SWIPED_ITEM = 20
        const val WORDS_WIDER_THAN_EDITOR = 60
        const val SMALL_SCROLL = 6
        val SCROLLED_EDITOR_HEIGHT = 120.dp
        val DECORATION_PADDING = 24.dp
    }
}
