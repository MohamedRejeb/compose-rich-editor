package com.mohamedrejeb.richeditor.sample.common.aichat

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Answers a prompt in pieces of Markdown. A real app calls its server here. */
fun interface ChatModel {
    fun stream(prompt: String): Flow<String>
}

/** Plays back written answers, in pieces that cut words and Markdown anywhere, as a real model does. */
object FakeChatModel : ChatModel {
    private var failNext = true

    override fun stream(prompt: String): Flow<String> = flow {
        delay(700)

        val answer = answers[prompt] ?: if (prompt.startsWith(IMPROVE)) improve(prompt.removePrefix(IMPROVE)) else defaultAnswer
        val fails = prompt == LOSE_CONNECTION && failNext
        if (prompt == LOSE_CONNECTION) failNext = !failNext

        val pieces = answer.chunked(5)
        pieces.take(if (fails) pieces.size / 3 else pieces.size).forEach { piece ->
            emit(piece)
            delay(20)
        }
        if (fails) error("The connection was lost")
    }
}

/** Starts a prompt that asks to write the text behind it again. */
const val IMPROVE = "Improve this text. Answer with the new text in Markdown and nothing else.\n\n"

/** Stands in for a model that writes better. */
private fun improve(text: String): String {
    improvedTexts.entries.firstOrNull { it.key in text }?.let { return it.value }
    val better = "*This is where a real model would have written it better.*"
    val old = text.trim()
    // Text behind the last bar of a table would be one more column.
    return if (old.endsWith('|')) "${old.dropLast(1).trim()} $better |" else "$old $better"
}

private val improvedTexts = mapOf(
    "Both sort by a key" to "Both functions sort by a key you choose. They differ in one way:\n\n" +
        "- `sortedBy` **returns a new list** and leaves yours alone\n" +
        "- `sortBy` **changes your list**",
    "Merge sort takes" to "Merge sort always takes \\(O(n \\log n)\\) steps, **whatever order the items start in**.",
)

private const val LOSE_CONNECTION = "Lose the connection halfway"

/** The pages an answer can cite. The model only sends their id, so a citation can't open another page. */
val chatSources = mapOf(
    "sorted-by" to "https://kotlinlang.org/api/core/kotlin-stdlib/kotlin.collections/sorted-by.html",
    "sort-by" to "https://kotlinlang.org/api/core/kotlin-stdlib/kotlin.collections/sort-by.html",
)

private val answers = mapOf(
    "Compare sortedBy and sortBy" to """
        Both sort by a key you choose. The difference is **where the result goes**.

        | Call | Result | Works on |
        | :--- | :--- | :--- |
        | `sortedBy` | A new list | Any `Iterable` |
        | `sortBy` | The same list, in order | A `MutableList` |

        ```kotlin
        val users = mutableListOf(User("Mia"), User("Ada"))

        val sorted = users.sortedBy { it.name } // users is unchanged
        users.sortBy { it.name }                // users is now sorted
        ```

        Both are stable, so equal items keep their order [1](cite:sorted-by) [2](cite:sort-by).

        > [!TIP]
        > Use `sortedBy` unless copying the list is a problem.
    """.trimIndent(),

    "How fast is merge sort?" to """
        Merge sort takes \(O(n \log n)\) steps, in the best case and in the worst one.

        ```flow
        split -> sort each half -> merge
        ```

        1. Every level splits the list in two, so there are \(\log n\) levels
        2. Every level merges all \(n\) items once

        As a formula:

        \[
        T(n) = 2T(n/2) + n
        \]

        The price is memory: merging needs a second list of the same length.
    """.trimIndent(),

    "Plan my release" to """
        ## Release plan

        - [x] Merge the open changes
        - [ ] Run the tests on every platform
            - Android and iOS on a real device
            - Web in *two* browsers
        - [ ] Write the release notes
        - [ ] Publish

        ---

        ~~Publish on a Friday.~~ Pick a day when somebody can fix what breaks.
    """.trimIndent(),

    LOSE_CONNECTION to """
        This answer stops in the middle the first time. What arrived **stays on the screen**, and Retry asks again.

        - The text is kept as it was received
        - A code block without an end is still a code block

        ```kotlin
        try {
            answer.appendAll(model.stream(prompt))
        } catch (e: IOException) {
            showRetry()
        }
        ```

        The second time it gets to the end.
    """.trimIndent(),
)

val chatSuggestions = answers.keys.toList()

private val defaultAnswer = """
    There is no model behind this demo, so I can only answer the suggestions. Your question arrived as Markdown, with the **formatting** you gave it.

    To use a real model, replace `FakeChatModel` with a class that calls your server and returns a `Flow<String>`.
""".trimIndent()
