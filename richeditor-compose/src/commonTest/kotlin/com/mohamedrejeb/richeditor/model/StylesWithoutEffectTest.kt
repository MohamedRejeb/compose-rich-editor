package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** A layout looks at every style once for each paragraph, so styles that do nothing make long documents slow. */
@OptIn(ExperimentalRichTextApi::class)
class StylesWithoutEffectTest {

    @Test
    fun plainTextHasNoStyles() {
        val state = RichTextState().setMarkdown("One\n\nTwo\n\nThree")
        assertEquals(emptyList(), state.annotatedString.spanStyles)
    }

    @Test
    fun stylesWithoutEffectAreLeftOut() {
        val state = RichTextState().setMarkdown("# Title\n\nSome **bold** text\n\n- item\n\n1. first\n\n> quoted")
        assertTrue(state.annotatedString.spanStyles.isNotEmpty())
        assertTrue(state.annotatedString.spanStyles.none { it.item == SpanStyle() })
    }

    @Test
    fun anEmptyLineKeepsItsNestedStyles() {
        for (end in listOf("", "<p>Below</p>")) {
            val state = RichTextState().setHtml("<p>Hello</p><p><strong><em><br></em></strong></p>$end")
            state.selection = TextRange("Hello ".length)
            assertEquals(FontWeight.Bold, state.currentSpanStyle.fontWeight, end)
            assertEquals(FontStyle.Italic, state.currentSpanStyle.fontStyle, end)
            state.addTextAfterSelection("x")
            val styles = state.annotatedString.spanStyles.filter { it.start <= 6 && it.end >= 7 }.map { it.item }
            assertTrue(styles.any { it.fontWeight == FontWeight.Bold } && styles.any { it.fontStyle == FontStyle.Italic }, "$end $styles")
        }
    }

    /** Apps are told to look at `annotatedString` for edits. */
    @Test
    fun aStyleThatOnlyDrawsChangesTheText() {
        val state = RichTextState().setText("Some plain text")
        val before = state.annotatedString
        state.addRichSpan(OnlyDraws, TextRange(5, 10))
        assertNotEquals(before, state.annotatedString)
    }

    private object OnlyDraws : RichSpanStyle {
        override fun getSpanStyle(config: RichTextConfig) = SpanStyle()
    }
}
