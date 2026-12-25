package com.mohamedrejeb.richeditor.bench

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.LayoutWindow
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/** Does the same things in an editor with and without the window, and compares what is on the screen. */
@OptIn(ExperimentalRichTextApi::class)
internal object WindowCheck {
    class Editor(windowed: Boolean, markdown: String) {
        val state: RichTextState
        val scene: ImageComposeScene
        var t = 0L
        init {
            LayoutWindow.isEnabled = windowed
            state = RichTextState().setMarkdown(markdown)
            state.selection = TextRange.Zero
            val focus = FocusRequester()
            scene = ImageComposeScene(1080, 2000, Density(2.75f)) {
                BasicRichTextEditor(state, Modifier.fillMaxSize().background(Color.White).focusRequester(focus))
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            settle()
        }
        fun frame(): Image { t += 16_000_000; return scene.render(t) }
        fun settle(): Image { repeat(8) { frame().close() }; return frame() }
        fun wheel(lines: Float) { scene.sendPointerEvent(PointerEventType.Move, Offset(500f, 900f)); scene.sendPointerEvent(PointerEventType.Scroll, Offset(500f, 900f), Offset(0f, lines)); repeat(3) { frame().close() } }
    }
    private fun differing(a: Image, b: Image): Int {
        val x = org.jetbrains.skia.Bitmap.makeFromImage(a).readPixels()!!; val y = org.jetbrains.skia.Bitmap.makeFromImage(b).readPixels()!!
        var n = 0; for (i in x.indices step 4) if (x[i] != y[i] || x[i + 1] != y[i + 1] || x[i + 2] != y[i + 2]) n++
        return n
    }
    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    @JvmStatic fun main(args: Array<String>) {
        val md = benchMarkdown(50_000)
        val whole = Editor(false, md); val part = Editor(true, md)
        fun compare(name: String, exactScroll: Boolean = true) {
            val a = whole.settle(); val b = part.settle()
            println("$name: differing pixels ${differing(a, b)}  scroll ${whole.state.scrollState.value}/${whole.state.scrollState.maxValue} vs ${part.state.scrollState.value}/${part.state.scrollState.maxValue} sel ${whole.state.selection} ${part.state.selection} sameText=${whole.state.annotatedString == part.state.annotatedString}")
            listOf("whole" to a, "part" to b).forEach { (n, i) -> java.io.File("/tmp/bench/$name-$n.png").writeBytes(i.encodeToData(EncodedImageFormat.PNG)!!.bytes) }
        }
        fun both(f: Editor.() -> Unit) { whole.f(); part.f() }
        compare("start")
        both { repeat(60) { wheel(12f) } }; compare("scrolled")
        both { val p = Offset(400f, 1000f); scene.sendPointerEvent(PointerEventType.Move, p); scene.sendPointerEvent(PointerEventType.Press, p); scene.sendPointerEvent(PointerEventType.Release, p) }; compare("tapped")
        both { val b = java.awt.event.KeyEvent(object : java.awt.Component() {}, 400, 0L, 0, 0, 'x'); scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(androidx.compose.ui.input.key.Key.Unknown, androidx.compose.ui.input.key.KeyEventType.Unknown, codePoint = 'x'.code, nativeEvent = b)) }; compare("typed")
        both { val len = state.annotatedString.length; state.selection = TextRange(len / 4, len * 3 / 4) }; compare("selected")
        both { state.selection = TextRange(0, state.annotatedString.length) }; compare("all")
        both { repeat(60) { wheel(-14f) } }; compare("back")
        both { state.selection = TextRange(100); }; both { repeat(400) { wheel(12f) } }; compare("end")
    }
}
