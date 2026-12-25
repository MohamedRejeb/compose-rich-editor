package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Code reads left to right, also in an app whose language does not. */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class CodeBlockRightToLeftTest {

    // The first line opens with an Arabic comment, the third has no letter that gives a direction.
    private val code = "# \u0645\u0631\u062D\u0628\u0627\nx = 1\n}\n\ny = 2"
    private val markdown = "\u0645\u0631\u062D\u0628\u0627\n\n```python\n$code\n```"

    private fun DesktopComposeUiTest.setRightToLeftContent(content: @Composable () -> Unit) {
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
        }
        waitForIdle()
    }

    private fun assertCodeIsLeftToRight(layout: TextLayoutResult, from: Int, maxLeft: Float) {
        for (line in layout.getLineForOffset(from) until layout.lineCount) {
            val start = layout.getLineStart(line)
            assertEquals(ResolvedTextDirection.Ltr, layout.getParagraphDirection(start), "direction of line $line")
            assertTrue(layout.getLineLeft(line) <= maxLeft, "line $line starts at ${layout.getLineLeft(line)}")
        }
    }

    @Test
    fun `wrapping code in read-only text`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown(markdown) }
        var layout: TextLayoutResult? = null
        setRightToLeftContent {
            BasicRichText(state = state, modifier = Modifier.width(300.dp), onTextLayout = { layout = it })
        }

        val result = assertNotNull(layout)
        assertEquals(ResolvedTextDirection.Rtl, result.getParagraphDirection(0), "the text around the block")
        assertCodeIsLeftToRight(result, state.renderedCodeBlocks.single().range.min, maxLeft = 13f)
    }

    @Test
    fun `code in the editor`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown(markdown) }
        setRightToLeftContent { BasicRichTextEditor(state = state, modifier = Modifier.width(300.dp)) }

        val result = assertNotNull(state.textLayoutResult)
        assertCodeIsLeftToRight(result, state.renderedCodeBlocks.single().range.min, maxLeft = 13f)
    }

    @Test
    fun `a scrolling block starts at the left edge`() = runDesktopComposeUiTest {
        val longLine = "val numbers = listOf(" + (1..60).joinToString(", ") + ")"
        val state = RichTextState().apply { setMarkdown("```kotlin\n$code\n$longLine\n```") }
        setRightToLeftContent {
            BasicRichText(
                state = state,
                modifier = Modifier.width(300.dp).testTag(TEXT_TAG),
                codeBlockOverflow = CodeBlockOverflow.Scroll,
            )
        }

        val nodes = onAllNodesWithText(longLine, substring = true)
        val widest = nodes.fetchSemanticsNodes().let { all -> all.indexOf(all.maxBy { it.size.width }) }
        val results = mutableListOf<TextLayoutResult>()
        nodes[widest].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertCodeIsLeftToRight(results.single(), from = 0, maxLeft = 0f)
        val view = onNodeWithTag(TEXT_TAG).getUnclippedBoundsInRoot()
        assertEquals(view.left + 12.dp, nodes[widest].getUnclippedBoundsInRoot().left)
    }

    @Test
    fun `a scrolling block starts at the left edge of a text without a width limit`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("${"word ".repeat(30)}\n\n```\n$SHORT_CODE\n```") }
        var layout: TextLayoutResult? = null
        setRightToLeftContent {
            Box(Modifier.width(300.dp).horizontalScroll(rememberScrollState())) {
                BasicRichText(
                    state = state,
                    onTextLayout = { layout = it },
                    codeBlockOverflow = CodeBlockOverflow.Scroll,
                )
            }
        }

        assertEquals(0f, assertNotNull(layout).placeholderRects.single()?.left)
    }

    @Test
    fun `the action sits at the end of the code`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown(markdown) }
        setRightToLeftContent {
            BasicRichText(
                state = state,
                modifier = Modifier.width(300.dp).testTag(TEXT_TAG),
                codeBlockAction = { _ -> Box(Modifier.size(20.dp).testTag(ACTION_TAG)) },
            )
        }

        assertEquals(
            onNodeWithTag(TEXT_TAG).getUnclippedBoundsInRoot().right,
            onNodeWithTag(ACTION_TAG).getUnclippedBoundsInRoot().right,
        )
    }

    @Test
    fun `BasicCodeText looks and scrolls the same in both directions`() = runDesktopComposeUiTest {
        val code = "$code\n" + (1..60).joinToString(" ")
        setContent {
            Column(Modifier.width(200.dp)) {
                for (direction in LayoutDirection.entries) {
                    CompositionLocalProvider(LocalLayoutDirection provides direction) {
                        BasicCodeText(code = code, language = null, modifier = Modifier.testTag(direction.name))
                    }
                }
            }
        }
        waitForIdle()
        fun pixels(direction: LayoutDirection) =
            onNodeWithTag(direction.name).captureToImage().toPixelMap().let { it.buffer.toList() }

        val start = pixels(LayoutDirection.Ltr)
        assertTrue(start.distinct().size > 1, "the code is drawn")
        assertEquals(start, pixels(LayoutDirection.Rtl), "before scrolling")

        for (direction in LayoutDirection.entries) {
            onNodeWithTag(direction.name).performTouchInput { swipeLeft() }
        }
        waitForIdle()
        assertTrue(start != pixels(LayoutDirection.Ltr), "the code scrolled")
        assertEquals(pixels(LayoutDirection.Ltr), pixels(LayoutDirection.Rtl), "after scrolling")
    }

    @Test
    fun `BasicCodeText starts short code at the left edge`() = runDesktopComposeUiTest {
        var layout: TextLayoutResult? = null
        setRightToLeftContent {
            Box(Modifier.width(200.dp)) {
                BasicCodeText(
                    code = code,
                    language = null,
                    modifier = Modifier.fillMaxWidth(),
                    onTextLayout = { layout = it },
                )
            }
        }

        assertCodeIsLeftToRight(assertNotNull(layout), from = 0, maxLeft = 0f)
    }

    @Test
    fun `a text direction in the style of BasicCodeText wins`() = runDesktopComposeUiTest {
        var layout: TextLayoutResult? = null
        setRightToLeftContent {
            BasicCodeText(
                code = "x = 1",
                language = null,
                style = TextStyle(textDirection = TextDirection.Rtl),
                onTextLayout = { layout = it },
            )
        }

        assertEquals(ResolvedTextDirection.Rtl, assertNotNull(layout).getParagraphDirection(0))
    }

    private companion object {
        const val SHORT_CODE = "x = 1"
        const val TEXT_TAG = "text"
        const val ACTION_TAG = "action"
    }
}
