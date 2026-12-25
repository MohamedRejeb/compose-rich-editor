package com.mohamedrejeb.richeditor.beyond

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.*
import kotlin.test.Test

/** Which way of adding space between paragraphs in a stock text field gives an exact gap, and what the caret does. */
@OptIn(ExperimentalTestApi::class)
class SpacingTechniquesProbe {
    private val paragraphs = listOf(
        "A first paragraph that is long enough to wrap onto a second and maybe a third line here",
        "Short", "", "Another one that is long enough to wrap onto a second line for sure", "End",
    )
    private val text = paragraphs.joinToString(" ")
    private val starts = paragraphs.runningFold(0) { at, p -> at + p.length + 1 }.dropLast(1)
    private val gap = 24f

    private fun TextFieldBuffer.paragraphStyles(insertedPerGap: Int = 0, skipLast: Boolean = false) {
        paragraphs.forEachIndexed { i, p ->
            val start = starts[i] + i * insertedPerGap
            val end = start + p.length + if (i == paragraphs.lastIndex) 0 else 1
            addStyle(ParagraphStyle(), start, end)
        }
    }

    /** The separator is a small glyph shifted down, so only the last line of a paragraph gets deeper. */
    private val shiftedSeparator = OutputTransformation {
        paragraphStyles()
        starts.drop(1).forEach { addStyle(SpanStyle(fontSize = 1.sp, baselineShift = BaselineShift(-gap)), it - 1, it) }
    }

    /** A line of its own that is only in the output, so no caret position of the document is in it. */
    private val outputLine = OutputTransformation {
        starts.drop(1).asReversed().forEach { replace(it - 1, it, " \u200B") }
        paragraphStyles(insertedPerGap = 1)
        starts.drop(1).forEachIndexed { i, start ->
            val at = start + i
            addStyle(
                ParagraphStyle(lineHeight = gap.sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)),
                at, at + 1,
            )
            addStyle(SpanStyle(fontSize = 1.sp), at, at + 1)
        }
    }

    /** The same with only a word joiner's height: which part of the line is the gap and which is the font. */
    private fun outputLineOf(char: String, size: Float) = OutputTransformation {
        starts.drop(1).asReversed().forEach { replace(it - 1, it, " $char") }
        paragraphStyles(insertedPerGap = 1)
        starts.drop(1).forEachIndexed { i, start ->
            val at = start + i
            addStyle(ParagraphStyle(lineHeight = gap.sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None)), at, at + 1)
            addStyle(SpanStyle(fontSize = size.sp), at, at + 1)
        }
    }

    private val none = OutputTransformation { paragraphStyles() }

    private fun probe(name: String, transformation: OutputTransformation, style: TextStyle) =
        runDesktopComposeUiTest(width = 400, height = 700) {
            val state = TextFieldState(text)
            var result: (() -> TextLayoutResult?)? = null
            setContent {
                BasicTextField(
                    state, Modifier.width(260.dp).testTag("f"), textStyle = style, outputTransformation = transformation,
                    lineLimits = TextFieldLineLimits.MultiLine(), onTextLayout = { result = it },
                )
            }
            waitForIdle()
            val layout = result!!()!!
            println("== $name  layoutLength=${layout.layoutInput.text.length} model=${text.length}")
            for (line in 0 until layout.lineCount) {
                println("  line $line ${layout.getLineTop(line)}..${layout.getLineBottom(line)} baseline ${layout.getLineBaseline(line)} '${layout.layoutInput.text.text.substring(layout.getLineStart(line), layout.getLineEnd(line)).take(24)}'")
            }
            val inserted = (layout.layoutInput.text.length - text.length) / (paragraphs.size - 1)
            fun cursor(offset: Int): Any {
                val before = starts.drop(1).count { it <= offset }
                return layout.getCursorRect(offset + before * inserted).let { "${it.top}..${it.bottom}" }
            }
            println("  caret start of p0 ${cursor(0)}, end of p0 ${cursor(starts[1] - 1)}, start of p1 ${cursor(starts[1])}, empty ${cursor(starts[2])}, end ${cursor(text.length)}")
            onNodeWithTag("f").performMouseInput { click(Offset(5f, 5f)) }
            waitForIdle()
            val seen = mutableListOf(state.selection.start)
            repeat(12) {
                onNodeWithTag("f").performKeyInput { pressKey(Key.DirectionDown) }
                waitForIdle(); seen += state.selection.start
            }
            println("  arrow down $seen  starts $starts")
            state.edit { selection = TextRange(starts[1] - 2) }
            val right = mutableListOf(state.selection.start)
            repeat(4) { onNodeWithTag("f").performKeyInput { pressKey(Key.DirectionRight) }; waitForIdle(); right += state.selection.start }
            println("  arrow right over the gap $right")
            val taps = (0 until layout.size.height / 6).map { y ->
                onNodeWithTag("f").performMouseInput { click(Offset(2f, y * 6f)) }
                waitForIdle(); mainClock.advanceTimeBy(1000)
                y * 6 to state.selection.start
            }
            println("  taps at the left edge ${taps.groupBy({ it.second }, { it.first }).map { (k, v) -> "$k: ${v.first()}..${v.last()}" }}")
            // Typing at the end of a paragraph, then removing it again.
            state.edit { selection = TextRange(starts[1] - 1) }
            onNodeWithTag("f").performTextInput("x")
            waitForIdle()
            println("  typed: ${state.text.toString() == text.replaceRange(starts[1] - 1, starts[1] - 1, "x")}")
        }

    @Test fun techniques() {
        for ((n, s) in listOf("no line height" to TextStyle(fontSize = 16.sp), "24 sp, trim none" to TextStyle(fontSize = 16.sp, lineHeight = 24.sp, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)), "24 sp, trimmed" to TextStyle(fontSize = 16.sp, lineHeight = 24.sp))) {
            probe("none / $n", none, s)
            probe("shifted separator / $n", shiftedSeparator, s)
            probe("output line / $n", outputLine, s)
        }
        for ((n, s) in listOf("no line height" to TextStyle(fontSize = 16.sp), "24 sp" to TextStyle(fontSize = 16.sp, lineHeight = 24.sp))) {
            probe("output space 1sp / $n", outputLineOf(" ", 1f), s)
            probe("output zwsp 16sp / $n", outputLineOf("\u200B", 16f), s)
            probe("output space 16sp / $n", outputLineOf(" ", 16f), s)
        }
    }
}
