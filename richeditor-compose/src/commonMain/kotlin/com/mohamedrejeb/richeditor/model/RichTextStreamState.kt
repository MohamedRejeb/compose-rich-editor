package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownStreamContent
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownStreamReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * A Markdown text that arrives piece by piece, such as the answer of an AI model, and the document
 * it makes so far. Show it with `RichTextViewer`. It needs no composable, so it can live in a view model:
 *
 * ```kotlin
 * val answer = RichTextStreamState()
 * private var job: Job? = null
 *
 * fun send(prompt: String) {
 *     val previous = job
 *     previous?.cancel()
 *     job = viewModelScope.launch {
 *         previous?.join()
 *         answer.setMarkdown("")
 *         answer.appendAll(api.stream(prompt))
 *     }
 * }
 *
 * fun stop() { job?.cancel() }
 * ```
 *
 * The text is read in the background, and only its end is read again when more arrives. On web, which has one thread, it
 * is read on that one.
 *
 * While [isStreaming] is true, the document shows unfinished text the way it will most likely look: `**bol` is
 * bold, a link without the end of its address is its text, an image without it is left out, and so are the first line
 * of a table that starts with `|` and characters that only start something, such as `##`. A code block without an end is a code block,
 * and a formula on lines of its own is shown as its source. After [finish], the document is the same as the one of
 * [com.mohamedrejeb.richeditor.document.fromMarkdown] for the whole text.
 *
 * Add text from one coroutine at a time, or the pieces can get out of order.
 *
 * @param initialMarkdown a text to start with, which is whole until more is added. It is read before the constructor
 * returns, so give a long one to [setMarkdown] instead.
 */
@ExperimentalRichTextApi
@Stable
public class RichTextStreamState internal constructor(initialMarkdown: String, isStreaming: Boolean) {

    public constructor(initialMarkdown: String = "") : this(initialMarkdown, isStreaming = false)

    /** The text so far, exactly as it was received. It can be ahead of [document] while the text is read. */
    public var markdown: String by mutableStateOf(initialMarkdown)
        private set

    /**
     * Whether more text is expected: true from the call of [appendAll] or the first [append] until [finish] or
     * [setMarkdown]. It turns false before [document] has the final text, so to save the document, read it after
     * [appendAll] or [finish] returned.
     */
    public var isStreaming: Boolean by mutableStateOf(isStreaming)
        private set

    // Only used by one coroutine at a time, see [reading].
    private val reader = MarkdownStreamReader()
    private val reading = Mutex()

    // What the document was read from.
    private var readMarkdown = initialMarkdown
    private var isReadFinished = !isStreaming

    internal var content: MarkdownStreamContent by mutableStateOf(reader.read(initialMarkdown, isFinished = !isStreaming))
        private set

    /** What the text makes so far. It can be shown and loaded into an editor at any time. */
    public val document: RichTextDocument get() = content.document

    /** Adds [chunk] to the end of the text, and returns when [document] has it. Call [finish] after the last one. */
    public suspend fun append(chunk: String) {
        add(chunk)
        read()
    }

    /**
     * Adds every one of [chunks] to the end of the text, and calls [finish] when the flow ends, when it fails, and when
     * the coroutine is cancelled. So to stop an answer, cancel the job. An exception of the flow is thrown to the caller.
     *
     * Chunks that arrive while the text is read are read together.
     */
    public suspend fun appendAll(chunks: Flow<String>) {
        isStreaming = true
        try {
            coroutineScope {
                val added = Channel<Unit>(Channel.CONFLATED)
                launch { for (unit in added) read() }
                chunks.collect { chunk ->
                    add(chunk)
                    added.trySend(Unit)
                }
                added.close()
            }
        } finally {
            finish()
        }
    }

    /**
     * Replaces the text with [markdown], which is whole, and returns when [document] has it. Use an empty text to try an
     * answer again. Cancel a running [appendAll] first, or it goes on behind the new text.
     */
    public suspend fun setMarkdown(markdown: String) {
        // Also when the caller is cancelled, so that the document is never the one of the text before.
        withContext(NonCancellable) { show(markdown, isStreaming = false) }
    }

    /** Says that the text is whole, and returns when [document] shows it without the rules for unfinished text. */
    public suspend fun finish() {
        isStreaming = false
        // A stopped answer is often finished in the `finally` of a job that is cancelled.
        withContext(NonCancellable) { read() }
    }

    internal suspend fun show(markdown: String, isStreaming: Boolean) {
        this.markdown = markdown
        this.isStreaming = isStreaming
        read()
    }

    private fun add(chunk: String) {
        isStreaming = true
        markdown += chunk
    }

    /** Reads the text as it is when it is its turn, so a call that waited can find nothing new. */
    private suspend fun read() {
        reading.withLock {
            val markdown = markdown
            val isFinished = !isStreaming
            if (isFinished == isReadFinished && markdown == readMarkdown) return
            content = withContext(Dispatchers.Default) { reader.read(markdown, isFinished) }
            readMarkdown = markdown
            isReadFinished = isFinished
        }
    }
}
