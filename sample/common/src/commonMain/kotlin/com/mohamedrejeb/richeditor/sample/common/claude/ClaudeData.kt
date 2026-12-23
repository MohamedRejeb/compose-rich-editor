package com.mohamedrejeb.richeditor.sample.common.claude

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal const val MENTION_TRIGGER_ID = "mention"
internal const val SLASH_TRIGGER_ID = "slash"

internal data class ClaudeContact(
    val id: String,
    val name: String,
    val handle: String,
    val description: String,
)

internal data class ClaudeSlashCommand(
    val id: String,
    val keyword: String,
    val description: String,
)

internal val claudeMentionContacts = listOf(
    ClaudeContact("c-claude", "Claude", "@claude", "Anthropic's assistant"),
    ClaudeContact("c-haiku", "Haiku", "@haiku", "Fastest model in the family"),
    ClaudeContact("c-sonnet", "Sonnet", "@sonnet", "Best for coding"),
    ClaudeContact("c-opus", "Opus", "@opus", "Deepest reasoning"),
    ClaudeContact("c-mohamed", "Mohamed Rejeb", "@mohamed", "Library maintainer"),
    ClaudeContact("c-team", "Team", "@team", "Group of collaborators"),
)

internal val claudeSlashCommands = listOf(
    ClaudeSlashCommand("cmd-summarize", "summarize", "Summarize the current conversation"),
    ClaudeSlashCommand("cmd-explain", "explain", "Explain a concept or piece of code"),
    ClaudeSlashCommand("cmd-translate", "translate", "Translate text into another language"),
    ClaudeSlashCommand("cmd-rewrite", "rewrite", "Rewrite text in a different tone"),
    ClaudeSlashCommand("cmd-brainstorm", "brainstorm", "Brainstorm ideas around a topic"),
    ClaudeSlashCommand("cmd-code", "code", "Write a code snippet for a task"),
    ClaudeSlashCommand("cmd-clear", "clear", "Clear the current chat"),
)

/**
 * Hand-written canned replies, picked round-robin per send. Each one shows
 * different markdown features (headings, lists, bold/italic, code, links)
 * so the streaming demo highlights what `RichTextViewer` draws.
 */
internal val claudeCannedReplies: List<String> = listOf(
    """
        Happy to help. Here is a quick rundown of what **Compose Rich Editor** can do today:

        - Bold, *italic*, ~~strikethrough~~, and `inline code` styles
        - Ordered, unordered, and nested lists
        - Headings from H1 through H6 with first-class `headingStyle`
        - Inline links and images that round-trip through HTML and Markdown

        Let me know which one you'd like to dig into next.
    """.trimIndent(),

    """
        ## Streaming markdown, simply

        You have two reasonable approaches:

        1. **Pass the text so far.** Call `RichTextViewer(markdown = text, isStreaming = true)` with each update. Easiest path when your app already keeps the whole reply as a string.
        2. **Collect a flow.** Create a `RichTextStreamState` in your view model and call `appendAll(flow)`. Cancel the job to stop the reply.

        Both read only the end of the text again, and show unfinished markdown like `**Hel` as bold right away.
    """.trimIndent(),

    """
        Here's a tiny Kotlin example you can drop in:

        ```kotlin
        val reply = RichTextStreamState()

        private var job: Job? = null

        fun send(prompt: String) {
            val previous = job
            previous?.cancel()
            job = viewModelScope.launch {
                previous?.join()
                reply.setMarkdown("")
                reply.appendAll(api.stream(prompt))
            }
        }
        ```

        Show it with `RichTextViewer(state = reply)` - the viewer handles the rest.
    """.trimIndent(),

    """
        # Quick note on triggers

        `RichTextState` exposes `registerTrigger(...)` so you can wire `@`, `#`, or `/` to any popup you like. The library tracks the active query for you via `state.activeTriggerQuery`, and you commit a selection with `RichSpanStyle.Token`.

        > Tip: pair triggers with `TriggerSuggestions` to get a Material-styled popup out of the box, or roll your own if you want a Notion-style menu.

        Try typing **@** or **/** in the composer below to see it light up.
    """.trimIndent(),

    """
        ## What good streaming looks like

        Streaming feels great when:

        1. The text **does not jump** while someone reads it.
        2. Code blocks render as soon as the opening fence arrives.
        3. Links resolve atomically once the closing parenthesis lands.

        For this demo I'm sending a word at a time with a small delay. Pieces of any size work, also ones that cut a word in two.
    """.trimIndent(),

    """
        Of course. Here are a few directions you could take this sample further:

        - Hook it up to the [Anthropic API](https://docs.anthropic.com) and stream real responses
        - Add a **stop generating** affordance that cancels the in-flight coroutine
        - Track per-message tokens used so power users can watch their budget
        - Draw diagrams and formulas with your own `codeBlock` and `math` entries

        Pick one and I can help you sketch it out.
    """.trimIndent(),
)

/** Plays back a reply word by word, as it would arrive from a server. */
internal fun streamReply(markdown: String): Flow<String> = flow {
    for (word in markdown.split(Regex("(?<=\\s)"))) {
        emit(word)
        delay(35)
    }
}
