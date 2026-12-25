package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.EmbeddedBlocks
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import kotlinx.coroutines.awaitCancellation
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class EditorBlocksLayoutTest {

    private val table = "| a | b |\n|---|---|\n| one | two |"

    private fun stateOf(markdown: String) = RichTextState().apply {
        config.embeddedBlocks = EmbeddedBlocks(tables = true, codeLanguages = setOf("box"))
        setMarkdown(markdown)
    }

    private fun RichTextState.lineOf(text: String): ClosedFloatingPointRange<Float> {
        val layout = textLayoutResult!!
        val line = layout.getLineForOffset(annotatedString.text.indexOf(text))
        return layout.getLineTop(line)..layout.getLineBottom(line)
    }

    private fun ComposeUiTest.assertNear(expected: Dp, actual: Dp, message: String = "") =
        assertTrue(abs((expected - actual).value) <= 1.5f, "$message expected $expected, was $actual")

    @Test
    fun aBlockIsBetweenTheLinesAroundIt() = runComposeUiTest {
        val state = stateOf("Above\n\n```box\n100\n```\n\nBelow")
        setContent {
            BasicRichTextEditor(
                state = state,
                blocks = { codeBlock("box") { block, _ -> Box(Modifier.testTag("block").size(80.dp, block.code.toInt().dp)) } },
                modifier = Modifier.testTag("editor").width(300.dp),
            )
        }
        val bounds = onNodeWithTag("block", useUnmergedTree = true).getBoundsInRoot()
        val above = with(density) { state.lineOf("Above").endInclusive.toDp() }
        val below = with(density) { state.lineOf("Below").start.toDp() }
        assertEquals(100f, (bounds.bottom - bounds.top).value, 1f)
        assertNear(6.dp, bounds.top - above, "above")
        assertNear(6.dp, below - bounds.bottom, "below")
    }

    @Test
    fun theLineFollowsTheSizeOfTheBlock() = runComposeUiTest {
        val state = stateOf("Above\n\n```box\nx\n```\n\nBelow")
        var height by mutableStateOf(40.dp)
        setContent {
            BasicRichTextEditor(
                state = state,
                blocks = { codeBlock { _, _ -> Box(Modifier.testTag("block").size(80.dp, height)) } },
                modifier = Modifier.width(300.dp),
            )
        }
        for (newHeight in listOf(200.dp, 30.dp)) {
            height = newHeight
            waitForIdle()
            val block = onNodeWithTag("block", useUnmergedTree = true).getBoundsInRoot()
            assertNear(newHeight, block.bottom - block.top)
            assertNear(6.dp, with(density) { state.lineOf("Below").start.toDp() } - block.bottom)
        }
    }

    @Test
    fun aRightToLeftEditorPutsTheBlockOnTheRight() = runComposeUiTest {
        val state = stateOf("مرحبا\n\n```box\nx\n```\n\nمرحبا")
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                BasicRichTextEditor(
                    state = state,
                    blocks = { codeBlock { _, _ -> Box(Modifier.testTag("block").size(80.dp)) } },
                    modifier = Modifier.testTag("editor").width(300.dp),
                )
            }
        }
        val editor = onNodeWithTag("editor").getBoundsInRoot()
        assertNear(3.dp, editor.right - onNodeWithTag("block", useUnmergedTree = true).getBoundsInRoot().right)
    }

    @Test
    fun aTapSelectsTheBlockAndBackspaceRemovesIt() = runComposeUiTest {
        val state = stateOf("Above\n\n```box\nx\n```\n\nBelow")
        var isSelected = false
        setContent {
            BasicRichTextEditor(
                state = state,
                blocks = {
                    codeBlock { _, _ ->
                        isSelected = this.isSelected
                        Box(Modifier.testTag("block").size(80.dp))
                    }
                },
                modifier = Modifier.testTag("editor").width(300.dp),
            )
        }
        onNodeWithTag("block", useUnmergedTree = true).performTouchInput { click() }
        waitForIdle()
        assertEquals(TextRange(6, 7), state.selection)
        assertTrue(isSelected)
        onNodeWithTag("editor").performKeyInput { pressKey(Key.Backspace) }
        waitForIdle()
        assertEquals("Above  Below", state.annotatedString.text)
        onAllNodesWithTag("block", useUnmergedTree = true).assertCountEquals(0)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun aComposedWordBesideABlockStaysWhole() {
        for ((position, expected) in listOf(7 to "Above \uFFFC に Below", 6 to "Above に \uFFFC Below")) runComposeUiTest {
            val state = stateOf("Above\n\n```box\nx\n```\n\nBelow")
            var request: PlatformTextInputMethodRequest? = null
            setContent {
                InterceptPlatformTextInput({ newRequest, _ -> request = newRequest; awaitCancellation() }) {
                    BasicRichTextEditor(
                        state = state,
                        blocks = { codeBlock { _, _ -> Box(Modifier.testTag("block").size(80.dp)) } },
                        modifier = Modifier.testTag("editor").width(300.dp),
                    )
                }
            }
            onNodeWithTag("editor").performClick()
            state.selection = TextRange(position)
            waitForIdle()
            for (composed in listOf("n", "ni", "に")) {
                runOnIdle { request!!.editText { setComposingText(composed, 1) } }
                waitForIdle()
                assertEquals(1, state.annotatedString.text.split(composed).size - 1, "$composed at $position")
                assertTrue(composed in state.toMarkdown() && composed in state.toHtml(), "$composed at $position")
                assertTrue(state.toRichTextDocument().blocks.any { it.text == composed }, "$composed at $position")
                val line = state.lineOf("\uFFFC")
                assertTrue(with(density) { (line.endInclusive - line.start).toDp() } >= 80.dp, "$composed at $position")
            }
            runOnIdle { request!!.editText { finishComposingText() } }
            waitForIdle()
            assertEquals(expected, state.annotatedString.text)
        }
    }

    @Test
    fun anEditorInARowOfATableSettles() = runComposeUiTest {
        val state = stateOf(table)
        var layouts = 0
        setContent {
            BasicRichTextEditor(
                state = state,
                blocks = {
                    table { _, _ ->
                        Row(Modifier.height(IntrinsicSize.Min)) {
                            BasicRichTextEditor(remember { RichTextState() }, onTextLayout = { layouts++ })
                        }
                    }
                },
                modifier = Modifier.width(300.dp),
            )
        }
        waitForIdle()
        assertTrue(layouts < 20, "$layouts layouts")
    }

    @Test
    fun typingBesideABlockGoesToItsOwnLine() = runComposeUiTest {
        val state = stateOf("Above\n\n```box\nx\n```\n\nBelow")
        setContent {
            BasicRichTextEditor(state = state, modifier = Modifier.testTag("editor").width(300.dp))
        }
        onNodeWithTag("editor").performClick()
        for ((position, expected) in listOf(7 to "Above \uFFFC hi Below", 6 to "Above hi \uFFFC hi Below")) {
            state.selection = TextRange(position)
            waitForIdle()
            onNodeWithTag("editor").performTextInput("hi")
            waitForIdle()
            assertEquals(expected, state.annotatedString.text)
        }
    }

    @Test
    fun aFieldInABlockGetsItsOwnKeys() = runComposeUiTest {
        val state = stateOf("Above\n\n```box\nx\n```\n\nBelow")
        setContent {
            BasicRichTextEditor(
                state = state,
                blocks = {
                    codeBlock { _, onCodeChange ->
                        val field = rememberTextFieldState()
                        BasicTextField(field, Modifier.testTag("field").width(80.dp), onKeyboardAction = { onCodeChange(field.text.toString()) })
                    }
                },
                modifier = Modifier.testTag("editor").width(300.dp),
            )
        }
        onNodeWithTag("field", useUnmergedTree = true).performClick()
        onNodeWithTag("field", useUnmergedTree = true).performTextInput("typed")
        onNodeWithTag("field", useUnmergedTree = true).performKeyInput {
            repeat(8) { pressKey(Key.Backspace) }
            pressKey(Key.Enter)
        }
        waitForIdle()
        assertEquals("Above \uFFFC Below", state.annotatedString.text)
    }

    @Test
    fun aBlockKeepsItsStateWhenItsContentAndTheTextAboveChange() = runComposeUiTest {
        val state = stateOf("Above\n\n```box\n0\n```\n\nBelow")
        var created = 0
        setContent {
            BasicRichTextEditor(
                state = state,
                blocks = {
                    codeBlock { block, onCodeChange ->
                        remember { created++ }
                        Box(Modifier.testTag("block").size(40.dp)) {
                            BasicText("change ${block.code}", Modifier.clickable { onCodeChange((block.code.toInt() + 1).toString()) })
                        }
                    }
                },
                modifier = Modifier.testTag("editor").width(300.dp),
            )
        }
        repeat(3) { onNodeWithText("change $it").performClick() }
        state.insertMarkdown("more\n\ntext\n\n", 0)
        waitForIdle()
        assertTrue("```box\n3\n```" in state.toMarkdown())
        assertEquals(1, created)
    }

    @Test
    fun aReadOnlyEditorDoesNotChangeItsBlocks() = runComposeUiTest {
        val state = stateOf("- [ ] task\n\n```box\n0\n```")
        var canCheck = true
        setContent {
            BasicRichTextEditor(
                state = state,
                readOnly = true,
                blocks = {
                    codeBlock { block, onCodeChange ->
                        BasicText(
                            "code ${block.code} $isEditable",
                            Modifier.clickable {
                                onCodeChange("1")
                                remove()
                            },
                        )
                    }
                    taskCheckbox { _, onCheckedChange -> canCheck = onCheckedChange != null }
                },
            )
        }
        onNodeWithText("code 0 false").performClick()
        waitForIdle()
        onNodeWithText("code 0 false").assertExists()
        assertEquals(false, canCheck)
    }

    @Test
    fun ownCheckboxesAndDividers() = runComposeUiTest {
        val state = stateOf("- [ ] task\n- [x] done\n\n---\n\nend")
        setContent {
            BasicRichTextEditor(
                state = state,
                blocks = {
                    taskCheckbox { checked, onCheckedChange ->
                        Box(Modifier.size(14.dp).testTag("box $checked").clickable { onCheckedChange?.invoke(!checked) })
                    }
                    divider { Box(Modifier.testTag("divider").fillMaxWidth().height(20.dp)) }
                },
                modifier = Modifier.testTag("editor").width(300.dp),
            )
        }
        waitForIdle()
        val divider = onNodeWithTag("divider", useUnmergedTree = true).getBoundsInRoot()
        assertNear(20.dp, divider.bottom - divider.top)
        assertTrue(divider.right - divider.left > 280.dp)

        val box = onNodeWithTag("box false").getBoundsInRoot()
        val line = state.lineOf("task")
        val middle = with(density) { ((line.start + line.endInclusive) / 2).toDp() }
        assertNear(middle, (box.top + box.bottom) / 2)
        onNodeWithTag("box false").performClick()
        waitForIdle()
        onAllNodesWithTag("box true").assertCountEquals(2)
        assertEquals("- [x] task\n- [x] done", state.toMarkdown().substringBefore("\n\n"))
    }

    @Test
    fun aTableIsEditedInTheDialog() = runComposeUiTest {
        val state = stateOf("Above\n\n$table\n\nBelow")
        setContent { MaterialTheme { RichTextEditor(state = state) } }
        onNodeWithText("one").performClick()
        onNodeWithContentDescription("Row 2, column 1").performTextReplacement("1")
        onNodeWithText("Add row").performClick()
        onNodeWithContentDescription("Row 3, column 2").performTextInput("new")
        onNodeWithText("Save").performClick()
        waitForIdle()
        assertTrue("| a | b |\n| --- | --- |\n| 1 | two |\n|  | new |" in state.toMarkdown(), state.toMarkdown())
        state.history.undo()
        assertTrue("| one | two |" in state.toMarkdown())
    }

    @Test
    fun twoEditorsAndATextOnOneStateSettle() = runComposeUiTest {
        val state = stateOf("- [ ] a\n\n$table\n\n> $table\n\nBelow".replace("> $table", table.lines().joinToString("\n") { "> $it" }))
        setContent {
            Column {
                BasicRichTextEditor(state, blocks = { taskCheckbox { _, _ -> Box(Modifier.size(9.dp)) } }, modifier = Modifier.width(150.dp))
                BasicRichTextEditor(state, modifier = Modifier.width(300.dp))
                BasicRichText(state, Modifier.width(200.dp))
            }
        }
        waitForIdle()
        state.insertMarkdown("text\n\n", 0)
        waitForIdle()
        assertEquals(6, onAllNodesWithTextCount("one"))
    }

    @Test
    fun blocksScrollWithTheText() = runComposeUiTest {
        val state = stateOf(List(10) { "Line $it" }.joinToString("\n\n") + "\n\n```box\nx\n```\n\n" + List(10) { "End $it" }.joinToString("\n\n"))
        setContent {
            BasicRichTextEditor(
                state = state,
                blocks = { codeBlock { _, _ -> Box(Modifier.testTag("block").size(50.dp)) } },
                modifier = Modifier.testTag("editor").size(300.dp, 100.dp),
            )
        }
        waitForIdle()
        val before = onNodeWithTag("block", useUnmergedTree = true).getUnclipped().first
        runOnIdle { state.scrollState.dispatchRawDelta(60f) }
        waitForIdle()
        val after = onNodeWithTag("block", useUnmergedTree = true).getUnclipped().first
        assertEquals(60f, before - after, 1f)
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.getUnclipped(): Pair<Float, Float> =
        fetchSemanticsNode().let { it.positionInRoot.y to it.size.height.toFloat() }

    private fun ComposeUiTest.onAllNodesWithTextCount(text: String): Int =
        onAllNodes(androidx.compose.ui.test.hasText(text, substring = false), useUnmergedTree = true).fetchSemanticsNodes().size
}
