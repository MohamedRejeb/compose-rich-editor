package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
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

    private companion object {
        const val VIEW_WIDTH = 240
        const val TEXT_TAG = "text"
        const val ACTION_TAG = "action"
    }
}
