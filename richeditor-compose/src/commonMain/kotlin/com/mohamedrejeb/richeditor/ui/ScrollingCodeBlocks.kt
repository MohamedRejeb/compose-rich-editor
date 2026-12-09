package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.codeBlockInlineId
import com.mohamedrejeb.richeditor.model.codeText
import com.mohamedrejeb.richeditor.paragraph.codeBlockBaseStyle
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock

/** Room between the background of a scrolling code block and its code, above and below. */
private val ScrollingCodeBlockVerticalPadding = 8.dp

/**
 * The inline content that draws each code block of [state] in a box that scrolls sideways, for
 * the text `withCodeBlockPlaceholders` builds. [maxWidth] is the width the text may take in
 * pixels, or [Constraints.Infinity], in which case a block is as wide as its longest line.
 */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun rememberScrollingCodeBlocks(
    state: RichTextState,
    style: TextStyle,
    maxWidth: Int,
): Map<String, InlineTextContent> {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val blocks = state.renderedCodeBlocks
    val baseStyle = state.config.codeBlockBaseStyle()
    return remember(blocks, style, baseStyle, maxWidth, density) {
        val codeStyle = style.merge(baseStyle)
        buildMap {
            blocks.forEachIndexed { index, block ->
                if (block.range.collapsed) return@forEachIndexed
                val code = block.codeText()
                val codeSize = textMeasurer.measure(code, codeStyle, softWrap = false).size
                with(density) {
                    val horizontal = CodeBlock.Inset.toDp()
                    val vertical = CodeBlockVerticalGap + ScrollingCodeBlockVerticalPadding
                    val width =
                        if (maxWidth == Constraints.Infinity) codeSize.width + 2 * horizontal.roundToPx()
                        else maxWidth
                    val height = codeSize.height + 2 * vertical.roundToPx()
                    put(
                        codeBlockInlineId(index),
                        InlineTextContent(
                            Placeholder(width.toSp(), height.toSp(), PlaceholderVerticalAlign.Center),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = horizontal, vertical = vertical),
                            ) {
                                BasicText(text = code, style = codeStyle, softWrap = false)
                            }
                        },
                    )
                }
            }
        }
    }
}
