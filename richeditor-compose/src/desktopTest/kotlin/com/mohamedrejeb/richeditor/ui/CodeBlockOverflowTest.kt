package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextHighlight
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.linesOf
import com.mohamedrejeb.richeditor.model.verticalBoundsOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * `CodeBlockOverflow.Scroll`: a code block is one line of the text layout, drawn by a box that
 * scrolls sideways, while the text around it wraps as before and text offsets stay the model's.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class CodeBlockOverflowTest {

    private val longLine = "val numbers = listOf(" + (1..60).joinToString(", ") + ")"
    private val prose = "Some text in front of the code that is long enough to need more than one line here."
    private val markdown = "$prose\n\n```kotlin\n$longLine\nval b = 2\n```\n\nAfter"

    private fun DesktopComposeUiTest.layoutOf(
        state: RichTextState,
        overflow: CodeBlockOverflow,
        action: Boolean = false,
    ): TextLayoutResult {
        var layout: TextLayoutResult? = null
        setContent {
            BasicRichText(
                state = state,
                modifier = Modifier.width(VIEW_WIDTH.dp).testTag(TEXT_TAG),
                onTextLayout = { layout = it },
                codeBlockAction = if (action) { _ -> Box(Modifier.size(20.dp).testTag(ACTION_TAG)) } else null,
                codeBlockOverflow = overflow,
            )
        }
        waitForIdle()
        return assertNotNull(layout)
    }

    private fun state() = RichTextState().apply {
        config.codeBlockBackgroundColor = Color.Red
        setMarkdown(markdown)
    }

    @Test
    fun `a wrapping block spreads a long line over several lines`() = runDesktopComposeUiTest {
        val state = state()
        val layout = layoutOf(state, CodeBlockOverflow.Wrap)

        val lines = assertNotNull(layout.linesOf(state.renderedCodeBlocks.single()))
        assertTrue(lines.last - lines.first + 1 > 2, "the block takes $lines")
    }

    @Test
    fun `a scrolling block is one line of the layout`() = runDesktopComposeUiTest {
        val state = state()
        val layout = layoutOf(state, CodeBlockOverflow.Scroll)

        val lines = assertNotNull(layout.linesOf(state.renderedCodeBlocks.single()))
        assertEquals(lines.first, lines.last)
    }

    @Test
    fun `the text around a scrolling block still wraps and keeps its offsets`() = runDesktopComposeUiTest {
        val state = state()
        val layout = layoutOf(state, CodeBlockOverflow.Scroll)

        assertEquals(state.annotatedString.text, layout.layoutInput.text.text)
        assertTrue(layout.getLineForOffset(prose.length - 1) > layout.getLineForOffset(0), "the first paragraph wraps")
        val after = state.annotatedString.text.indexOf("After")
        assertTrue(layout.getLineForOffset(after) > layout.getLineForOffset(state.renderedCodeBlocks.single().range.min))
    }

    @Test
    fun `the code of a scrolling block keeps its lines and is wider than the view`() = runDesktopComposeUiTest {
        val state = state()
        val layout = layoutOf(state, CodeBlockOverflow.Scroll)

        // The outer text holds the code as the placeholder's alternate text; the wider node is the code itself.
        val code = onAllNodesWithText(longLine, substring = true).fetchSemanticsNodes().maxBy { it.size.width }
        assertTrue(code.size.width > VIEW_WIDTH, "the code is ${code.size.width} wide")
        val bounds = assertNotNull(layout.verticalBoundsOf(state.renderedCodeBlocks.single()))
        assertTrue(
            bounds.endInclusive - bounds.start >= code.size.height,
            "the block is ${bounds.endInclusive - bounds.start} tall for code ${code.size.height} tall",
        )
    }

    @Test
    fun `a scrolling block can be scrolled sideways`() = runDesktopComposeUiTest {
        layoutOf(state(), CodeBlockOverflow.Scroll)

        val scrollers = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .fetchSemanticsNodes()
        val range = scrollers.single().config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)
        assertTrue(assertNotNull(range).maxValue() > 0f)
    }

    @Test
    fun `the background and the action are still drawn on a scrolling block`() = runDesktopComposeUiTest {
        val state = state()
        val layout = layoutOf(state, CodeBlockOverflow.Scroll, action = true)

        val bounds = assertNotNull(layout.verticalBoundsOf(state.renderedCodeBlocks.single()))
        val pixels = onNodeWithTag(TEXT_TAG).captureToImage().toPixelMap()
        // Just inside the top and the bottom of the block, at the end of the view.
        for (y in listOf(bounds.start.toInt() + 6, bounds.endInclusive.toInt() - 6)) {
            val edge = pixels[pixels.width - 2, y]
            assertTrue(edge.red > 0.8f && edge.green < 0.3f, "the background covers the block at y=$y: $edge")
        }
        onNodeWithTag(ACTION_TAG).assertExists()
    }

    @Test
    fun `two scrolling blocks in a row are laid out`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("Text\n\n```\none\n```\n\n```\ntwo\n```\n\nAfter") }
        val layout = layoutOf(state, CodeBlockOverflow.Scroll)

        assertEquals(2, state.renderedCodeBlocks.size)
        assertEquals(4, layout.lineCount)
    }

    @Test
    fun `a text that starts with a scrolling block is laid out`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```\ncode\n```\n\nAfter") }

        assertEquals(2, layoutOf(state, CodeBlockOverflow.Scroll).lineCount)
    }

    @Test
    fun `a text that is only a scrolling block is laid out`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```\ncode\n```") }

        assertEquals(1, layoutOf(state, CodeBlockOverflow.Scroll).lineCount)
    }

    @Test
    fun `an empty last line of a scrolling block at the end adds no line below the block`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("Text\n\n```\ncode\n\n```") }

        assertEquals("code\n", state.renderedCodeBlocks.single().code)
        assertEquals(2, layoutOf(state, CodeBlockOverflow.Scroll).lineCount)
    }

    /** The height a parent that asks for intrinsic size gives the text, and the height of the text itself. */
    private fun DesktopComposeUiTest.intrinsicAndLaidOutHeight(
        state: RichTextState,
        minLines: Int = 1,
        maxLines: Int = Int.MAX_VALUE,
    ): Pair<Int, Int> {
        setContent {
            Column {
                Row(Modifier.width(VIEW_WIDTH.dp).height(IntrinsicSize.Min).testTag(PARENT_TAG)) {
                    Box(Modifier.width(4.dp).fillMaxHeight())
                    BasicRichText(
                        state = state,
                        minLines = minLines,
                        maxLines = maxLines,
                        codeBlockOverflow = CodeBlockOverflow.Scroll,
                    )
                }
                BasicRichText(
                    state = remember { state.copy().apply { highlights = state.highlights } },
                    modifier = Modifier.width((VIEW_WIDTH - 4).dp).testTag(TEXT_TAG),
                    minLines = minLines,
                    maxLines = maxLines,
                    codeBlockOverflow = CodeBlockOverflow.Scroll,
                )
            }
        }
        waitForIdle()
        return onNodeWithTag(PARENT_TAG).fetchSemanticsNode().size.height to
            onNodeWithTag(TEXT_TAG).fetchSemanticsNode().size.height
    }

    @Test
    fun `a parent that asks for intrinsic height gets the height of the text`() = runDesktopComposeUiTest {
        val (parent, text) = intrinsicAndLaidOutHeight(state())
        assertEquals(text, parent)
    }

    @Test
    fun `the intrinsic height follows the line limits`() = runDesktopComposeUiTest {
        val (parent, text) = intrinsicAndLaidOutHeight(state(), maxLines = 1)
        assertEquals(text, parent)
    }

    @Test
    fun `the intrinsic height follows the least number of lines`() = runDesktopComposeUiTest {
        val short = RichTextState().apply { setMarkdown("```\ncode\n```") }
        val (parent, text) = intrinsicAndLaidOutHeight(short, minLines = 12)
        assertEquals(text, parent)
    }

    @Test
    fun `the intrinsic height counts lists and images`() = runDesktopComposeUiTest {
        val state = RichTextState().apply {
            setHtml(
                "<ul><li>$prose</li></ul><p>a <img src=\"a.png\" width=\"40\" height=\"90\"> b</p>" +
                    "<pre><code>$longLine</code></pre>",
            )
        }
        val (parent, text) = intrinsicAndLaidOutHeight(state)
        assertEquals(text, parent)
        assertTrue(text > 90, "the image is part of the $text")
    }

    @Test
    fun `the intrinsic height counts highlights`() = runDesktopComposeUiTest {
        val state = state().apply {
            highlights = listOf(RichTextHighlight(TextRange(0, 4), SpanStyle(fontSize = 60.sp)))
        }
        val (parent, text) = intrinsicAndLaidOutHeight(state)
        assertEquals(text, parent)
    }

    @Test
    fun `a parent that asks for intrinsic size follows a block that arrives and grows`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("Just text") }
        setContent {
            Row(Modifier.width(VIEW_WIDTH.dp).height(IntrinsicSize.Min).testTag(PARENT_TAG)) {
                BasicRichText(state = state, codeBlockOverflow = CodeBlockOverflow.Scroll)
            }
        }
        val heights = listOf("Just text", "Just text\n\n```\none", "Just text\n\n```\none\ntwo\nthree").map {
            state.setMarkdown(it)
            waitForIdle()
            onNodeWithTag(PARENT_TAG).fetchSemanticsNode().size.height
        }
        assertTrue(heights[0] < heights[1] && heights[1] < heights[2], "the parent grew: $heights")
    }

    @Test
    fun `intrinsic widths of a text with a scrolling block`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("Hi\n\n```\nsome words of code\n```") }
        setContent {
            Column {
                for ((tag, size) in listOf("min" to IntrinsicSize.Min, "max" to IntrinsicSize.Max)) {
                    Box(Modifier.width(size).testTag(tag)) {
                        BasicRichText(state = remember { state.copy() }, codeBlockOverflow = CodeBlockOverflow.Scroll)
                    }
                }
                Row {
                    BasicRichText(
                        state = remember { state.copy() },
                        modifier = Modifier.wrapContentWidth(unbounded = true).testTag("natural"),
                        codeBlockOverflow = CodeBlockOverflow.Scroll,
                    )
                }
            }
        }
        waitForIdle()
        val (min, max, natural) = listOf("min", "max", "natural")
            .map { onNodeWithTag(it).fetchSemanticsNode().size.width }
        assertTrue(min in 1 until max, "min=$min max=$max")
        assertEquals(natural, max)
    }

    /** The layouts of the texts that show [text], without those where a placeholder stands for the code. */
    private fun DesktopComposeUiTest.layoutsShowing(text: String): List<TextLayoutResult> =
        onAllNodesWithText(text, substring = true).fetchSemanticsNodes().map { node ->
            val results = mutableListOf<TextLayoutResult>()
            assertNotNull(node.config[SemanticsActions.GetTextLayoutResult].action).invoke(results)
            results.single()
        }.filter { it.layoutInput.placeholders.isEmpty() }

    private fun DesktopComposeUiTest.codeLayout(text: String): TextLayoutResult = layoutsShowing(text).single()

    /** What is drawn at [offset] when every style range over it is applied in order. */
    private fun TextLayoutResult.styleAt(offset: Int): SpanStyle =
        layoutInput.text.spanStyles.filter { offset in it.start until it.end }
            .fold(layoutInput.style.toSpanStyle()) { style, range -> style.merge(range.item) }

    private fun RichTextState.rangeOf(text: String): TextRange =
        annotatedString.text.indexOf(text).let { TextRange(it, it + text.length) }

    @Test
    fun `highlights are drawn inside a scrolling block`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("Text\n\n```kotlin\nval a = 1\nval b = 2\n```\n\nAfter") }
        state.highlights = listOf(RichTextHighlight(state.rangeOf("val b"), SpanStyle(Color.White, background = Color.Blue)))
        val layout = layoutOf(state, CodeBlockOverflow.Scroll)

        val code = codeLayout("val a")
        val start = code.layoutInput.text.text.indexOf("val b")
        for (offset in code.layoutInput.text.indices) {
            val style = code.styleAt(offset)
            if (offset in start until start + 5) {
                assertEquals(Color.Blue, style.background, "at $offset")
                assertEquals(Color.White, style.color, "a highlight wins over the colour of a token, at $offset")
            } else {
                assertTrue(style.background != Color.Blue, "at $offset")
            }
        }
        assertTrue(layout.layoutInput.text.spanStyles.none { it.item.background == Color.Blue }, "drawn once")
    }

    @Test
    fun `a highlight that starts before a scrolling block is drawn on both sides`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("Some text\n\n```\none\ntwo\n```") }
        state.highlights = listOf(RichTextHighlight(state.rangeOf("text one"), SpanStyle(background = Color.Blue)))
        val layout = layoutOf(state, CodeBlockOverflow.Scroll)

        assertEquals(Color.Blue, layout.styleAt(state.rangeOf("text").min).background)
        val code = codeLayout("one")
        assertEquals("one\ntwo", code.layoutInput.text.text)
        assertEquals(Color.Blue, code.styleAt(0).background)
        assertTrue(code.styleAt(4).background != Color.Blue)
    }

    @Test
    fun `highlights are drawn in each of several scrolling blocks`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```\none\n```\n\n```\ntwo\n```\n\nText\n\n```\nthree\n```") }
        val whole = TextRange(state.rangeOf("ne").min, state.rangeOf("thr").max)
        state.highlights = listOf(RichTextHighlight(whole, SpanStyle(background = Color.Blue)))
        val layout = layoutOf(state, CodeBlockOverflow.Scroll)

        assertEquals(Color.Blue, layout.styleAt(state.rangeOf("Text").min).background)
        val highlighted = listOf("one", "two", "three").map { word ->
            val code = codeLayout(word)
            word.indices.filter { code.styleAt(it).background == Color.Blue }
        }
        assertEquals(listOf(listOf(1, 2), listOf(0, 1, 2), listOf(0, 1, 2)), highlighted)
    }

    @Test
    fun `the text's own styles are drawn inside a scrolling block`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```kotlin\nval a = 1\nval b = 2\n```") }
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold, background = Color.Green), state.rangeOf("b = 2"))
        layoutOf(state, CodeBlockOverflow.Scroll)

        val code = codeLayout("val a")
        val offset = code.layoutInput.text.text.indexOf("b = 2")
        assertEquals(FontWeight.Bold, code.styleAt(offset).fontWeight)
        assertEquals(Color.Green, code.styleAt(offset).background)
        assertTrue(code.styleAt(0).fontWeight != FontWeight.Bold)
    }

    @Test
    fun `code with a relative font size is as wide in a scrolling block as in a wrapping one`() = runDesktopComposeUiTest {
        val state = RichTextState().apply {
            config.codeBlockTextStyle = SpanStyle(fontSize = 0.5.em)
            setMarkdown("```\nsome code\n```")
        }
        setContent {
            Column {
                for (overflow in listOf(CodeBlockOverflow.Wrap, CodeBlockOverflow.Scroll)) {
                    BasicRichText(
                        state = remember { state.copy() },
                        modifier = Modifier.width(VIEW_WIDTH.dp),
                        style = TextStyle(fontSize = 30.sp),
                        codeBlockOverflow = overflow,
                    )
                }
            }
        }
        waitForIdle()
        val widths = layoutsShowing("some code").map { it.getBoundingBox(8).right - it.getBoundingBox(0).left }
        assertEquals(2, widths.size)
        assertEquals(widths[0], widths[1], 0.5f)
    }

    @Test
    fun `new highlights keep the scroll position of a block`() = runDesktopComposeUiTest {
        val state = state()
        layoutOf(state, CodeBlockOverflow.Scroll)
        val scroller = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
        scroller.performSemanticsAction(SemanticsActions.ScrollBy) { it(100f, 0f) }
        waitForIdle()
        fun position() = scroller.fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()
        val before = position()
        assertTrue(before > 0f)

        state.highlights = listOf(RichTextHighlight(state.rangeOf("numbers"), SpanStyle(background = Color.Blue)))
        waitForIdle()
        assertEquals(Color.Blue, codeLayout("val numbers").styleAt(4).background)
        assertEquals(before, position())
    }

    @Test
    fun `the intrinsic height counts highlights inside a scrolling block`() = runDesktopComposeUiTest {
        val state = state()
        state.highlights = listOf(RichTextHighlight(state.rangeOf("numbers"), SpanStyle(fontSize = 60.sp)))
        val (parent, text) = intrinsicAndLaidOutHeight(state)
        assertEquals(text, parent)
        assertTrue(layoutsShowing("val numbers").all { it.size.height > 60 }, "the code is as tall as the highlight")
    }

    private companion object {
        const val VIEW_WIDTH = 240
        const val TEXT_TAG = "text"
        const val ACTION_TAG = "action"
        const val PARENT_TAG = "parent"
    }
}
