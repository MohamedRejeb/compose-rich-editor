package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.RichTextSuggestedEdit
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

@OptIn(ExperimentalRichTextApi::class, ExperimentalTestApi::class)
class SuggestedEditEditorTest {

    private val whole = TextRange(0, 3)

    private fun state() = RichTextState().setText("One")

    /** Sends [chunks] one at a time and calls [then] in the middle of the stream. */
    private fun streaming(state: RichTextState, vararg chunks: String, then: suspend (Job, Channel<String>) -> Unit) = runBlocking {
        val channel = Channel<String>(Channel.UNLIMITED)
        val job = launch { state.suggestMarkdown(channel.consumeAsFlow(), whole) }
        chunks.forEach { channel.send(it); settle() }
        settle()
        then(job, channel)
        channel.close()
        job.join()
    }

    private suspend fun settle() = repeat(10) { yield() }

    @Test
    fun `a stream is shown as it arrives and then waits`() {
        val state = state()
        streaming(state, "New **bo") { _, channel ->
            assertEquals("New bo", state.annotatedString.text)
            assertTrue(assertNotNull(state.suggestedEdit).isStreaming)
            channel.send("ld**")
        }
        val edit = assertNotNull(state.suggestedEdit)
        assertFalse(edit.isStreaming)
        assertEquals("New **bold**", edit.markdown)
        assertEquals("New **bold**", state.toMarkdown())
        edit.accept()
        state.history.undo()
        assertEquals("One", state.annotatedString.text)
        assertFalse(state.history.canUndo, "all pieces are one step")
    }

    @Test
    fun `the original stays until there is something to show`() {
        val state = state()
        streaming(state, "**") { _, _ ->
            assertEquals("One", state.annotatedString.text)
            assertEquals(whole, assertNotNull(state.suggestedEdit).textRange)
            assertTrue(state.renderedHighlights.isEmpty())
        }
    }

    @Test
    fun `cancelling keeps what arrived for the user to decide`() {
        val state = state()
        streaming(state, "New **bo") { job, _ -> job.cancelAndJoin() }
        assertEquals("New **bo**", state.toMarkdown())
        assertFalse(assertNotNull(state.suggestedEdit).isStreaming)
        state.suggestedEdit?.reject()
        assertEquals("One", state.annotatedString.text)
    }

    @Test
    fun `cancelling before any text changes nothing`() {
        val state = state()
        streaming(state) { job, _ -> job.cancelAndJoin() }
        assertNull(state.suggestedEdit)
        assertEquals("One", state.annotatedString.text)
        assertFalse(state.history.canUndo)
    }

    @Test
    fun `accept and reject and undo stop the flow and the call returns`() {
        listOf<Pair<String, (RichTextState) -> Unit>>(
            "New" to { it.suggestedEdit?.accept() },
            "One" to { it.suggestedEdit?.reject() },
            "One" to { it.history.undo() },
            "Loaded" to { it.setText("Loaded") },
        ).forEach { (expected, end) ->
            val state = state()
            streaming(state, "New") { job, channel ->
                end(state)
                settle()
                assertTrue(job.isCompleted && !job.isCancelled, expected)
                channel.trySend(" more")
            }
            assertEquals(expected, state.annotatedString.text)
            assertNull(state.suggestedEdit)
        }
    }

    @Test
    fun `a failure and a timeout in the flow reach the caller`() = runBlocking {
        val state = state()
        val failure = assertFailsWith<IllegalStateException> {
            state.suggestMarkdown(flow { emit("New"); error("offline") }, whole)
        }
        assertEquals("offline", failure.message)
        assertEquals("New", state.annotatedString.text)
        state.suggestedEdit?.reject()

        assertFailsWith<TimeoutCancellationException> {
            state.suggestMarkdown(flow { emit("New"); withTimeout(20) { awaitCancellation() } }, whole)
        }
        assertEquals("New", state.annotatedString.text)
        assertFalse(assertNotNull(state.suggestedEdit).isStreaming)
    }

    @Test
    fun `a flow without a pause is shown whole`() = runBlocking {
        val state = state()
        state.suggestMarkdown(flowOf("- a", "\n- ", "b"), whole)
        assertEquals("• a • b", state.annotatedString.text)
    }

    @Test
    fun `pieces that arrive fast are shown together`() = runBlocking {
        val state = state()
        var shown = 0
        val pieces = flow {
            var last = state.annotatedString.text
            repeat(500) {
                emit("word ")
                yield()
                if (state.annotatedString.text != last) shown++
                last = state.annotatedString.text
            }
        }
        state.suggestMarkdown(pieces, whole)
        assertEquals("word ".repeat(500).trim(), state.annotatedString.text)
        assertTrue(shown < 100, "$shown of 500 pieces were shown on their own")
    }

    @Test
    fun `a connection that complains when it is closed is no failure`() = runBlocking {
        for (end in listOf<RichTextSuggestedEdit.() -> Unit>({ accept() }, { reject() })) {
            val state = state()
            state.suggestMarkdown(
                flow {
                    emit("New")
                    try {
                        yield()
                        while (!state.annotatedString.text.startsWith("New")) yield()
                        assertNotNull(state.suggestedEdit).end()
                        awaitCancellation()
                    } finally {
                        error("Canceled")
                    }
                },
                whole,
            )
            assertNull(state.suggestedEdit)
        }
    }

    @Test
    fun `the code behind the call sees the end of the edit`() {
        // Resumes in place, and only `yield` waits, as `Dispatchers.Main.immediate` does.
        val queue = ArrayDeque<Runnable>()
        val immediate = object : CoroutineDispatcher() {
            override fun isDispatchNeeded(context: CoroutineContext) = false
            override fun dispatch(context: CoroutineContext, block: Runnable) = queue.addLast(block).let { }
        }
        for (dispatcher in listOf(Dispatchers.Unconfined, immediate)) for ((expected, change) in listOf<Pair<String, RichTextState.() -> Unit>>(
            "New" to { suggestedEdit?.accept() },
            "One two" to { suggestedEdit?.reject() },
            "One two" to { history.undo() },
            "New!" to { insertMarkdown("!", 3) },
        )) {
            // An edit by the app is only safe where the code behind the call can wait.
            if (expected == "New!" && dispatcher == Dispatchers.Unconfined) continue
            val state = RichTextState().setMarkdown("One two")
            val channel = Channel<String>(Channel.UNLIMITED)
            channel.trySend("New")
            var seen: String? = null
            CoroutineScope(dispatcher).launch {
                state.suggestMarkdown(channel.consumeAsFlow(), TextRange(0, 7))
                seen = state.annotatedString.text
                state.insertMarkdown("X", 0)
            }
            assertEquals("New", state.annotatedString.text)
            change(state)
            while (queue.isNotEmpty()) queue.removeFirst().run()
            assertEquals(expected, seen)
            assertEquals("X$expected", state.annotatedString.text)
            state.history.undo()
            assertEquals(expected, state.annotatedString.text)
        }
    }

    @Test
    fun `slow frames leave time between the pieces`() = runBlocking {
        val state = state()
        val slowFrames = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                delay(100)
                return onFrame(System.nanoTime())
            }
        }
        val shown = mutableSetOf<String>()
        val pieces = flow {
            repeat(120) {
                emit("word ")
                delay(10)
                shown += state.annotatedString.text
            }
        }
        withContext(slowFrames) { state.suggestMarkdown(pieces, whole) }
        assertEquals("word ".repeat(120).trim(), state.annotatedString.text)
        // One in 200 ms for the two frames, and three times the 83 ms that a frame takes too long.
        assertTrue(shown.size <= 5, "${shown.size} texts were shown in 1.2 seconds")
    }

    @Test
    fun `the editor follows the new text unless the user has scrolled away`() {
        for (hasFrames in listOf(true, false)) for (isScrolledAway in listOf(true, false)) runDesktopComposeUiTest(400, 300) {
            val state = RichTextState().setMarkdown((1..100).joinToString("\n\n") { "Paragraph $it" })
            var scope: CoroutineScope? = null
            setContent {
                val composition = rememberCoroutineScope()
                scope = if (hasFrames) composition else CoroutineScope(composition.coroutineContext.minusKey(MonotonicFrameClock))
                BasicRichTextEditor(state = state, modifier = Modifier.height(200.dp).testTag("editor"))
            }
            onNodeWithTag("editor").requestFocus()
            state.selection = state.annotatedString.text.indexOf("Paragraph 3 ").let { TextRange(it, it + 11) }
            waitForIdle()
            val channel = Channel<String>(Channel.UNLIMITED)
            val job = runOnIdle { checkNotNull(scope).launch { state.suggestMarkdown(channel.consumeAsFlow()) } }
            channel.trySend("New")
            mainClock.advanceTimeBy(500)
            waitForIdle()
            assertEquals(0, state.scrollState.value)

            if (isScrolledAway) onNodeWithTag("editor").performMouseInput { moveTo(center); scroll(30f) }
            waitForIdle()
            val scrolled = state.scrollState.value
            assertEquals(isScrolledAway, scrolled > 200)
            repeat(8) {
                channel.trySend("\n\nmore")
                mainClock.advanceTimeBy(300)
                waitForIdle()
                if (isScrolledAway) assertEquals(scrolled, state.scrollState.value, "piece $it, frames: $hasFrames")
            }
            channel.trySend("\n\nlast")
            channel.close()
            mainClock.advanceTimeBy(500)
            waitForIdle()
            assertTrue(job.isCompleted, "ended")
            assertTrue("last" in state.annotatedString.text)
            if (isScrolledAway) assertEquals(scrolled, state.scrollState.value, "at the end, frames: $hasFrames")
            else assertTrue(state.scrollState.value > 100, "${state.scrollState.value}, frames: $hasFrames, ${state.textLayoutResult?.getCursorRect(state.selection.max)}")
        }
    }

    @Test
    fun `the user can not type while the text arrives and accepts it by typing after`() = runComposeUiTest {
        val state = state()
        setContent { BasicRichTextEditor(state = state, modifier = Modifier.testTag("editor")) }
        onNodeWithTag("editor").performClick()
        val channel = Channel<String>(Channel.UNLIMITED)
        val scope = CoroutineScope(Dispatchers.Unconfined)
        runOnIdle {
            scope.launch(start = CoroutineStart.UNDISPATCHED) { state.suggestMarkdown(channel.consumeAsFlow(), whole) }
            channel.trySend("- New")
        }
        waitForIdle()
        assertEquals("• New", state.annotatedString.text)

        onNodeWithTag("editor").performTextInput("x")
        onNodeWithTag("editor").performKeyInput { pressKey(Key.Backspace); pressKey(Key.Tab); pressKey(Key.Enter); pressKey(Key.Delete) }
        waitForIdle()
        assertEquals("• New", state.annotatedString.text)
        assertEquals("• New", state.textFieldState.text.toString())
        assertTrue(assertNotNull(state.suggestedEdit).isStreaming)

        onNodeWithTag("editor").performTextInputSelection(TextRange(1, 3))
        runOnIdle { channel.trySend("er"); channel.close() }
        waitForIdle()
        assertEquals("• Newer", state.annotatedString.text)
        assertFalse(assertNotNull(state.suggestedEdit).isStreaming)

        onNodeWithTag("editor").performTextInputSelection(TextRange(7))
        assertNotNull(state.suggestedEdit, "moving the caret decides nothing")
        onNodeWithTag("editor").performTextInput("!")
        waitForIdle()
        assertEquals("• Newer!", state.annotatedString.text)
        assertNull(state.suggestedEdit)
        runOnIdle { state.history.undo() }
        assertEquals("• Newer", state.annotatedString.text)
        runOnIdle { state.history.undo() }
        assertEquals("One", state.annotatedString.text)
    }

    @Test
    fun `the new text is marked on screen until it is accepted`() = runComposeUiTest {
        val state = RichTextState().setText("One two")
        state.config.suggestedEditStyle = SpanStyle(background = Color.Yellow)
        setContent { BasicRichTextEditor(state = state, modifier = Modifier.testTag("editor").width(200.dp)) }
        fun hasMark(): Boolean = onNodeWithTag("editor").captureToImage().toPixelMap().let { pixels ->
            (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] == Color.Yellow } }
        }
        assertFalse(hasMark())
        runOnIdle { state.suggestMarkdown("new", TextRange(4, 7)) }
        assertTrue(hasMark())
        runOnIdle { state.config.suggestedEditStyle = SpanStyle(color = Color.Red) }
        assertFalse(hasMark(), "a new style is drawn at once")
        runOnIdle { state.config.suggestedEditStyle = SpanStyle(background = Color.Yellow) }
        assertTrue(hasMark())
        runOnIdle { state.suggestedEdit?.accept() }
        assertFalse(hasMark())
    }
}
