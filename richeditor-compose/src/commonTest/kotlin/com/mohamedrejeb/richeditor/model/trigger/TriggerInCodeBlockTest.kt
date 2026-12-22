package com.mohamedrejeb.richeditor.model.trigger

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** `@Composable` in a code block is code, not a mention. */
@OptIn(ExperimentalRichTextApi::class)
class TriggerInCodeBlockTest {

    private fun stateOf(markdown: String): RichTextState = RichTextState().apply {
        registerTrigger(Trigger(id = "mention", char = '@', style = { SpanStyle() }))
        setMarkdown(markdown)
    }

    private fun RichTextState.type(text: String, at: Int = selection.min) {
        selection = TextRange(at)
        text.forEach { char ->
            val current = annotatedString.text
            val caret = selection.min
            onTextFieldValueChange(
                TextFieldValue(current.substring(0, caret) + char + current.substring(caret), TextRange(caret + 1))
            )
        }
    }

    @Test
    fun `a trigger does not open in a code block`() {
        val state = stateOf("```kotlin\nval a = 1\n```")
        state.type(" @Comp", at = state.annotatedString.text.length)
        assertNull(state.activeTriggerQuery)
    }

    @Test
    fun `a trigger does not open at the start of a code line`() {
        val state = stateOf("text\n\n```kotlin\nfun a() {}\n```")
        state.type("@", at = state.annotatedString.text.indexOf("fun"))
        assertNull(state.activeTriggerQuery)
        state.type("Composable")
        assertNull(state.activeTriggerQuery)
    }

    @Test
    fun `moving the caret after a trigger character in code does not open it`() {
        val state = stateOf("```kotlin\n@Composable\n```")
        state.selection = TextRange(state.annotatedString.text.indexOf("@Comp") + 5)
        assertNull(state.activeTriggerQuery)
    }

    @Test
    fun `a trigger does not open at the end of a link in code`() {
        val state = stateOf("```kotlin\n@Composable\n```")
        val start = state.annotatedString.text.indexOf('@')
        val end = start + "@Composable".length
        state.addLinkToTextRange("https://example.com", TextRange(start, end))
        state.selection = TextRange(start)
        state.selection = TextRange(end)
        assertNull(state.activeTriggerQuery)
    }

    @Test
    fun `a trigger still opens in the text around a code block`() {
        val state = stateOf("before\n\n```kotlin\nval a = 1\n```\n\nafter")
        state.type("@mo", at = 0)
        assertEquals("mo", assertNotNull(state.activeTriggerQuery).query)

        state.type(" @re", at = state.annotatedString.text.length)
        assertEquals("re", assertNotNull(state.activeTriggerQuery).query)
    }
}
