package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import com.mohamedrejeb.richeditor.ui.material3.TriggerSuggestions
import kotlin.test.Test
import kotlin.test.assertTrue

/** Suggestions were read once per query, so results loaded after the query opened never showed. */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class TriggerSuggestionsLoadingTest {

    @Test
    fun `results that arrive after the query opened are shown`() = runDesktopComposeUiTest {
        val state = RichTextState()
        state.registerTrigger(Trigger(id = "mention", char = '@', style = { SpanStyle() }))
        var results by mutableStateOf(emptyList<String>())
        setContent {
            Column {
                BasicRichTextEditor(state = state)
                TriggerSuggestions(
                    state = state,
                    triggerId = "mention",
                    suggestions = { results },
                    onSelect = { RichSpanStyle.Token(triggerId = "mention", id = it, label = "@$it") },
                    item = { Text(it) },
                )
            }
        }
        runOnIdle { state.onTextFieldValueChange(TextFieldValue("@mo", TextRange(3))) }
        waitForIdle()
        onNodeWithText("Mona").assertDoesNotExist()

        runOnIdle { results = listOf("Mona", "Moe") }
        waitForIdle()
        onNodeWithText("Mona").assertExists()

        runOnIdle { results = listOf("Moe") }
        waitForIdle()
        onNodeWithText("Mona").assertDoesNotExist()
        onNodeWithText("Moe").assertExists()
    }

    /** Types `@m`, runs [steps] and returns the text after Enter. */
    private fun textAfterEnter(
        suggestions: (String) -> List<String>,
        steps: ComposeUiTest.(RichTextState) -> Unit,
    ): String {
        val state = RichTextState()
        state.registerTrigger(Trigger(id = "mention", char = '@', style = { SpanStyle() }))
        val focusRequester = FocusRequester()
        runDesktopComposeUiTest {
            setContent {
                Column {
                    BasicRichTextEditor(state = state, modifier = Modifier.testTag("editor").focusRequester(focusRequester))
                    TriggerSuggestions(
                        state = state,
                        triggerId = "mention",
                        suggestions = suggestions,
                        onSelect = { RichSpanStyle.Token(triggerId = "mention", id = it, label = "@$it") },
                        item = { Text(it) },
                    )
                }
            }
            runOnIdle {
                focusRequester.requestFocus()
                state.onTextFieldValueChange(TextFieldValue("@m later", TextRange(2)))
            }
            waitForIdle()
            steps(state)
            waitForIdle()
            onNodeWithTag("editor").performKeyInput { pressKey(Key.Enter) }
            waitForIdle()
        }
        return state.annotatedString.text
    }

    @Test
    fun `Enter commits from the list on screen when only the query changed`() {
        var users by mutableStateOf(listOf("Mona", "Moe"))
        val text = textAfterEnter({ query -> users.filter { it.contains(query, ignoreCase = true) } }) { state ->
            runOnIdle { state.onTextFieldValueChange(TextFieldValue("@mo later", TextRange(3))) }
            waitForIdle()
            runOnIdle { users = listOf("Max", "Mona", "Moe") }
        }
        assertTrue(text.startsWith("@Mona "), text)
    }

    @Test
    fun `the highlight stays on its item when results arrive above it`() {
        var users by mutableStateOf(listOf("Mona", "Moe"))
        val text = textAfterEnter({ users }) {
            onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle()
            runOnIdle { users = listOf("Max", "Mona", "Moe") }
        }
        assertTrue(text.startsWith("@Moe "), text)
    }

    @Test
    fun `the arrow keys work after the results shrink`() {
        var users by mutableStateOf(listOf("Ma", "Mb", "Mc", "Md", "Me"))
        val text = textAfterEnter({ users }) {
            repeat(4) { onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) } }
            waitForIdle()
            runOnIdle { users = listOf("Ma", "Mb") }
            waitForIdle()
            onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
        }
        assertTrue(text.startsWith("@Mb "), text)
    }

    @Test
    fun `the highlight stays on its item when a state list changes in place`() {
        val users = mutableStateListOf("Mona", "Moe")
        val text = textAfterEnter({ users }) {
            onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle()
            runOnIdle { users.add(0, "Max") }
        }
        assertTrue(text.startsWith("@Moe "), text)
    }

    @Test
    fun `the highlighted row stays in view when results arrive above it`() {
        val users = mutableStateListOf<String>().apply { repeat(12) { add("User $it") } }
        val text = textAfterEnter({ users }) {
            repeat(9) {
                onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
                waitForIdle()
            }
            onNodeWithText("User 9").assertIsDisplayed()
            runOnIdle { users.add(0, "First") }
            waitForIdle()
            onNodeWithText("User 9").assertIsDisplayed()
        }
        assertTrue(text.startsWith("@User 9 "), text)
    }

    @Test
    fun `the highlight stays on its row when that item is updated`() {
        var users by mutableStateOf(listOf("Mona", "Moe"))
        val text = textAfterEnter({ users }) {
            onNodeWithTag("editor").performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle()
            runOnIdle { users = listOf("Mona", "Moe (online)") }
        }
        assertTrue(text.startsWith("@Moe (online) "), text)
    }

    @Test
    fun `a list the user scrolled stays there when more results arrive`() {
        val users = mutableStateListOf<String>().apply { repeat(12) { add("User $it") } }
        textAfterEnter({ users }) {
            onNodeWithText("User 11").performScrollTo()
            waitForIdle()
            runOnIdle { users.add("Last") }
            waitForIdle()
            onNodeWithText("User 11").assertIsDisplayed()
        }
    }
}
