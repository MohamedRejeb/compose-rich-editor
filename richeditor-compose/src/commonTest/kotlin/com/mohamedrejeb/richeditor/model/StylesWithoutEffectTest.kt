package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
