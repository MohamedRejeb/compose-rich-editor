package com.mohamedrejeb.richeditor.bench

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import kotlin.random.Random

/** Scrolls an editor with and without the window by the same steps, and compares every single frame. */
@OptIn(InternalComposeUiApi::class)
internal object WindowFlicker {
    @JvmStatic fun main(args: Array<String>) {
        val random = Random(System.getProperty("seed", "1").toInt())
        val warmUp = System.getProperty("warm", "150").toInt()
        val md = benchMarkdown(System.getProperty("size", "30000").toInt())
        listOf(false, true).forEach { click ->
            val whole = WindowCheck.Editor(false, md); val part = WindowCheck.Editor(true, md)
            fun both(f: WindowCheck.Editor.() -> Unit) { whole.f(); part.f() }
            both { repeat(warmUp) { frame().close() } }
            println("click $click, height ${whole.state.scrollState.maxValue} and ${part.state.scrollState.maxValue}")
            if (click) both {
                val p = Offset(400f, 1000f)
                scene.sendPointerEvent(PointerEventType.Move, p)
                scene.sendPointerEvent(PointerEventType.Press, p); scene.sendPointerEvent(PointerEventType.Release, p)
                repeat(40) { frame().close() }
            }
            var frames = 0; var different = 0; var worst = 0; var off = 0
            repeat(40) {
                val by = random.nextInt(-20, 40) * listOf(1f, 1f, 6f).random(random)
                both { scene.sendPointerEvent(PointerEventType.Move, Offset(500f, 900f)); scene.sendPointerEvent(PointerEventType.Scroll, Offset(500f, 900f), Offset(0f, by)) }
                repeat(4) {
                    val a = whole.frame(); val b = part.frame()
                    val pixels = WindowCheck.differing(a, b)
                    // The blinking caret can be a frame apart.
                    if (pixels > 500) { different++; if (different == 1) listOf("whole" to a, "part" to b).forEach { (n, i) -> java.io.File("/tmp/bench/flicker-$click-$n.png").writeBytes(i.encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes) }; if (different < 6) println("  step $it by $by: $pixels pixels, scroll ${whole.state.scrollState.value} and ${part.state.scrollState.value}") }
                    if (whole.state.scrollState.value != part.state.scrollState.value) off++
                    worst = maxOf(worst, pixels); frames++; a.close(); b.close()
                }
            }
            println("click $click: frames $frames, different $different, worst $worst pixels, other scroll position $off")
        }
    }
}
