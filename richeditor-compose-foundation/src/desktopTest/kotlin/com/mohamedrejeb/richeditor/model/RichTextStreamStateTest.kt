package com.mohamedrejeb.richeditor.model

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.fromMarkdown
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class RichTextStreamStateTest {

    private val RichTextStreamState.text get() = document.blocks.joinToString("\n") { it.text }

    private fun runTest(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) =
        runBlocking { withTimeout(30_000) { block() } }

    @Test
    fun `a new state is empty and one with a text shows it`() {
        val empty = RichTextStreamState()
        assertEquals("", empty.markdown)
        assertEquals(RichTextDocument.empty(), empty.document)
        assertFalse(empty.isStreaming)

        val state = RichTextStreamState("A **whole* text")
        assertEquals(RichTextDocument.fromMarkdown("A **whole* text"), state.document)
        assertFalse(state.isStreaming)
    }

    @Test
    fun `a text that is replaced is read when the caller is cancelled`() = runTest {
        val state = RichTextStreamState("Old")

        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.setMarkdown("New **text**") }
        job.cancelAndJoin()

        assertEquals("New **text**", state.markdown)
        assertEquals(RichTextDocument.fromMarkdown("New **text**"), state.document)
    }

    @Test
    fun `an answer is finished in a job that is cancelled`() = runTest {
        val state = RichTextStreamState()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                state.append("a **bol")
                awaitCancellation()
            } finally {
                state.finish()
            }
        }
        job.cancelAndJoin()

        assertFalse(state.isStreaming)
        assertEquals(RichTextDocument.fromMarkdown("a **bol"), state.document)
    }

    @Test
    fun `chunks are shown as they are added`() = runTest {
        val state = RichTextStreamState()

        state.append("Hello **wor")
        assertTrue(state.isStreaming)
        assertEquals("Hello **wor", state.markdown)
        assertEquals("Hello wor", state.text)
        assertEquals(listOf(RichTextSpanMark.Bold(6..8)), state.document.blocks.single().spans)

        state.append("ld**")
        assertEquals("Hello world", state.text)

        state.append(" and **")
        assertEquals("Hello world and", state.text)
        state.finish()
        assertFalse(state.isStreaming)
        assertEquals(RichTextDocument.fromMarkdown("Hello **world** and **"), state.document)
    }

    @Test
    fun `a flow is added whole and finished`() = runTest {
        val markdown = "# Title\n\nText with *style*.\n\n```kotlin\nval a = 1\n```\n\n".repeat(50) + "End **"
        val state = RichTextStreamState()

        state.appendAll(markdown.chunked(3).asFlow())

        assertEquals(markdown, state.markdown)
        assertFalse(state.isStreaming)
        assertEquals(RichTextDocument.fromMarkdown(markdown), state.document)
    }

    @Test
    fun `a flow on another dispatcher is added whole`() = runBlocking(Dispatchers.Default) {
        val markdown = "Some *text* here.\n\n- a\n- b\n\n".repeat(100)
        val state = RichTextStreamState()

        state.appendAll(markdown.chunked(7).asFlow())

        assertEquals(RichTextDocument.fromMarkdown(markdown), state.document)
    }

    @Test
    fun `an answer is shown while its flow waits`() = runTest {
        val state = RichTextStreamState()
        val job = launch {
            state.appendAll(flow {
                emit("Some **te")
                awaitCancellation()
            })
        }
        while (state.text != "Some te") kotlinx.coroutines.yield()
        assertTrue(state.isStreaming)
        job.cancelAndJoin()
    }

    @Test
    fun `cancelling finishes the answer`() = runTest {
        val state = RichTextStreamState()
        val isStarted = CompletableDeferred<Unit>()
        val job = launch {
            state.appendAll(flow {
                emit("Some **text")
                isStarted.complete(Unit)
                awaitCancellation()
            })
        }
        isStarted.await()
        job.cancelAndJoin()

        assertEquals("Some **text", state.markdown)
        assertFalse(state.isStreaming)
        assertEquals("Some **text", state.text)
    }

    @Test
    fun `a flow that fails finishes the answer and throws`() = runTest {
        val state = RichTextStreamState()

        val failure = assertFailsWith<IllegalStateException> {
            state.appendAll(flow {
                emit("Some **text")
                error("No connection")
            })
        }

        assertEquals("No connection", failure.message)
        assertFalse(state.isStreaming)
        assertEquals("Some **text", state.text)
    }

    @Test
    fun `a text can be replaced to try again`() = runTest {
        val state = RichTextStreamState()
        state.append("Wrong **ans")

        state.setMarkdown("")
        assertFalse(state.isStreaming)
        assertEquals(RichTextDocument.empty(), state.document)

        state.appendAll(flowOf("Right ", "answer"))
        assertEquals("Right answer", state.markdown)
        assertEquals("Right answer", state.text)
    }

    @Test
    fun `the document opens in an editor`() = runTest {
        val state = RichTextStreamState()
        state.appendAll(flowOf("Some **bold", "** text"))

        val editor = RichTextState()
        editor.setRichTextDocument(state.document)

        assertEquals("Some **bold** text", editor.toMarkdown())
    }
}
