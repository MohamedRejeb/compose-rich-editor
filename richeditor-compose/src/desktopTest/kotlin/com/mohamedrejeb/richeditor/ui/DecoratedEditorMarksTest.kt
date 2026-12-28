package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.material3.OutlinedRichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** What the library draws behind the text is visible, and beside the text, in every editor with a decoration. */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class, ExperimentalMaterial3Api::class)
class DecoratedEditorMarksTest {

    private val editors = mapOf<String, @Composable (RichTextState, Modifier, Boolean) -> Unit>(
        "filled" to { state, modifier, isDecorated ->
            RichTextEditor(
                state = state,
                modifier = modifier,
                label = if (isDecorated) ({ Text("Label") }) else null,
                leadingIcon = if (isDecorated) ({ Box(Modifier.size(24.dp)) }) else null,
            )
        },
        "outlined" to { state, modifier, isDecorated ->
            OutlinedRichTextEditor(
                state = state,
                modifier = modifier,
                label = if (isDecorated) ({ Text("Label") }) else null,
                leadingIcon = if (isDecorated) ({ Box(Modifier.size(24.dp)) }) else null,
            )
        },
    )

    @Test
    fun `quote bars and code backgrounds are drawn beside the text`() {
        for ((name, editor) in editors) for (direction in LayoutDirection.entries) for (isDecorated in listOf(false, true)) {
            runDesktopComposeUiTest(width = 400, height = 400) {
                val state = RichTextState().setMarkdown("Some `code` here\n\n> quote\n\n```\nblock\n```")
                state.config.quoteStyle = QuoteStyle(barColor = Color.Red)
                state.config.codeBlockBackgroundColor = Color.Green
                state.config.codeSpanBackgroundColor = Color.Blue
                setContent {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        editor(state, Modifier.width(400.dp).testTag("editor"), isDecorated)
                    }
                }
                waitForIdle()
                val message = "$name $direction $isDecorated"
                val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
                fun boundsOf(color: Color): List<Int> {
                    val points = (0 until pixels.height).flatMap { y -> (0 until pixels.width).filter { pixels[it, y] == color }.map { it to y } }
                    assertTrue(points.isNotEmpty(), "$message $color")
                    return listOf(points.minOf { it.first }, points.maxOf { it.first } + 1, points.minOf { it.second }, points.maxOf { it.second } + 1)
                }
                val layout = checkNotNull(state.textLayoutResult)
                val text = state.textFieldWindowPosition
                val textLeft = text.x
                val textRight = text.x + layout.size.width
                val (barLeft, barRight, barTop, _) = boundsOf(Color.Red)
                if (direction == LayoutDirection.Ltr) assertEquals(textLeft, barLeft.toFloat(), 1f, message)
                else assertEquals(textRight, barRight.toFloat(), 1f, message)
                assertEquals(text.y + layout.getLineTop(1), barTop.toFloat(), 1.5f, message)
                val (codeLeft, codeRight, codeTop, _) = boundsOf(Color.Green)
                assertEquals(textLeft, codeLeft.toFloat(), 1f, message)
                assertEquals(textRight, codeRight.toFloat(), 1f, message)
                assertEquals(text.y + layout.getLineTop(2) + 2, codeTop.toFloat(), 1.5f, message)
                assertTrue(abs(boundsOf(Color.Blue)[2] - text.y) < layout.getLineBottom(0), message)
            }
        }
    }

    @Test
    fun `code that is scrolled out is not drawn over the label or the padding`() {
        for ((name, editor) in editors) for (isSingleLine in listOf(false, true)) runDesktopComposeUiTest(width = 400, height = 400) {
            val separator = if (isSingleLine) " text " else "\n\n"
            val state = RichTextState().setMarkdown(List(20) { "`code`" }.joinToString(separator))
            state.config.codeSpanBackgroundColor = Color.Blue
            state.config.codeSpanStrokeColor = Color.Blue
            setContent {
                val modifier = Modifier.width(300.dp).testTag("editor")
                if (!isSingleLine) editor(state, modifier.height(160.dp), true)
                else if (name == "filled") RichTextEditor(state, modifier, singleLine = true)
                else OutlinedRichTextEditor(state, modifier, singleLine = true)
            }
            waitForIdle()
            val origin = state.textFieldWindowPosition
            val max = state.scrollState.maxValue
            assertTrue(max > 0)
            for (scroll in listOf(0, 5, 9, 14, 20, max / 2, max)) {
                runOnIdle { runBlocking { state.scrollState.scrollTo(scroll) } }
                val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
                val blue = (0 until pixels.height).flatMap { y -> (0 until pixels.width).filter { pixels[it, y] == Color.Blue }.map { it to y } }
                assertTrue(blue.isNotEmpty(), "$name $isSingleLine $scroll")
                if (isSingleLine) assertTrue(blue.minOf { it.first } >= origin.x - 4, "$name $scroll")
                else assertTrue(blue.minOf { it.second } >= origin.y - 4, "$name $scroll")
                if (isSingleLine) {
                    val layout = checkNotNull(state.textLayoutResult)
                    // A box is around its code, and nowhere else.
                    val boxes = (0 until 20).map { layout.getBoundingBox(it * 10).left to layout.getBoundingBox(it * 10 + 3).right }
                    assertTrue(blue.all { (x, _) -> boxes.any { x + scroll - origin.x in it.first - 4..it.second + 4 } }, "$name $scroll")
                }
            }
        }
    }

    @Test
    fun `the default colors can be told apart from the filled container`() = runDesktopComposeUiTest(width = 400, height = 400) {
        val state = RichTextState().setMarkdown("> quote\n\n```\nblock\n```")
        setContent { RichTextEditor(state, Modifier.width(400.dp).testTag("editor")) }
        waitForIdle()
        val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
        val layout = checkNotNull(state.textLayoutResult)
        val origin = state.textFieldWindowPosition
        val container = pixels[4, pixels.height / 2]
        fun at(x: Float, line: Int) = pixels[(origin.x + x).toInt(), (origin.y + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2).toInt()]
        assertTrue(at(1f, 0) != container, "quote")
        assertTrue(at(layout.size.width - 20f, 1) != container, "code")
    }

    @Test
    fun `a code background stays as wide as the editor when only its width is asked for`() = runDesktopComposeUiTest(width = 400, height = 400) {
        val state = RichTextState().setMarkdown("```\nblock\n```")
        state.config.codeBlockBackgroundColor = Color.Green
        var siblingWidth by mutableStateOf(300.dp)
        setContent {
            Column(Modifier.width(IntrinsicSize.Max)) {
                BasicRichTextEditor(
                    state = state,
                    modifier = Modifier.fillMaxWidth().testTag("editor"),
                    decorationBox = { inner -> Box(Modifier.padding(8.dp)) { inner() } },
                )
                Box(Modifier.width(300.dp))
                Box(Modifier.width(siblingWidth))
            }
        }
        fun greenWidth(): Int {
            val pixels = onNodeWithTag("editor").captureToImage().toPixelMap()
            val columns = (0 until pixels.width).filter { x -> (0 until pixels.height).any { pixels[x, it] == Color.Green } }
            return columns.max() - columns.min() + 1
        }
        waitForIdle()
        val before = greenWidth()
        assertTrue(before > 250, "$before")
        siblingWidth = 200.dp
        waitForIdle()
        assertEquals(before, greenWidth())
    }

    @Test
    fun `an editor in a row with intrinsic height comes to rest`() = runDesktopComposeUiTest {
        var layouts = 0
        // The loop would never return, so it ends with an error.
        setContent {
            Row(Modifier.height(IntrinsicSize.Min)) {
                BasicRichTextEditor(
                    state = remember { RichTextState().setText("text") },
                    onTextLayout = { check(++layouts < 50) { "The editor is laid out forever" } },
                    modifier = Modifier.background(Color.White),
                )
            }
        }
        waitForIdle()
        assertTrue(layouts in 1..10, "$layouts layouts")
    }
}
