package com.mohamedrejeb.richeditor.bench

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.RichTextState

/** What 100 undo steps keep in memory, and what a key costs in the model alone. */
internal object UndoMemory {
    private fun used(): Long { repeat(4) { System.gc(); Thread.sleep(50) }; return Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() } }
    @JvmStatic fun main(args: Array<String>) {
        val warm = RichTextState().setMarkdown(benchMarkdown(5000)); repeat(300) { warm.addTextAtIndex(200, "x") }
        Sizes.forEach { size ->
            val state = RichTextState().setMarkdown(benchMarkdown(size))
            val at = state.annotatedString.text.indexOf("paragraph", state.annotatedString.length / 2) + 3
            state.selection = TextRange(at)
            val before = used()
            // Each one is a step of its own, unlike typed letters.
            val times = (1..100).map { val s = System.nanoTime(); state.addTextAtIndex(at, "word "); System.nanoTime() - s }
            val kept = used() - before
            val text = state.annotatedString.text
            repeat(100) { state.history.undo() }; check(state.annotatedString.length == text.length - 500) { "undo" }
            repeat(100) { state.history.redo() }; check(state.annotatedString.text == text) { "redo" }
            println("UNDO $size chars=${state.annotatedString.length} memoryOf100Steps=${"%.1f".format(kept / 1e6)}MB edit=${ms(times.median())}")
        }
    }
}
