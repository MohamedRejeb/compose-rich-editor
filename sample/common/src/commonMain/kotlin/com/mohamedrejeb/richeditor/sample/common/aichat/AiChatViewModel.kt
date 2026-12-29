package com.mohamedrejeb.richeditor.sample.common.aichat

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextStreamState
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** A question and its answer. */
@OptIn(ExperimentalRichTextApi::class)
@Stable
class ChatTurn(val id: Int, val prompt: String) {
    val answer = RichTextStreamState()

    var isAnswering by mutableStateOf(false)
        internal set

    var hasFailed by mutableStateOf(false)
        internal set
}

@OptIn(ExperimentalRichTextApi::class)
class AiChatViewModel(val model: ChatModel = FakeChatModel) : ViewModel() {
    private val _turns = mutableStateListOf<ChatTurn>()
    val turns: List<ChatTurn> get() = _turns

    val isAnswering: Boolean get() = turns.lastOrNull()?.isAnswering == true

    /** The answer that is open in the editor. */
    var editedTurn: ChatTurn? by mutableStateOf(null)
        private set

    private var job: Job? = null

    fun send(prompt: String) {
        val turn = ChatTurn(id = turns.size, prompt = prompt)
        _turns += turn
        answer(turn)
    }

    /** Asks the last question again. */
    fun retry() {
        turns.lastOrNull()?.let(::answer)
    }

    /** Ends the answer. What arrived so far stays. */
    fun stop() {
        job?.cancel()
    }

    fun edit(turn: ChatTurn) {
        editedTurn = turn
    }

    /** Closes the editor, and shows [markdown] as the answer when it is not null. */
    fun finishEditing(markdown: String?) {
        val turn = editedTurn ?: return
        editedTurn = null
        if (markdown != null) viewModelScope.launch { turn.answer.setMarkdown(markdown) }
    }

    private fun answer(turn: ChatTurn) {
        val previous = job
        previous?.cancel()
        job = viewModelScope.launch {
            // Its last piece is still being read. Wait, or it could end up in this answer.
            previous?.join()
            turn.hasFailed = false
            turn.isAnswering = true
            try {
                turn.answer.setMarkdown("")
                turn.answer.appendAll(model.stream(turn.prompt))
            } catch (e: Throwable) { // Not only Exception: on web, a failed request can be an Error.
                // Stopped or asked again, which is not a failure. A timeout in the flow is one.
                ensureActive()
                turn.hasFailed = true
            } finally {
                turn.isAnswering = false
            }
        }
    }
}
