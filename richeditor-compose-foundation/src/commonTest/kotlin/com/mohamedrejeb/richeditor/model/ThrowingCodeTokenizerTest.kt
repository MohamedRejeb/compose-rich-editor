package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.highlight.CodeTokenizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The tokenizer runs in the middle of a rebuild, so its exception left the state half updated. */
@OptIn(ExperimentalRichTextApi::class)
class ThrowingCodeTokenizerTest {

    private val throwing = CodeTokenizer { _, _ -> throw IllegalStateException("cannot read this code") }

    private fun assertSettled(state: RichTextState) {
        assertEquals(state.annotatedString.text, state.textFieldState.text.toString())
        assertEquals(state.richParagraphList.size, state.annotatedString.paragraphStyles.size)
    }

    @Test
    fun `loading code keeps the content and the state in step`() {
        val state = RichTextState()
        state.config.codeBlockTokenizer = throwing

        state.setMarkdown("before\n\n```kotlin\nval a = 1\n```")

        assertSettled(state)
        assertTrue(state.annotatedString.text.contains("val a = 1"))
        assertEquals("val a = 1", state.renderedCodeBlocks.single().code)
    }

    @Test
    fun `typing in code goes on and can be undone`() {
        val state = RichTextState()
        state.config.codeBlockTokenizer = throwing
        state.setMarkdown("```kotlin\nval a = 1\n```")
        val text = state.annotatedString.text

        state.onTextFieldValueChange(TextFieldValue("${text}2", TextRange(text.length + 1)))
        assertSettled(state)
        assertEquals("val a = 12", state.renderedCodeBlocks.single().code)
        assertEquals(TextRange(text.length + 1), state.selection)

        assertTrue(state.history.undo())
        assertSettled(state)
        assertEquals("val a = 1", state.renderedCodeBlocks.single().code)
    }

    @Test
    fun `the library colours the block the tokenizer failed on`() {
        val expected = RichTextState().setMarkdown("```kotlin\nval a = 1\n```").renderedCodeBlocks.single().styles
        assertTrue(expected.isNotEmpty())

        val state = RichTextState()
        state.config.codeBlockTokenizer = throwing
        state.setMarkdown("```kotlin\nval a = 1\n```")

        assertEquals(expected, state.renderedCodeBlocks.single().styles)
    }

    @Test
    fun `a tokenizer that failed on a block is not asked about the same code again`() {
        var calls = 0
        val state = RichTextState()
        state.config.codeBlockTokenizer = CodeTokenizer { _, _ -> calls++; error("no") }
        state.setMarkdown("text\n\n```kotlin\nval a = 1\n```")
        val before = calls

        state.addTextAtIndex(0, "more ")

        assertEquals(before, calls)
    }
}
