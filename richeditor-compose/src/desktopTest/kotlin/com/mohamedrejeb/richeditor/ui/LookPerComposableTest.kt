@file:OptIn(ExperimentalRichTextApi::class, ExperimentalTestApi::class)

package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The look and the layout belong to each composable, and the state to none of them. */
class LookPerComposableTest {

    private val markdown = "1. one [link](https://example.com)\n2. two\n\n```\ncode\n```"

    private fun look(link: Color, indent: Int = 38) =
        RichTextStyle(links = TextLinkStyles(SpanStyle(color = link)), list = ListStyle(indent = indent.dp))

    private fun TextLayoutResult.colors() = layoutInput.text.spanStyles.map { it.item.color }

    @Test
    fun `texts and editors of one state each have their own look`() = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown(markdown)
        val layouts = mutableMapOf<String, TextLayoutResult>()
        setContent {
            Column {
                BasicRichText(state, style = TextStyle(fontSize = 12.sp), onTextLayout = { layouts["small"] = it }, richTextStyle = look(Color.Red))
                BasicRichText(state, style = TextStyle(fontSize = 40.sp), onTextLayout = { layouts["large"] = it }, richTextStyle = look(Color.Blue, 60))
                editor(state, look(Color.Green)) { layouts["editor"] = it }
            }
        }
        waitForIdle()

        fun assertLook(name: String, own: Color, others: List<Color>) {
            val colors = assertNotNull(layouts[name]).colors()
            assertTrue(own in colors, name)
            others.forEach { assertTrue(it !in colors, name) }
        }
        assertLook("small", Color.Red, listOf(Color.Blue, Color.Green))
        assertLook("large", Color.Blue, listOf(Color.Red, Color.Green))
        assertLook("editor", Color.Green, listOf(Color.Red, Color.Blue))
        // One text in all, and the marker of each is measured in its own size.
        assertEquals(38f, layouts.getValue("small").textStart(), 1.5f)
        assertEquals(60f, layouts.getValue("large").textStart(), 1.5f)
    }

    /** Where the text after "1. " begins: at the indent, because the markers are aligned to their end. */
    private fun TextLayoutResult.textStart() = getHorizontalPosition(3, usePrimaryDirection = true)

    @Test
    fun `the first layout is the final one`() = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown(markdown)
        val starts = mutableListOf<Float>()
        setContent { BasicRichText(state, onTextLayout = { starts += it.textStart() }) }
        waitForIdle()
        assertEquals(1, starts.size)
    }

    @Test
    fun `a new look changes what is drawn and nothing in the state`() = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown(markdown)
        var look by mutableStateOf(look(Color.Red))
        var layout: TextLayoutResult? = null
        setContent { editor(state, look) { layout = it } }
        waitForIdle()
        val revision = state.renderRevision
        val transformation = assertNotNull(state.textLayoutOwner).outputTransformation
        val markdownBefore = state.toMarkdown()

        look = look(Color.Blue)
        waitForIdle()

        assertTrue(Color.Blue in assertNotNull(layout).colors())
        assertTrue(Color.Red !in assertNotNull(layout).colors())
        assertEquals(revision, state.renderRevision)
        assertEquals(markdownBefore, state.toMarkdown())
        assertEquals(false, state.history.canUndo)
        // A new instance would restart the keyboard.
        assertTrue(transformation === assertNotNull(state.textLayoutOwner).outputTransformation)
    }

    /** The loop of #887: composables of one state corrected each other's marker widths forever. */
    @Test
    fun `composables of different text sizes come to rest`() = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown(markdown)
        var layouts = 0
        setContent {
            Column {
                listOf(10, 20, 45).forEach { size ->
                    BasicRichText(state, style = TextStyle(fontSize = size.sp), onTextLayout = { layouts++ })
                    editor(state, null, size) { layouts++ }
                }
            }
        }
        waitForIdle()
        layouts = 0
        mainClock.advanceTimeBy(2_000)
        waitForIdle()
        assertEquals(0, layouts)
    }

    @Test
    fun `an editor in a row with intrinsic height comes to rest`() = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown(markdown)
        var layouts = 0
        // Off, so a layout that never ends fails the test instead of hanging it.
        mainClock.autoAdvance = false
        setContent {
            androidx.compose.foundation.layout.Row(
                Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min),
            ) { editor(state, look(Color.Red)) { check(++layouts < 200) { "The editor measures itself forever" } } }
        }
        repeat(20) { mainClock.advanceTimeByFrame() }
        assertTrue(layouts in 1 until 200)
    }

    @Test
    fun `typing composes neither the parent nor another state's text`() = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown(markdown)
        val other = RichTextState().setMarkdown(markdown)
        var parent = 0
        var otherLayouts = 0
        var shared: TextLayoutResult? = null
        setContent {
            SideEffect { parent++ }
            Column {
                editor(state, look(Color.Red)) {}
                BasicRichText(state, onTextLayout = { shared = it })
                BasicRichText(other, onTextLayout = { otherLayouts++ })
            }
        }
        waitForIdle()
        parent = 0
        otherLayouts = 0
        onNodeWithTag("editor").performTextInput("typed")
        waitForIdle()
        assertTrue("typed" in assertNotNull(shared).layoutInput.text.text)
        assertEquals(0, parent)
        assertEquals(0, otherLayouts)
    }

    @Test
    fun `a text that is only shown leaves the state without a layout`() = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown(markdown)
        setContent { BasicRichText(state) }
        waitForIdle()
        assertNull(state.textLayoutResult)
    }

    @androidx.compose.runtime.Composable
    private fun editor(state: RichTextState, look: RichTextStyle?, size: Int = 16, onLayout: (TextLayoutResult) -> Unit) =
        BasicRichTextEditor(
            state = state,
            modifier = Modifier.testTag("editor"),
            enabled = true,
            readOnly = false,
            textStyle = TextStyle(fontSize = size.sp),
            onTextLayout = onLayout,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(),
            richTextStyle = look,
        )
}
