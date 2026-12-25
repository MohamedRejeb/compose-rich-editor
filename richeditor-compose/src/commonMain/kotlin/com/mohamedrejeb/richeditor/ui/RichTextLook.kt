package com.mohamedrejeb.richeditor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextConfig
import kotlin.math.roundToInt

/**
 * This style as the config that a text or an editor is drawn from. As long as `state.config` has a look too, both
 * go the same way, and a custom span that reads its config sees the colors of the composable it is drawn in.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextStyle.toLook(density: Density): RichTextConfig {
    val style = this
    return RichTextConfig(updateText = {}).apply {
        this.style = style
        linkColor = style.links.style?.color ?: Color.Unspecified
        linkTextDecoration = style.links.style?.textDecoration ?: TextDecoration.None
        codeSpanColor = style.inlineCode.textStyle.color
        codeSpanBackgroundColor = style.inlineCode.background
        codeSpanStrokeColor = style.inlineCode.borderColor
        codeSpanStrokeWidth = with(density) { style.inlineCode.borderWidth.toSp() }
        codeSpanCornerRadius = with(density) { style.inlineCode.cornerRadius.toSp() }
        headingTextStyles = style.headings
        codeBlockBackgroundColor = style.codeBlock.background
        codeBlockShape = style.codeBlock.shape
        codeBlockTextStyle = style.codeBlock.textStyle
        codeBlockColors = style.codeBlock.colors
        codeBlockTokenizer = style.codeBlock.tokenizer
        quoteStyle = style.quote
        dividerColor = style.dividerColor
        val indent = with(density) { style.list.indent.toSp() }.value
        styleListIndent = indent
        listIndent = indent.roundToInt()
        listMarkerStyle = style.list.markerStyle
        listMarkerStyleBehavior = style.list.markerStyleBehavior
        listPrefixAlignment = style.list.markerAlignment
    }
}
