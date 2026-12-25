package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.MultiParagraphIntrinsics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.resolveDefaults
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RenderedCodeBlock
import com.mohamedrejeb.richeditor.model.RenderedRichText
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TextLayoutSource
import com.mohamedrejeb.richeditor.model.codeBlockInlineId
import com.mohamedrejeb.richeditor.model.codeTexts
import com.mohamedrejeb.richeditor.model.withCodeBlockPlaceholders
import com.mohamedrejeb.richeditor.model.withCodeBlockStyles
import com.mohamedrejeb.richeditor.model.withHighlights
import com.mohamedrejeb.richeditor.paragraph.codeBlockBaseStyle
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import kotlin.math.ceil

/** Room between the background of a scrolling code block and its code, above and below. */
private val ScrollingCodeBlockVerticalPadding = 8.dp

/** What `rememberTextMeasurer` keeps by default. */
private const val MinMeasurerCacheSize = 8

/**
 * The inline content that draws each code block of [state] in a box that scrolls sideways, for
 * the text `withCodeBlockPlaceholders` builds. [maxWidth] is the width the text may take in
 * pixels, or [Constraints.Infinity], in which case a block is as wide as its longest line.
 */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun rememberScrollingCodeBlocks(
    state: RichTextState,
    rendered: RenderedRichText,
    style: TextStyle,
    maxWidth: Int,
): Map<String, InlineTextContent> {
    val density = LocalDensity.current
    val blocks = rendered.codeBlocks
    // Room for every block, so a change in one of them does not measure the others again.
    val textMeasurer = rememberTextMeasurer(cacheSize = maxOf(blocks.size, MinMeasurerCacheSize))
    val baseStyle = rendered.look.codeBlockBaseStyle()
    val annotatedString = rendered.text
    val highlights = state.highlights
    val codeTexts = remember(annotatedString, blocks, highlights, baseStyle) {
        blocks.codeTexts(annotatedString, highlights, baseStyle)
    }
    // Keyed on the code, so text that changes around the blocks does not measure them again.
    return remember(blocks, codeTexts, style, baseStyle, maxWidth, density) {
        scrollingCodeBlocks(blocks, codeTexts, style.toCodeStyle(baseStyle), maxWidth, density, textMeasurer)
    }
}

/** This style with [baseStyle] over it. A relative font size is relative to the size of this style. */
private fun TextStyle.toCodeStyle(baseStyle: SpanStyle): TextStyle {
    val merged = merge(baseStyle).copy(textDirection = TextDirection.Ltr)
    if (!baseStyle.fontSize.isEm) return merged
    val textSize = resolveDefaults(this, LayoutDirection.Ltr).fontSize
    return merged.copy(fontSize = textSize * baseStyle.fontSize.value)
}

/** See [rememberScrollingCodeBlocks]. */
private fun scrollingCodeBlocks(
    blocks: List<RenderedCodeBlock>,
    codeTexts: List<AnnotatedString>,
    codeStyle: TextStyle,
    maxWidth: Int,
    density: Density,
    textMeasurer: TextMeasurer,
): Map<String, InlineTextContent> = buildMap {
    blocks.forEachIndexed { index, block ->
        if (block.range.collapsed) return@forEachIndexed
        val code = codeTexts[index]
        val codeSize = textMeasurer.measure(code, codeStyle, softWrap = false, density = density).size
        with(density) {
            val horizontal = CodeBlock.Inset.toDp()
            // Inside the placeholder: platforms do not agree on where one with a text indent is.
            val indent = block.indent.toDp()
            val vertical = CodeBlockVerticalGap + ScrollingCodeBlockVerticalPadding
            val width =
                if (maxWidth == Constraints.Infinity) codeSize.width + 2 * horizontal.roundToPx() + indent.roundToPx()
                else maxWidth
            val height = codeSize.height + 2 * vertical.roundToPx()
            put(
                codeBlockInlineId(index),
                InlineTextContent(
                    Placeholder(width.toSp(), height.toSp(), PlaceholderVerticalAlign.Center),
                ) {
                    // Code starts at the left edge, and scrolls from there, in every language.
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Box(
                            Modifier
                                .padding(start = indent)
                                .fillMaxSize()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = horizontal, vertical = vertical),
                        ) {
                            BasicText(text = code, style = codeStyle, softWrap = false)
                        }
                    }
                },
            )
        }
    }
}

/** Gives [content] the width it may take in pixels, or [Constraints.Infinity]. */
@Composable
internal fun ScrollingCodeBlocksLayout(
    modifier: Modifier,
    measurePolicy: MeasurePolicy,
    content: @Composable (maxWidth: Int) -> Unit,
) {
    Layout(
        content = {
            BoxWithConstraints(propagateMinConstraints = true) { content(constraints.maxWidth) }
        },
        modifier = modifier,
        measurePolicy = measurePolicy,
    )
}

/**
 * Lays out its only child as it is and answers for its intrinsic size, which a child that is
 * composed for its constraints cannot do. The answers come from measuring the same text.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class ScrollingCodeBlocksMeasurePolicy(
    private val state: RichTextState,
    private val source: TextLayoutSource,
    private val style: TextStyle,
    private val overflow: TextOverflow,
    private val softWrap: Boolean,
    private val maxLines: Int,
    private val minLines: Int,
    private val inlineContent: Map<String, InlineTextContent>,
    private val textMeasurer: TextMeasurer,
    private val fontFamilyResolver: FontFamily.Resolver,
) : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val placeable = measurables.single().measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    /** As narrow as the same text with wrapping blocks: no word is cut, in the code either. */
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int {
        val text = source.rendered.text.withCodeBlockStyles(source.rendered.codeBlocks).withHighlights(state.highlights)
        return MultiParagraphIntrinsics(
            annotatedString = text,
            style = resolveDefaults(style, layoutDirection),
            placeholders = text.placeholders(inlineContent + state.inlineContentMap),
            density = this,
            fontFamilyResolver = fontFamilyResolver,
        ).minIntrinsicWidth.let { ceil(it).toInt() }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measureText(Constraints.Infinity).width

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        intrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        intrinsicHeight(width)

    private fun IntrinsicMeasureScope.intrinsicHeight(width: Int): Int {
        val height = measureText(width).height
        if (minLines <= 1) return height
        val leastHeight = textMeasurer.measure(
            text = "\n".repeat(minLines - 1),
            style = style,
            layoutDirection = layoutDirection,
            density = this,
        ).size.height
        return maxOf(height, leastHeight)
    }

    private fun IntrinsicMeasureScope.measureText(maxWidth: Int): IntSize {
        val blocks = source.rendered.codeBlocks
        val text = source.rendered.text.withHighlights(state.highlights).withCodeBlockPlaceholders(blocks)
        val baseStyle = source.rendered.look.codeBlockBaseStyle()
        val content = inlineContent + state.inlineContentMap +
            scrollingCodeBlocks(
                blocks = blocks,
                codeTexts = blocks.codeTexts(source.rendered.text, state.highlights, baseStyle),
                codeStyle = style.toCodeStyle(baseStyle),
                maxWidth = maxWidth,
                density = this,
                textMeasurer = textMeasurer,
            )
        return textMeasurer.measure(
            text = text,
            style = style,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            placeholders = text.placeholders(content),
            constraints = Constraints(maxWidth = maxWidth),
            layoutDirection = layoutDirection,
            density = this,
        ).size
    }

    /** What `BasicText` reserves for each piece of inline content in this text. */
    private fun AnnotatedString.placeholders(
        content: Map<String, InlineTextContent>,
    ): List<AnnotatedString.Range<Placeholder>> =
        getStringAnnotations(InlineContentTag, 0, length).mapNotNull { annotation ->
            content[annotation.item]?.let { AnnotatedString.Range(it.placeholder, annotation.start, annotation.end) }
        }
}

/** The tag `appendInlineContent` marks its text with. Compose keeps the constant internal. */
private const val InlineContentTag = "androidx.compose.foundation.text.inlineContent"
