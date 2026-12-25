@file:OptIn(ExperimentalRichTextApi::class, ExperimentalTestApi::class)

package com.mohamedrejeb.richeditor.beyond

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.*
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import kotlin.test.Test
import kotlin.time.measureTime

class InPlaceTableProbe {
    private val markdown = "Before the table\n\n| Plan | Price |\n| --- | --- |\n| Pro | **20** a month |\n| Team | 50 |\n\nAfter the table"
    private fun state(markdown: String) = RichTextState().apply { config.embeddedBlocks = EmbeddedBlocks(tables = true); setMarkdown(markdown) }
    private val style = TextStyle(fontSize = 16.sp)

    /** Which part keeps the screen from ever coming to rest. */
    private fun settles(name: String, slot: @Composable (Modifier) -> Unit) {
        val worker = Thread.currentThread()
        val watch = java.util.Timer(true).apply { schedule(object : java.util.TimerTask() { override fun run() = worker.interrupt() }, 9_000) }
        var layouts = 0
        val result = runCatching {
            runDesktopComposeUiTest(width = 500, height = 500) {
                val state = state(markdown)
                setContent {
                    BasicRichTextEditor(state, blocks = { table { _, _ -> slot(Modifier.testTag("in")) } }, modifier = Modifier.width(460.dp), textStyle = style, onTextLayout = { layouts++ })
                }
                waitForIdle()
                onNodeWithTag("in").performMouseInput { click() }
                waitForIdle()
                onNodeWithTag("in").performTextInput("x")
                waitForIdle()
            }
        }
        watch.cancel(); Thread.interrupted()
        println("CELL settles, $name: ${if (result.isSuccess) "yes" else "NO ${result.exceptionOrNull()!!::class.simpleName}"}, $layouts layouts of the text around")
    }

    @Test fun settles() {
        settles("text field") { m -> val s = remember { TextFieldState("abc") }; BasicTextField(s, m.fillMaxWidth()) }
        settles("rich editor") { m -> val s = remember { RichTextState().setText("abc") }; BasicRichTextEditor(s, m.fillMaxWidth()) }
        settles("text field, row with intrinsic height") { m -> val s = remember { TextFieldState("abc") }; Row(Modifier.height(IntrinsicSize.Min)) { BasicTextField(s, m.weight(1f)) } }
        settles("rich editor, row with intrinsic height") { m -> val s = remember { RichTextState().setText("abc") }; Row(Modifier.height(IntrinsicSize.Min)) { BasicRichTextEditor(s, m.weight(1f)) } }
    }

    @Test fun behaviour() = runDesktopComposeUiTest(width = 500, height = 500) {
        val state = state(markdown)
        var active: RichTextState? = null
        var layout: TextLayoutResult? = null
        setContent {
            BasicRichTextEditor(state, blocks = {
                table { table, onChange -> InPlaceTable(table, onChange, style, onActiveState = { active = it }, onLeave = { forward -> select(); state.selection = TextRange(if (forward) state.selection.max else state.selection.min) }) }
            }, modifier = Modifier.width(460.dp).testTag("editor"), textStyle = style, onTextLayout = { layout = it })
        }
        waitForIdle()
        fun tableLine() = layout!!.getLineBottom(1) - layout!!.getLineTop(1)
        val before = tableLine()
        onNodeWithTag("cell-1-0").performMouseInput { click() }
        waitForIdle()
        onNodeWithTag("cell-1-0").performKeyInput { pressKey(Key.MoveEnd) }
        for (c in " plan") { onNodeWithTag("cell-1-0").performTextInput(c.toString()); waitForIdle() }
        println("CELL typed: ${state.toMarkdown().lines()[4]}  caret in the cell ${active?.selection}, still focused ${active != null}")
        var steps = 0
        val copy = state.toMarkdown()
        while (state.history.undo()) steps++
        println("CELL undo steps in the document for 5 letters: $steps")
        while (state.history.redo()) Unit
        waitForIdle()
        println("CELL redo gives it back: ${state.toMarkdown() == copy}")
        onNodeWithTag("cell-1-0").performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
        println("CELL tab goes on to: '${active?.annotatedString?.text}'")
        active!!.selection = TextRange(3, 4)
        active!!.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)); waitForIdle()
        println("CELL bold in a cell through the state of the cell: ${state.toMarkdown().lines()[4]}")
        state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)); waitForIdle()
        println("CELL bold through the state of the document, as a toolbar does today: ${state.toMarkdown().lines()[4]}, isBold in document ${state.currentSpanStyle.fontWeight}")
        onNodeWithTag("cell-1-1").performKeyInput { pressKey(Key.MoveEnd) }
        onNodeWithTag("cell-1-1").performTextInput(" and a lot more text so that the cell needs a few more lines than it had"); waitForIdle()
        println("CELL the line grows with the cell: $before -> ${tableLine()}")
        captureToImage().let { javax.imageio.ImageIO.write(it.toAwtImage(), "png", java.io.File("/tmp/shots/table-desktop.png").apply { parentFile.mkdirs() }) }
        // Out of the last cell and back into the text.
        onNodeWithTag("cell-1-1").performKeyInput { pressKey(Key.Tab) }; waitForIdle()
        onNodeWithTag("cell-2-0").performKeyInput { pressKey(Key.Tab) }; waitForIdle()
        onNodeWithTag("cell-2-1").performKeyInput { pressKey(Key.Tab) }; waitForIdle()
        println("CELL after the last cell: caret of the document ${state.selection}, focused ${onNodeWithTag("editor").fetchSemanticsNode().config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Focused) { null }}")
        onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionLeft) }; waitForIdle()
        println("CELL arrow left from behind the table: ${state.selection}, in a cell: ${active != null}")
        onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }; waitForIdle()
        onNodeWithTag("editor").performTextInput("X"); waitForIdle()
        println("CELL typing in the text again: ${state.toMarkdown().lines().last()}")
    }

    @Test fun cost() {
        for ((rows, every) in listOf(5 to false, 5 to true, 40 to false, 40 to true)) runDesktopComposeUiTest(width = 700, height = 3000) {
            val state = state("Before\n\n| a | b | c | d | e |\n|---|---|---|---|---|\n" + List(rows) { "| cell $it | two | three | four | five |" }.joinToString("\n") + "\n\nAfter")
            val open = measureTime {
                setContent {
                    BasicRichTextEditor(state, blocks = { table { t, change -> InPlaceTable(t, change, style, every) } }, modifier = Modifier.width(660.dp).testTag("editor"), textStyle = style)
                }
                waitForIdle()
            }
            onNodeWithTag("cell-1-0").performMouseInput { click() }; waitForIdle()
            val type = (1..25).map { measureTime { onNodeWithTag("cell-1-0").performTextInput("x"); waitForIdle() } }.drop(5).sorted()[10]
            println("CELL ${rows + 1} x 5 cells, every cell an editor $every: open $open, one letter in a cell $type")
        }
    }
}
