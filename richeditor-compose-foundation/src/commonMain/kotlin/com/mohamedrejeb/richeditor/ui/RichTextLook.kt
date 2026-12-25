package com.mohamedrejeb.richeditor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextConfig
import kotlin.math.roundToInt

/**
 * This style as the settings the text is built from. Trial code: it lets the existing renderer draw either
 * a style or a `state.config`. In 2.0 the renderer reads the style itself.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextStyle.toLook(density: Density): RichTextConfig {
    val style = this
    return RichTextConfig(updateText = {}).apply {
        sourceStyle = style
        linkColor = style.links.style?.color ?: Color.Unspecified
        linkTextDecoration = style.links.style?.textDecoration ?: TextDecoration.None
        codeSpanTextStyle = style.inlineCode.textStyle
        codeSpanBackgroundColor = style.inlineCode.background
        codeSpanStrokeColor = Color.Transparent
        codeSpanCornerRadius = with(density) { style.inlineCode.cornerRadius.toSp() }
        headingTextStyles = style.headings
        codeBlockBackgroundColor = style.codeBlock.background
        codeBlockShape = style.codeBlock.shape
        codeBlockTextStyle = style.codeBlock.textStyle
        codeBlockColors = style.codeBlock.colors
        quoteStyle = style.quote
        dividerColor = style.dividerColor
        listIndent = with(density) { style.list.indent.toSp() }.value.roundToInt()
        listMarkerStyle = SpanStyle(color = style.list.markerColor)
    }
}

/** The style for custom spans, which in 1.x is made of the settings when a text has none of its own. */
@OptIn(ExperimentalRichTextApi::class)
internal val RichTextConfig.styleForSpans: RichTextStyle
    get() = sourceStyle ?: RichTextStyle(
        headings = headingTextStyles,
        links = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = linkTextDecoration)),
        inlineCode = InlineCodeStyle(textStyle = SpanStyle(color = codeSpanColor), background = codeSpanBackgroundColor),
        codeBlock = CodeBlockStyle(codeBlockBackgroundColor, codeBlockShape, textStyle = codeBlockTextStyle, colors = codeBlockColors),
        quote = quoteStyle,
        dividerColor = dividerColor,
    )
