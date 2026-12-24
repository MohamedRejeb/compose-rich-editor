package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TextLayoutSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The first and last line of a code block are taller, to make room around the code. A line height
 * counts for every row of a line that wraps, which opened that room between the rows too. Such a
 * line has a normal height now, which each composable decides from its own layout.
 */
@OptIn(ExperimentalTestApi::class)
class WrappedCodeLineHeightTest {

    private val long = "aaaa bbbb cccc dddd eeee ffff gggg hhhh iiii jjjj"
    private val narrow = 200.dp
    private val wide = 900.dp

    /** The font size is 14 here, and a wrapped line has 1.5 times that. */
    private val wrappedHeight = 21f

    @Test
    fun `the rows of a wrapped line are not as far apart as the edge of a block`() {
        listOf(
            "```\n$long\n```",
            "```\n$long\nb\n```",
            "```\nb\n$long\n```",
            "text\n\n```\n$long\nb\n$long\n```\n\ntext",
            "- item\n\n  ```\n  $long\n  ```\n\ntext",
            "> ```\n> $long\n> ```",
        ).forEach { markdown ->
            val layout = readOnlyLayout(markdown, narrow)
            val wrapped = layout.wrappedRows()
            assertTrue(wrapped.size > 1, markdown)
            wrapped.forEach { assertEquals(wrappedHeight, layout.height(it), 1.5f, "row $it of $markdown") }
        }
    }

    @Test
    fun `a line that does not wrap keeps the room around it`() {
        val layout = readOnlyLayout("```\nshort\n$long\n```", narrow)
        assertEquals(24.5f, layout.height(0), 1.5f)
        assertEquals(29.4f, readOnlyLayout("```\n$long\n```", wide).height(0), 1.5f)
    }

    @Test
    fun `the height follows the width`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```\n$long\n```") }
        var width by mutableStateOf(narrow)
        var layout: TextLayoutResult? = null
        setContent { Box(Modifier.width(width)) { BasicRichText(state, Modifier.fillMaxWidth(), onTextLayout = { layout = it }) } }
        waitForIdle()
        assertEquals(wrappedHeight, assertNotNull(layout).height(0), 1.5f)

        width = wide
        waitForIdle()
        assertEquals(1, assertNotNull(layout).lineCount)
        assertEquals(29.4f, assertNotNull(layout).height(0), 1.5f)
    }

    @Test
    fun `a text that is shown again has its height from the first frame`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```\n$long\n```") }
        var isShown by mutableStateOf(true)
        val heights = mutableListOf<Float>()
        setContent {
            if (isShown) Box(Modifier.width(narrow)) {
                BasicRichText(state, Modifier.fillMaxWidth(), onTextLayout = { heights += it.height(0) })
            }
        }
        waitForIdle()
        isShown = false
        waitForIdle()
        heights.clear()

        isShown = true
        waitForIdle()
        assertTrue(heights.isNotEmpty())
        heights.forEach { assertEquals(wrappedHeight, it, 1.5f) }
    }

    @Test
    fun `two composables of one state each have their own heights and settle`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```\n$long\n```") }
        val layouts = arrayOfNulls<TextLayoutResult>(2)
        var layoutCount = 0
        setContent {
            Column {
                Box(Modifier.width(narrow)) { BasicRichText(state, Modifier.fillMaxWidth(), onTextLayout = { layouts[0] = it; layoutCount++ }) }
                Box(Modifier.width(wide)) { BasicRichText(state, Modifier.fillMaxWidth(), onTextLayout = { layouts[1] = it; layoutCount++ }) }
            }
        }
        waitForIdle()

        assertEquals(wrappedHeight, assertNotNull(layouts[0]).height(0), 1.5f)
        assertEquals(29.4f, assertNotNull(layouts[1]).height(0), 1.5f)
        assertTrue(layoutCount <= 6, "$layoutCount layouts")
    }

    @Test
    fun `a line cut off by maxLines has a height too`() = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```\n$long\n$long\n```") }
        var layout: TextLayoutResult? = null
        setContent { Box(Modifier.width(narrow)) { BasicRichText(state, maxLines = 2, onTextLayout = { layout = it }) } }
        waitForIdle()

        assertEquals(2, assertNotNull(layout).lineCount)
        assertEquals(wrappedHeight, assertNotNull(layout).height(0), 1.5f)
    }

    @Test
    fun `typing in the editor changes the height when the line starts to wrap`() = runEditorTest("short") { state ->
        assertEquals(29.4f, state.layout().height(0), 1.5f)

        state.textFieldState.edit { selection = TextRange(length) }
        onNodeWithTag("editor").performTextInput(" $long")
        waitForIdle()
        assertTrue(state.layout().lineCount > 1)
        assertEquals(wrappedHeight, state.layout().height(0), 1.5f)
    }

    @Test
    fun `typing in a wrapped line and moving it never shows the tall rows`() = runEditorTest(long) { state ->
        val heights = mutableListOf<Float>()
        onLayout = { heights += it.height(it.lineCount - 1) }

        state.textFieldState.edit { selection = TextRange(length) }
        onNodeWithTag("editor").performTextInput("k")
        waitForIdle()
        state.addTextAtIndex(0, "x")
        waitForIdle()

        assertTrue(heights.isNotEmpty())
        heights.forEach { assertEquals(wrappedHeight, it, 1.5f) }
    }

    /** A parent that asks an editor for its size gets layouts of other widths, which are never drawn. */
    @Test
    fun `a layout that is not drawn does not change the height`() = runEditorTest(long) { state ->
        val source = assertNotNull(state.textLayoutOwner)
        val drawn = state.layout()
        val measured = readOnlyLayout("```\n$long\n```", wide)
        assertEquals(1, measured.lineCount)
        val wrapped = source.wrappedCodeLines(long, listOf(TextRange(0, long.length)))

        state.onTextLayout(measured, Density(1f), source)
        assertEquals(wrapped, source.wrappedCodeLines(long, listOf(TextRange(0, long.length))))
        state.onTextLayout(drawn, Density(1f), source)
        waitForIdle()
        assertEquals(wrappedHeight, state.layout().height(0), 1.5f)
    }

    /** On Android the editor asks for its styles while the state is between its new text and its new blocks. */
    @Test
    fun `lines of a longer text do not wrap`() {
        val state = RichTextState()
        val source = TextLayoutSource(state, isEditor = true)
        val lines = listOf(TextRange(0, 4), TextRange(5, long.length))
        source.onCodeLinesLaidOut(long, lines, listOf(true, true))

        assertEquals(emptySet(), source.wrappedCodeLines("", lines))
        assertEquals(setOf(0), source.wrappedCodeLines("aaaa b", lines))
    }

    private var onLayout: (TextLayoutResult) -> Unit = {}

    private fun RichTextState.layout() = assertNotNull(textLayoutResult)

    private fun runEditorTest(code: String, block: DesktopComposeUiTest.(RichTextState) -> Unit) = runDesktopComposeUiTest {
        val state = RichTextState().apply { setMarkdown("```\n$code\n```") }
        setContent {
            Box(Modifier.width(narrow)) {
                BasicRichTextEditor(state, modifier = Modifier.testTag("editor"), onTextLayout = { onLayout(it) })
            }
        }
        waitForIdle()
        block(state)
    }

    private fun readOnlyLayout(markdown: String, width: Dp): TextLayoutResult {
        var layout: TextLayoutResult? = null
        runDesktopComposeUiTest {
            val state = RichTextState().apply { setMarkdown(markdown) }
            setContent { Box(Modifier.width(width)) { BasicRichText(state, Modifier.fillMaxWidth(), onTextLayout = { layout = it }) } }
            waitForIdle()
        }
        return assertNotNull(layout)
    }

    private fun TextLayoutResult.height(line: Int) = getLineBottom(line) - getLineTop(line)

    /** The rows of every paragraph that has more than one. */
    private fun TextLayoutResult.wrappedRows(): List<Int> =
        layoutInput.text.paragraphStyles.flatMap { paragraph ->
            val rows = getLineForOffset(paragraph.start)..getLineForOffset(maxOf(paragraph.start, paragraph.end - 1))
            if (rows.first == rows.last) emptyList() else rows.toList()
        }
}
