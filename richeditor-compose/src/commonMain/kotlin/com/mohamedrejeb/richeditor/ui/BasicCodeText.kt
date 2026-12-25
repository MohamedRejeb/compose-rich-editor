package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.highlight.CodeBlockColors
import com.mohamedrejeb.richeditor.highlight.CodeLanguage
import com.mohamedrejeb.richeditor.highlight.highlightCode

/**
 * Read-only code, coloured by [language]. It draws the text and nothing else: give it a
 * background, padding and shape through [modifier]. Code is laid out left to right, also in a
 * right to left app, unless [style] sets a text direction.
 *
 * @param language the language to colour by, or null to draw the code plain.
 * @param softWrap when false, a long line scrolls sideways instead of wrapping.
 */
@ExperimentalRichTextApi
@Composable
public fun BasicCodeText(
    code: String,
    language: CodeLanguage?,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    colors: CodeBlockColors = CodeBlockColors.Default,
    softWrap: Boolean = false,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    BasicCodeText(remember(code, language, colors) { highlightCode(code, language, colors) }, modifier, style, softWrap, onTextLayout)
}

/** The same for a [text] that has its colours. */
@Composable
internal fun BasicCodeText(
    text: AnnotatedString,
    modifier: Modifier,
    style: TextStyle,
    softWrap: Boolean,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val codeStyle = remember(style) {
        TextStyle(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr).merge(style)
    }
    // Scrolling starts at the right edge in a right to left app, where a line of code ends.
    val reverseScrolling =
        LocalLayoutDirection.current == LayoutDirection.Rtl && codeStyle.textDirection == TextDirection.Ltr
    BasicText(
        text = text,
        modifier = if (softWrap) modifier else modifier.horizontalScroll(rememberScrollState(), reverseScrolling = reverseScrolling),
        style = codeStyle,
        softWrap = softWrap,
        onTextLayout = onTextLayout,
    )
}
