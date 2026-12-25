package com.mohamedrejeb.richeditor.bench

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.LayoutWindow
import com.mohamedrejeb.richeditor.model.RichTextState

/** The longest frames while the far paragraphs are measured, after opening a document and after a key. */
internal object WindowMeasureCost {
    @JvmStatic fun main(args: Array<String>) {
        repeat(3) { round ->
            for (size in listOf(5_000, 30_000, 90_000)) {
                val editor = WindowCheck.Editor(true, benchMarkdown(size))
                fun frames(count: Int): List<Double> = List(count) {
                    val start = System.nanoTime(); editor.frame().close(); (System.nanoTime() - start) / 1e6
                }
                fun List<Double>.text() = "longest ${sortedDescending().take(3).joinToString { "%.1f".format(it) }}, frames over 4 ms ${count { it > 4 }}, all ${"%.0f".format(sum())} ms"
                val open = frames(250)
                editor.state.selection = TextRange(200)
                frames(60)
                editor.state.addTextAfterSelection("x")
                val key = frames(3)
                Thread.sleep(250)
                val after = frames(60)
                if (round == 2) println("$size: opened ${open.text()} | key ${key.text()} | after ${after.text()} | left ${editor.state.richParagraphList.count { it.laidOutHeight.isNaN() }}")
            }
        }
    }
}
