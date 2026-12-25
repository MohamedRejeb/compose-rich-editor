package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.highlight.CodeBlockColors
import com.mohamedrejeb.richeditor.highlight.CodeToken
import com.mohamedrejeb.richeditor.highlight.CodeTokenKind
import com.mohamedrejeb.richeditor.highlight.CodeTokenizer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * What an app can change about code blocks: the style of plain code, the kinds of token and
 * their styles, and the tokenizer itself.
 */
@OptIn(ExperimentalRichTextApi::class)
class CodeBlockCustomizationTest {

    private val type = CodeTokenKind("Type")
    private val typeStyle = SpanStyle(color = Color.Cyan)
    private val colors = CodeBlockColors.Default.copy(other = mapOf(type to typeStyle))

    private fun stateOf(markdown: String, tokenizer: CodeTokenizer? = null) = RichTextState().apply {
        config.codeBlockColors = colors
        config.codeBlockTokenizer = tokenizer
        setMarkdown(markdown)
    }

    private fun RichTextState.styles() = renderedCodeBlocks.single().styles

    private fun RichTextState.styleAt(offset: Int): SpanStyle =
        annotatedString.spanStyles
            .filter { it.start <= offset && offset < it.end }
            .fold(SpanStyle()) { style, range -> style.merge(range.item) }

    @Test
    fun `the code text style sets the size and colour of plain code and keeps it monospace`() {
        val state = RichTextState().apply {
            config.codeBlockTextStyle = SpanStyle(fontSize = 13.sp, color = Color.Magenta)
            setMarkdown("p\n\n```\ncode\n```")
        }

        assertEquals("p code", state.annotatedString.text)
        val code = state.styleAt(2)
        assertEquals(13.sp, code.fontSize)
        assertEquals(Color.Magenta, code.color)
        assertEquals(FontFamily.Monospace, code.fontFamily)
        assertNotEquals(13.sp, state.styleAt(0).fontSize)
    }

    @Test
    fun `a tokenizer colours a language the library does not know`() {
        val state = stateOf("```mermaid\ngraph TD\n```") { _, language ->
            if (language == "mermaid") listOf(CodeToken(0, 5, type)) else null
        }

        assertEquals(listOf(AnnotatedString.Range(typeStyle, 0, 5)), state.styles())
    }

    @Test
    fun `a tokenizer is given the code with its line ends and the language as written`() {
        val seen = mutableListOf<Pair<String, String?>>()
        stateOf("```Mermaid\na\nb\n```") { code, language ->
            seen += code to language
            null
        }.styles()

        assertEquals("a\nb" to "Mermaid", seen.last())
    }

    @Test
    fun `a block the tokenizer returns null for is left to the library`() {
        val state = stateOf("```kotlin\nval a\n```") { _, _ -> null }

        assertEquals(listOf(AnnotatedString.Range(colors.keyword, 0, 3)), state.styles())
    }

    @Test
    fun `a tokenizer replaces the library for a language it knows`() {
        val state = stateOf("```kotlin\nval a\n```") { _, _ -> listOf(CodeToken(4, 5, type)) }

        assertEquals(listOf(AnnotatedString.Range(typeStyle, 4, 5)), state.styles())
    }

    @Test
    fun `tokens that do not lie inside the code are ignored`() {
        val state = stateOf("```x\nabc\n```") { _, _ ->
            listOf(CodeToken(-1, 2, type), CodeToken(2, 1, type), CodeToken(1, 1, type), CodeToken(0, 99, type), CodeToken(0, 3, type))
        }

        assertEquals(listOf(AnnotatedString.Range(typeStyle, 0, 3)), state.styles())
    }

    @Test
    fun `setting and clearing the tokenizer recolours the blocks already loaded`() {
        val state = stateOf("```kotlin\nval a\n```")
        assertEquals(listOf(AnnotatedString.Range(colors.keyword, 0, 3)), state.styles())

        state.config.codeBlockTokenizer = CodeTokenizer { _, _ -> listOf(CodeToken(4, 5, type)) }
        assertEquals(listOf(AnnotatedString.Range(typeStyle, 4, 5)), state.styles())

        state.config.codeBlockTokenizer = null
        assertEquals(listOf(AnnotatedString.Range(colors.keyword, 0, 3)), state.styles())
    }

    @Test
    fun `a kind with no style is drawn as plain code`() {
        assertEquals(SpanStyle(), colors.styleOf(CodeTokenKind("Unknown")))
        assertEquals(typeStyle, colors.styleOf(CodeTokenKind("Type")))
    }

    @Test
    fun `copy changes one style and keeps the rest`() {
        val changed = CodeBlockColors.Default.copy(keyword = SpanStyle(color = Color.Red))

        assertEquals(SpanStyle(color = Color.Red), changed.keyword)
        assertEquals(CodeBlockColors.Default.string, changed.string)
        assertEquals(CodeBlockColors.Default, changed.copy(keyword = CodeBlockColors.Default.keyword))
        assertNotEquals(CodeBlockColors.Default, colors)
    }
}
