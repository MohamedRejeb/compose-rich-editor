package com.mohamedrejeb.richeditor.beyond

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.*
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalRichTextApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28, 34, 36], qualifiers = "w360dp-h700dp-xhdpi")
class AndroidProbe {
    private var controller: org.robolectric.android.controller.ActivityController<ComponentActivity>? = null
    @After fun close() { controller?.pause()?.stop()?.destroy(); idle(3) }
    private fun idle(times: Int = 6) = repeat(times) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)); Thread.sleep(5)
    }
    private fun show(content: @Composable () -> Unit) {
        controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        controller!!.get().setContent { Box(Modifier.fillMaxSize().background(Color.White).padding(20.dp)) { content() } }
        idle()
    }
    private val composeView: View get() {
        fun find(v: View): View? = if (v.javaClass.simpleName == "AndroidComposeView") v
            else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        return find(controller!!.get().window.decorView)!!
    }
    private fun shot(name: String) {
        val v = controller!!.get().window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        java.io.File("/tmp/shots").mkdirs()
        java.io.File("/tmp/shots/$name-${android.os.Build.VERSION.SDK_INT}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private var time = 1000L
    private fun tap(p: Offset) {
        time += 1000
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            controller!!.get().window.decorView.dispatchTouchEvent(MotionEvent.obtain(time, time + a * 50L, a, p.x, p.y, 0)); idle(2)
        }
    }

    private val paragraphs = listOf(
        "A first paragraph that is long enough to wrap onto a second and maybe a third line here on a phone",
        "Short", "", "نص عربي طويل بما يكفي ليمتد على أكثر من سطر واحد في هذا المحرر الصغير على الهاتف", "End",
    )
    private val text = paragraphs.joinToString(" ")
    private val starts = paragraphs.runningFold(0) { at, p -> at + p.length + 1 }.dropLast(1)

    private val plain = TextStyle(fontSize = 16.sp)
    private val tall = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    @Test fun spacing24() = spacing(24, plain)
    @Test fun spacing24tall() = spacing(24, tall)
    @Test fun spacing8() = spacing(8, tall)
    @Test fun spacing4() = spacing(4, plain)

    private fun spacing(gap: Int, style: TextStyle) {
            val state = TextFieldState(text)
            var layout: (() -> TextLayoutResult?)? = null
            var topLeft = Offset.Zero
            val focus = FocusRequester()
            show {
                BasicTextField(
                    state, Modifier.fillMaxWidth().focusRequester(focus).onGloballyPositioned { topLeft = it.positionInRoot() }, textStyle = style,
                    outputTransformation = {
                        starts.drop(1).asReversed().forEach { replace(it - 1, it, " \u200B") }
                        paragraphs.forEachIndexed { i, p ->
                            val start = starts[i] + i
                            addStyle(ParagraphStyle(), start, start + p.length + if (i == paragraphs.lastIndex) 0 else 1)
                            if (i > 0) {
                                addStyle(ParagraphStyle(lineHeight = gap.sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None)), start - 1, start)
                                addStyle(SpanStyle(fontSize = 1.sp), start - 1, start)
                            }
                        }
                    },
                    onTextLayout = { layout = it },
                )
            }
            focus.requestFocus(); idle()
            val r = layout!!()!!
            fun line(offset: Int) = r.getLineForOffset(offset)
            val gaps = (1..4).map { i -> val z = starts[i] + i - 1; r.getLineBottom(line(z)) - r.getLineTop(line(z)) }
            val between = (1..4).map { i -> r.getLineTop(line(starts[i] + i)) - r.getLineBottom(line(starts[i] + i - 2)) }
            println("PROBE sdk ${android.os.Build.VERSION.SDK_INT} gap ${gap * 2}px style ${style.lineHeight}: line of the gap $gaps, between the texts $between; caret at the end of p0 ${r.getCursorRect(starts[1] - 1).height}, start of p1 ${r.getCursorRect(starts[1] + 1).height}, mid ${r.getCursorRect(5).height}")
            val taps = (0 until r.size.height / 16).map { y -> tap(topLeft + Offset(3f, y * 16f)); y * 16 to state.selection.start }
            println("PROBE   taps ${taps.groupBy({ it.second }, { it.first }).map { (k, v) -> "$k: ${v.first()}..${v.last()}" }} starts $starts")
            state.edit { selection = TextRange(starts[1] - 1) }; idle()
            val c = composeView.onCreateInputConnection(EditorInfo())!!
            println("PROBE   IME around the caret: '${c.getTextBeforeCursor(6, 0)}' '${c.getTextAfterCursor(6, 0)}'")
            c.setComposingText("zz", 1); idle(); c.setComposingText("zzz", 1); idle(); c.finishComposingText(); idle()
            println("PROBE   composed right: ${state.text.toString() == text.replaceRange(starts[1] - 1, starts[1] - 1, "zzz")}")
            shot("spacing-$gap-${style.lineHeight}")
    }

    /** What a change from outside does to a word that the keyboard is composing. */
    @Test fun composing() {
        val state = RichTextState().setText("Hello world")
        val focus = FocusRequester()
        show { BasicRichTextEditor(state, Modifier.fillMaxWidth().focusRequester(focus)) }
        focus.requestFocus(); idle()
        state.selection = TextRange(11); idle()
        val before = Shadows.shadowOf(controller!!.get().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
        val c = composeView.onCreateInputConnection(EditorInfo())!!
        c.setComposingText(" typ", 1); idle()
        println("PROBE sdk ${android.os.Build.VERSION.SDK_INT} composing ${state.composition} '${state.annotatedString.text}'")
        state.addTextAtIndex(0, "REMOTE "); idle()
        println("PROBE   after a change from outside: composition ${state.composition}, caret ${state.selection}, '${state.annotatedString.text}'")
        c.setComposingText(" typing", 1); idle()
        println("PROBE   the keyboard goes on with the word: '${state.annotatedString.text}'")
    }
}
