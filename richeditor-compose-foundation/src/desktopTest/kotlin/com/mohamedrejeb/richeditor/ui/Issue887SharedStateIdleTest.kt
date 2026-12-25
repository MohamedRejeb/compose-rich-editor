package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableStartTextWidth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

/** Editors on one state invalidated each other's layout, so the app drew every frame (#887). */
@OptIn(ExperimentalRichTextApi::class)
class Issue887SharedStateIdleTest {

    private fun assertBecomesIdle(
        change: () -> Unit = {},
        // A focused editor asks for frames to blink its cursor.
        settles: Boolean = true,
        // Runs while the content is still shown: closing it hands the layout over.
        after: () -> Unit = {},
        content: @Composable (onLayout: () -> Unit) -> Unit,
    ) {
        var layouts = 0
        val scene = ImageComposeScene(width = 800, height = 600) {
            // Without the limit a tree that never settles inside one frame hangs the test.
            content { check(++layouts < 1_000) { "$layouts text layouts and still not idle" } }
        }
        try {
            var nanos = 0L
            fun render(frames: Int) = repeat(frames) {
                scene.render(nanos).close()
                nanos += 16_666_667L
            }
            fun assertIdle() {
                render(20)
                val settled = layouts
                render(20)
                assertEquals(settled, layouts, "text layouts after the editors settled")
                if (settles) assertFalse(scene.hasInvalidations(), "asks for another frame")
            }
            assertIdle()
            change()
            assertIdle()
            after()
        } finally {
            scene.close()
        }
    }

    private fun RichTextState.type(text: String) {
        val current = annotatedString.text
        onTextFieldValueChange(TextFieldValue(current + text, TextRange(current.length + text.length)))
    }

    @Test
    fun `two editors on one state become idle`() {
        val state = RichTextState().setMarkdown("Hi there")
        assertBecomesIdle(change = { state.type(" again") }) { onLayout ->
            Column {
                BasicRichTextEditor(state = state, onTextLayout = { onLayout() })
                BasicRichTextEditor(state = state, onTextLayout = { onLayout() })
            }
        }
    }

    @Test
    fun `two editors of different widths become idle while a trigger is open`() {
        val state = RichTextState()
        state.registerTrigger(Trigger(id = "mention", char = '@', style = { SpanStyle() }))
        state.setMarkdown("A text that is long enough to wrap in the narrow one")
        assertBecomesIdle(
            change = {
                state.type(" @mo")
                assertNotNull(state.activeTriggerQuery)
            },
        ) { onLayout ->
            Column {
                BasicRichTextEditor(state = state, modifier = Modifier.width(600.dp), onTextLayout = { onLayout() })
                BasicRichTextEditor(state = state, modifier = Modifier.width(120.dp), onTextLayout = { onLayout() })
            }
        }
    }

    @Test
    fun `two editors of different text sizes become idle on a list`() {
        val state = RichTextState().setMarkdown("1. one\n2. two\n\n- three")
        assertBecomesIdle(change = { state.type(" more") }) { onLayout ->
            Column {
                BasicRichTextEditor(state = state, textStyle = TextStyle(fontSize = 14.sp), onTextLayout = { onLayout() })
                BasicRichTextEditor(state = state, textStyle = TextStyle(fontSize = 28.sp), onTextLayout = { onLayout() })
            }
        }
    }

    @Test
    fun `an editor and a rich text of different text sizes become idle on a list`() {
        val state = RichTextState().setMarkdown("1. one\n2. two\n\n- three")
        assertBecomesIdle(change = { state.type(" more") }) { onLayout ->
            Column {
                BasicRichTextEditor(state = state, textStyle = TextStyle(fontSize = 14.sp), onTextLayout = { onLayout() })
                BasicRichText(state = state, style = TextStyle(fontSize = 28.sp), onTextLayout = { onLayout() })
            }
        }
    }

    private fun RichTextState.markerWidths() =
        richParagraphList.mapNotNull { (it.type as? ConfigurableStartTextWidth)?.startTextWidth }

    /** The widths [content] ends with, next to those of an editor of [fontSize] alone on the same text. */
    private fun assertWidthsOfEditorAlone(
        fontSize: TextUnit,
        state: RichTextState,
        change: () -> Unit,
        content: @Composable (onLayout: () -> Unit) -> Unit,
    ) {
        assertBecomesIdle(change, content = content)

        val alone = RichTextState().setMarkdown(state.toMarkdown())
        assertBecomesIdle { onLayout ->
            BasicRichTextEditor(state = alone, textStyle = TextStyle(fontSize = fontSize), onTextLayout = { onLayout() })
        }
        assertEquals(alone.annotatedString.text, state.annotatedString.text)
        alone.markerWidths().zip(state.markerWidths()).forEachIndexed { index, (expected, actual) ->
            assertEquals(expected.value, actual.value, 0.05f, "marker $index")
        }
    }

    @Test
    fun `the composable that stays takes over the marker widths`() {
        val state = RichTextState().setMarkdown("1. one\n2. two\n\n- three")
        var showsFirst by mutableStateOf(true)
        assertWidthsOfEditorAlone(14.sp, state, change = { showsFirst = false }) { onLayout ->
            Column {
                if (showsFirst)
                    BasicRichText(state = state, modifier = Modifier.fillMaxWidth(), style = TextStyle(fontSize = 28.sp), onTextLayout = { onLayout() })
                BasicRichText(state = state, modifier = Modifier.fillMaxWidth(), style = TextStyle(fontSize = 14.sp), onTextLayout = { onLayout() })
            }
        }
    }

    private val nineItems = (1..9).joinToString("\n") { "$it. item" }

    @Test
    fun `an editor measures the markers a preview before it cuts off`() {
        val state = RichTextState().setMarkdown(nineItems)
        assertWidthsOfEditorAlone(16.sp, state, change = { state.type("\n"); state.type("ten") }) { onLayout ->
            Column {
                BasicRichText(state = state, modifier = Modifier.fillMaxWidth(), style = TextStyle(fontSize = 16.sp), maxLines = 2, onTextLayout = { onLayout() })
                BasicRichTextEditor(state = state, textStyle = TextStyle(fontSize = 16.sp), onTextLayout = { onLayout() })
            }
        }
    }

    @Test
    fun `an editor measures the markers when a rich text before it scrolls its code`() {
        val state = RichTextState().setMarkdown("```\nval a = 1\n```\n\n$nineItems")
        assertWidthsOfEditorAlone(16.sp, state, change = { state.type("\n"); state.type("ten") }) { onLayout ->
            Column {
                BasicRichText(
                    state = state,
                    style = TextStyle(fontSize = 16.sp),
                    codeBlockOverflow = CodeBlockOverflow.Scroll,
                    onTextLayout = { onLayout() },
                )
                BasicRichTextEditor(state = state, textStyle = TextStyle(fontSize = 16.sp), onTextLayout = { onLayout() })
            }
        }
    }

    private fun RichTextState.layoutWidth() = textLayoutResult?.layoutInput?.constraints?.maxWidth

    @Test
    fun `an editor keeps its own layout next to a rich text`() {
        val state = RichTextState().setMarkdown("A text that is long enough to wrap in the narrow one")
        var showsPreview by mutableStateOf(false)
        assertBecomesIdle(
            change = { showsPreview = true },
            after = { assertEquals(600, state.layoutWidth()) },
        ) { onLayout ->
            Column {
                BasicRichTextEditor(state = state, modifier = Modifier.width(600.dp), onTextLayout = { onLayout() })
                if (showsPreview)
                    BasicRichText(state = state, modifier = Modifier.width(120.dp), onTextLayout = { onLayout() })
            }
        }
    }

    @Test
    fun `the editor that stays takes over the layout`() {
        val state = RichTextState().setMarkdown("A text that is long enough to wrap in the narrow one")
        var showsFirst by mutableStateOf(true)
        assertBecomesIdle(
            change = { assertEquals(600, state.layoutWidth()); showsFirst = false },
            after = { assertEquals(120, state.layoutWidth()) },
        ) { onLayout ->
            Column {
                if (showsFirst)
                    BasicRichTextEditor(state = state, modifier = Modifier.width(600.dp), onTextLayout = { onLayout() })
                BasicRichTextEditor(state = state, modifier = Modifier.width(120.dp), onTextLayout = { onLayout() })
            }
        }
    }

    @Test
    fun `the focused editor sets the layout`() {
        val state = RichTextState().setMarkdown("A text that is long enough to wrap in the narrow one")
        val first = FocusRequester()
        val second = FocusRequester()
        assertBecomesIdle(
            change = {
                first.requestFocus()
                assertEquals(600, state.layoutWidth())
                second.requestFocus()
                assertEquals(120, state.layoutWidth())
                first.requestFocus()
                state.type(" and more")
            },
            settles = false,
            after = { assertEquals(600, state.layoutWidth()) },
        ) { onLayout ->
            Column {
                BasicRichTextEditor(
                    state = state,
                    modifier = Modifier.width(600.dp).focusRequester(first),
                    onTextLayout = { onLayout() },
                )
                BasicRichTextEditor(
                    state = state,
                    modifier = Modifier.width(120.dp).focusRequester(second),
                    onTextLayout = { onLayout() },
                )
            }
        }
    }

    /** Taps the link in a rich text shown below [other] on the same state. */
    @OptIn(ExperimentalTestApi::class)
    private fun assertLinkOpensNextTo(other: @Composable (RichTextState) -> Unit) = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown("Some first words that wrap\n\nsecond\n\nthird\n\nThe [link](https://example.com)")
        val opened = mutableListOf<String>()
        var layout: TextLayoutResult? = null
        setContent {
            CompositionLocalProvider(
                LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) { opened += uri }
                },
            ) {
                Column {
                    other(state)
                    BasicRichText(state = state, modifier = Modifier.width(400.dp).testTag("text"), onTextLayout = { layout = it })
                }
            }
        }
        val link = state.annotatedString.text.indexOf("link") + 1
        onNodeWithTag("text").performTouchInput { click(checkNotNull(layout).getBoundingBox(link).center) }
        waitForIdle()
        assertEquals(listOf("https://example.com"), opened)
    }

    @Test
    fun `a link opens in a rich text below one that cuts it off`() =
        assertLinkOpensNextTo { BasicRichText(state = it, maxLines = 2) }

    @Test
    fun `a link opens in a rich text below a narrow editor`() =
        assertLinkOpensNextTo { BasicRichTextEditor(state = it, modifier = Modifier.width(80.dp)) }

    @Test
    fun `a style switched on stays when another composable leaves`() {
        val state = RichTextState().setMarkdown("1. one\n2. two")
        var showsFirst by mutableStateOf(true)
        assertBecomesIdle(
            change = {
                state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
                showsFirst = false
            },
        ) { onLayout ->
            Column {
                if (showsFirst)
                    BasicRichText(state = state, modifier = Modifier.fillMaxWidth(), style = TextStyle(fontSize = 28.sp), onTextLayout = { onLayout() })
                BasicRichTextEditor(state = state, textStyle = TextStyle(fontSize = 16.sp), onTextLayout = { onLayout() })
            }
        }
        assertEquals(FontWeight.Bold, state.currentSpanStyle.fontWeight)
    }

    @Test
    fun `a focused editor that is given another state sets its layout`() {
        val state = RichTextState().setMarkdown("A text that is long enough to wrap in the narrow one")
        var shown by mutableStateOf(RichTextState())
        val second = FocusRequester()
        assertBecomesIdle(
            change = { second.requestFocus(); shown = state },
            settles = false,
            after = { assertEquals(120, state.layoutWidth()) },
        ) { onLayout ->
            Column {
                BasicRichTextEditor(state = state, modifier = Modifier.width(600.dp), onTextLayout = { onLayout() })
                BasicRichTextEditor(
                    state = shown,
                    modifier = Modifier.width(120.dp).focusRequester(second),
                    onTextLayout = { onLayout() },
                )
            }
        }
    }
}
