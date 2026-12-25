package com.mohamedrejeb.richeditor.bench

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlin.random.Random

/** Random keys, selections and scrolls in both editors. The text and the caret have to stay the same. */
@OptIn(ExperimentalRichTextApi::class, androidx.compose.ui.InternalComposeUiApi::class)
internal object WindowFuzz {
    private val source = object : java.awt.Component() {}
    private fun WindowCheck.Editor.char(c: Char) = scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = c.code, nativeEvent = java.awt.event.KeyEvent(source, 400, 0L, 0, 0, c)))
    private fun WindowCheck.Editor.key(k: Key, shift: Boolean = false, ctrl: Boolean = false) {
        scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown, isShiftPressed = shift, isCtrlPressed = ctrl)); scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp, isShiftPressed = shift, isCtrlPressed = ctrl))
    }
    @JvmStatic fun main(args: Array<String>) {
        val keys = listOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.MoveHome, Key.MoveEnd, Key.PageUp, Key.PageDown)
        var bad = 0; var done = 0
        val end = System.nanoTime() + 60_000_000_000
        var hidden = 0; var moved = 0
        val from = System.getProperty("seed", "0").toInt()
        for (seed in from until from + 1000) {
            if (System.nanoTime() > end) break
            val random = Random(seed)
            val md = benchMarkdown(16_000)
            val a = WindowCheck.Editor(false, md); val b = WindowCheck.Editor(true, md)
            // The clock groups letters into undo steps, and the two editors are not equally fast.
            listOf(a, b).forEach { it.state.history.coalesceWindowMs = 600_000 }
            val log = mutableListOf<String>()
            for (step in 0 until 60) {
                val n = a.state.annotatedString.length
                val x = random.nextInt(n + 1); val y = random.nextInt(n + 1); val c = 'a' + random.nextInt(26); val k = keys.random(random); val shift = random.nextInt(4) == 0
                val op = random.nextInt(14); val back = random.nextBoolean()
                val name = when (op) { 0 -> "caret $x"; 1 -> "select $x-$y"; 2, 3, 4 -> "type $c"; 5 -> "enter"; 6 -> "backspace"; 7 -> "delete"; 8, 9 -> "key $k shift=$shift"; 10 -> "undo"; 12, 13 -> "select to " + (if (back) "start" else "end") + (if (op == 13) " and delete" else ""); else -> "scroll" }
                log += name
                val before = a.state.selection
                val error = listOf(a, b).map { e -> runCatching {
                    when (op) {
                        0 -> e.state.selection = TextRange(x)
                        1 -> e.state.selection = TextRange(minOf(x, y), minOf(maxOf(x, y), minOf(x, y) + 400))
                        2, 3, 4 -> e.char(c)
                        5 -> e.key(Key.Enter); 6 -> e.key(Key.Backspace); 7 -> e.key(Key.Delete)
                        8, 9 -> e.key(k, shift); 10 -> e.state.history.undo()
                        12, 13 -> { e.key(if (back) Key.MoveHome else Key.MoveEnd, shift = true, ctrl = true); e.frame().close(); if (op == 13) e.key(Key.Backspace) }
                        else -> e.wheel(if (x % 2 == 0) 30f else -30f)
                    }
                    repeat(3) { e.frame().close() }
                }.exceptionOrNull() }
                done++
                if (b.state.textLayoutOwner?.window?.map?.hidden?.isNotEmpty() == true) hidden++
                if ((op == 8 || op == 9) && a.state.selection != before) moved++
                if (error[0]?.toString() != error[1]?.toString() || a.state.annotatedString.text != b.state.annotatedString.text || a.state.selection != b.state.selection) {
                    bad++
                    println("seed $seed step $step ${log.takeLast(3)} sel ${a.state.selection} ${b.state.selection} sameText=${a.state.annotatedString.text == b.state.annotatedString.text} errors=$error")
                    error[1]?.stackTrace?.take(6)?.forEach { println("     $it") }
                    break
                }
            }
            a.scene.close(); b.scene.close()
        }
        println("steps $done, with hidden text $hidden, arrow keys that moved $moved, seeds that differ $bad")
    }
}
