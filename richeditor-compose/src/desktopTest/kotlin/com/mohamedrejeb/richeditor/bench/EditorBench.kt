package com.mohamedrejeb.richeditor.bench

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor

internal fun ms(ns: Long) = "%.2f".format(ns / 1e6)
internal fun List<Long>.median() = sorted()[size / 2]
internal fun List<Long>.p90() = sorted()[(size * 9 / 10).coerceAtMost(size - 1)]
internal val Sizes = System.getProperty("sizes", "1000,5000,20000,50000,100000").split(",").map { it.toInt() }

private val awtSource = object : java.awt.Component() {}

internal class Bench(content: @Composable () -> Unit) {
    val scene = ImageComposeScene(1080, 2000, Density(2.75f), content = content)
    private var t = 0L
    fun frame() { t += 16_000_000; scene.render(t).close() }
    fun settle(): Int { var n = 0; while (scene.hasInvalidations() && n < 40) { frame(); n++ }; return n }
    @OptIn(InternalComposeUiApi::class)
    fun type(c: Char) {
        val awt = java.awt.event.KeyEvent(awtSource, java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, java.awt.event.KeyEvent.VK_UNDEFINED, c)
        scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = c.code, nativeEvent = awt))
    }
}

@OptIn(ExperimentalRichTextApi::class)
internal object EditorBench {
    fun run(markdown: String, label: String, rounds: Int) {
        val t0 = System.nanoTime()
        val state = RichTextState(); state.setMarkdown(markdown)
        val load = System.nanoTime() - t0
        var layouts = 0
        val focus = FocusRequester()
        val t1 = System.nanoTime()
        val b = Bench {
            BasicRichTextEditor(state, Modifier.fillMaxSize().focusRequester(focus), onTextLayout = { layouts++ })
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        b.frame(); val first = System.nanoTime() - t1
        b.settle(); val open = System.nanoTime() - t1; val openLayouts = layouts
        val len = state.annotatedString.length
        fun typeAt(at: Int): Triple<List<Long>, List<Long>, Double> {
            state.selection = TextRange(at); b.settle()
            val key = mutableListOf<Long>(); val total = mutableListOf<Long>(); layouts = 0
            repeat(rounds) { i ->
                val s = System.nanoTime(); b.type('a' + i % 26); key += System.nanoTime() - s
                b.frame(); total += System.nanoTime() - s; b.settle()
            }
            return Triple(key, total, layouts / rounds.toDouble())
        }
        typeAt(state.annotatedString.text.indexOf("plain par").coerceAtLeast(3))
        val mid = typeAt(state.annotatedString.text.indexOf("paragraph", len / 2) + 3)
        val before = state.annotatedString.length
        val undoT = System.nanoTime(); state.history.undo(); val undo = System.nanoTime() - undoT
        b.frame(); val undoAll = System.nanoTime() - undoT; b.settle()
        check(state.annotatedString.length < before) { "undo did nothing" }
        val caret = (1..5).map { i ->
            val s = System.nanoTime(); state.selection = TextRange(len / 2 + i * 7); b.frame(); (System.nanoTime() - s).also { b.settle() }
        }
        println("EDITOR $label chars=$len paras=${state.richParagraphList.size} load=${ms(load)} firstFrame=${ms(first)} open=${ms(open)}/${openLayouts}lay type=${ms(mid.second.median())} p90=${ms(mid.second.p90())} (model=${ms(mid.first.median())}) lay/key=${mid.third} undo=${ms(undo)}+frame=${ms(undoAll)} caret=${ms(caret.median())}")
        if (System.getProperty("all") != null) println("   key times " + mid.second.joinToString { ms(it) })
        b.scene.close()
    }

    /** The same text in a stock field, without any of the library. */
    fun stock(text: String, label: String, rounds: Int) {
        val state = TextFieldState(text)
        val focus = FocusRequester()
        val b = Bench { BasicTextField(state, Modifier.fillMaxSize().focusRequester(focus)); LaunchedEffect(Unit) { focus.requestFocus() } }
        b.frame(); b.settle()
        state.edit { selection = TextRange(length / 2) }; b.settle()
        val times = (1..rounds).map { i -> val s = System.nanoTime(); b.type('a' + i % 26); b.frame(); (System.nanoTime() - s).also { b.settle() } }
        check(state.text.length == text.length + rounds) { "typing did nothing" }
        println("STOCK  $label chars=${text.length} type=${ms(times.median())} p90=${ms(times.p90())}")
        b.scene.close()
    }
}

fun main(args: Array<String>) {
    com.mohamedrejeb.richeditor.model.LayoutWindow.isEnabled = System.getProperty("window") != null
    val rounds = System.getProperty("rounds", "9").toInt()
    repeat(2) { EditorBench.run(benchMarkdown(5000), "warmup", 15) }
    println("-----")
    Sizes.forEach { size ->
        EditorBench.run(benchMarkdown(size), "mixed-$size", rounds)
        val t = RichTextState().setMarkdown(benchMarkdown(size)).annotatedString.text
        if (System.getProperty("only") != null) return@forEach
        EditorBench.stock(t, "mixed-$size", rounds)
        EditorBench.run(benchMarkdown(size, plain = true), "plain-$size", rounds)
    }
}
