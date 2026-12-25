package com.mohamedrejeb.richeditor.bench

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.documentLayout
import kotlin.random.Random

/** Clicks, double and triple clicks and drags on the same places of the text in both editors. */
@OptIn(ExperimentalRichTextApi::class)
internal object WindowTaps {
    private var now = 1_000L
    private fun WindowCheck.Editor.event(type: PointerEventType, at: Offset, pressed: Boolean) = scene.sendPointerEvent(
        type, at, timeMillis = now, buttons = PointerButtons(isPrimaryPressed = pressed),
        button = if (type == PointerEventType.Move) null else PointerButton.Primary,
    )
    private fun WindowCheck.Editor.few(n: Int = 2) = repeat(n) { frame().close() }

    /** Brings [offset] to the same place of the screen, and says where on it the lines around it are. */
    private fun WindowCheck.Editor.show(offset: Int): Float {
        repeat(6) {
            val layout = state.documentLayout()!!
            val y = layout.getLineTop(layout.getLineForOffset(offset))
            state.scrollState.dispatchRawDelta(y - 700f - state.scrollState.value); few(3)
        }
        val layout = state.documentLayout()!!
        return layout.getLineTop(layout.getLineForOffset(offset)) - state.scrollState.value
    }

    @JvmStatic fun main(args: Array<String>) {
        val md = benchMarkdown(30_000)
        val a = WindowCheck.Editor(false, md); val b = WindowCheck.Editor(true, md)
        val random = Random(System.getProperty("seed", "1").toInt())
        val starts = a.state.annotatedString.paragraphStyles.map { it.start }
        val counts = mutableMapOf<String, Int>(); var bad = 0; var apart = 0; var hidden = 0
        val end = System.nanoTime() + 50_000_000_000
        while (System.nanoTime() < end) {
            val at = starts[random.nextInt(20, starts.size - 20)]
            // The caret first, so both editors have the same one, and its paragraph is laid out.
            listOf(a, b).forEach { it.state.selection = TextRange(at); it.few(3) }
            val tops = listOf(a, b).map { it.show(at) }
            if (kotlin.math.abs(tops[0] - tops[1]) > 1.5f) { apart++; continue }
            if (b.state.textLayoutOwner?.window?.map?.hidden?.isNotEmpty() == true) hidden++
            val from = Offset(random.nextFloat() * 1080, tops[0] + random.nextInt(-500, 500))
            val to = Offset(random.nextFloat() * 1080, tops[0] + random.nextInt(-500, 500))
            val kind = listOf("click", "click", "double", "triple", "drag", "drag past the end")[random.nextInt(6)]
            listOf(a, b).forEach { e ->
                now += 2_000
                e.event(PointerEventType.Move, from, false)
                repeat(when (kind) { "double" -> 2; "triple" -> 3; else -> 1 }) {
                    e.event(PointerEventType.Press, from, true); e.few()
                    if (kind == "drag") for (i in 1..4) { now += 16; e.event(PointerEventType.Move, from + (to - from) * (i / 4f), true); e.few() }
                    if (kind == "drag past the end") {
                        // Down to the edge, and on while the text scrolls below it.
                        for (i in 1..30) { now += 16; e.event(PointerEventType.Move, Offset(300f + i, if (at % 2 == 0) 1990f + i * 8 else 10f - i * 8), true); e.few() }
                    }
                    now += 40; e.event(PointerEventType.Release, if (kind == "drag") to else if (kind == "drag past the end") Offset(330f, if (at % 2 == 0) 2230f else -230f) else from, false); e.few(); now += 40
                }
            }
            counts[kind] = (counts[kind] ?: 0) + 1
            // The end of a drag past the screen depends on how far each one scrolled.
            val same = if (kind.length > 6) (if (at % 2 == 0) a.state.selection.min == b.state.selection.min else a.state.selection.max == b.state.selection.max) && b.state.selection.length > 500 else a.state.selection == b.state.selection
            if (!same) {
                bad++
                if (bad < 12) println("$kind at $at $from: ${a.state.selection} and ${b.state.selection}, scrolled to ${a.state.scrollState.value} and ${b.state.scrollState.value}")
            }
        }
        println("$counts, with hidden text $hidden, different $bad, not on the same place $apart")
    }
}
