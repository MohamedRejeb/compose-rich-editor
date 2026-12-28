package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.gesture.detectTapGestures
import com.mohamedrejeb.richeditor.model.ImageLoader
import com.mohamedrejeb.richeditor.model.LocalImageLoader
import com.mohamedrejeb.richeditor.model.LocalRichTextMaxImageWidthProvider
import com.mohamedrejeb.richeditor.model.LocalTokenClickHandler
import com.mohamedrejeb.richeditor.model.LocalTokenHoverHandler
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextMaxImageWidthProvider
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TokenClickHandler
import com.mohamedrejeb.richeditor.model.TokenHoverHandler
import com.mohamedrejeb.richeditor.model.withCodeBlockPlaceholders
import com.mohamedrejeb.richeditor.model.withCodeBlockStyles
import com.mohamedrejeb.richeditor.model.withHighlights
import com.mohamedrejeb.richeditor.model.withWrappedCodeLines
import com.mohamedrejeb.richeditor.ui.viewer.canOpenLink
import com.mohamedrejeb.richeditor.ui.viewer.openLink

/**
 * Read-only rich text.
 *
 * @param codeBlockAction drawn over the top right corner of each code block and given the block,
 * for example a [CodeBlockCopyButton]. Null draws nothing.
 * @param codeBlockOverflow what happens to a line of a code block that is wider than the text:
 * it wraps, or its block scrolls sideways.
 */
@OptIn(ExperimentalRichTextApi::class)
@Composable
public fun BasicRichText(
    state: RichTextState,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = mapOf(),
    imageLoader: ImageLoader = LocalImageLoader.current,
    onTokenClick: TokenClickHandler? = null,
    onTokenHover: TokenHoverHandler? = null,
    codeBlockAction: (@Composable (block: CodeBlockInfo) -> Unit)? = null,
    codeBlockOverflow: CodeBlockOverflow = CodeBlockOverflow.Wrap,
) {
    val scrollCodeBlocks = codeBlockOverflow == CodeBlockOverflow.Scroll &&
        state.renderedCodeBlocks.any { !it.range.collapsed }

    if (scrollCodeBlocks) {
        val textMeasurer = rememberTextMeasurer()
        state.measureStartTextWidths(textMeasurer, style, LocalDensity.current)
        val fontFamilyResolver = LocalFontFamilyResolver.current
        // Answers a parent that asks for intrinsic size, which BoxWithConstraints cannot.
        val measurePolicy = remember(
            state, style, overflow, softWrap, maxLines, minLines, inlineContent, textMeasurer, fontFamilyResolver,
        ) {
            ScrollingCodeBlocksMeasurePolicy(
                state = state,
                style = style,
                overflow = overflow,
                softWrap = softWrap,
                maxLines = maxLines,
                minLines = minLines,
                inlineContent = inlineContent,
                textMeasurer = textMeasurer,
                fontFamilyResolver = fontFamilyResolver,
            )
        }

        // A scrolling block is sized for the width the text may take, which is only known here.
        ScrollingCodeBlocksLayout(modifier = modifier, measurePolicy = measurePolicy) { maxWidth ->
            BasicRichTextContent(
                state = state,
                modifier = Modifier,
                style = style,
                onTextLayout = onTextLayout,
                overflow = overflow,
                softWrap = softWrap,
                maxLines = maxLines,
                minLines = minLines,
                inlineContent = inlineContent,
                imageLoader = imageLoader,
                onTokenClick = onTokenClick,
                onTokenHover = onTokenHover,
                codeBlockAction = codeBlockAction,
                codeBlockMaxWidth = maxWidth,
            )
        }
    } else {
        BasicRichTextContent(
            state = state,
            modifier = modifier,
            style = style,
            onTextLayout = onTextLayout,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            inlineContent = inlineContent,
            imageLoader = imageLoader,
            onTokenClick = onTokenClick,
            onTokenHover = onTokenHover,
            codeBlockAction = codeBlockAction,
            codeBlockMaxWidth = null,
        )
    }
}

/** [codeBlockMaxWidth] is set, in pixels, when code blocks scroll sideways instead of wrapping. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun BasicRichTextContent(
    state: RichTextState,
    modifier: Modifier,
    style: TextStyle,
    onTextLayout: (TextLayoutResult) -> Unit,
    overflow: TextOverflow,
    softWrap: Boolean,
    maxLines: Int,
    minLines: Int,
    inlineContent: Map<String, InlineTextContent>,
    imageLoader: ImageLoader,
    onTokenClick: TokenClickHandler?,
    onTokenHover: TokenHoverHandler?,
    codeBlockAction: (@Composable (block: CodeBlockInfo) -> Unit)?,
    codeBlockMaxWidth: Int?,
) {
    val density = LocalDensity.current
    val uriHandler = LocalUriHandler.current
    val localTokenClick = LocalTokenClickHandler.current
    val localTokenHover = LocalTokenHoverHandler.current
    val effectiveTokenClick = onTokenClick ?: localTokenClick
    val effectiveTokenHover = onTokenHover ?: localTokenHover

    val pointerIcon = remember {
        mutableStateOf(PointerIcon.Default)
    }
    val maxImageWidthProvider = remember { RichTextMaxImageWidthProvider() }
    val textLayoutSource = rememberTextLayoutSource(state, isEditor = false)

    // Before the first read of the annotated string, so the first frame has the final indent.
    state.measureStartTextWidths(rememberTextMeasurer(), style, density)

    val scrollingCodeBlocks =
        if (codeBlockMaxWidth != null) rememberScrollingCodeBlocks(state, style, codeBlockMaxWidth) else emptyMap()

    // A block that scrolls has no lines that wrap.
    val wrappedCodeLines =
        if (codeBlockMaxWidth != null) emptySet()
        else textLayoutSource.wrappedCodeLines(state.annotatedString.text, state.renderedCodeBlocks.flatMap { it.edgeLines })

    val text = remember(state.annotatedString, state.renderedCodeBlocks, state.renderedHighlights, wrappedCodeLines, codeBlockMaxWidth != null) {
        // A placeholder has no highlights: the code it stands for is drawn with them.
        if (codeBlockMaxWidth != null)
            state.annotatedString.withHighlights(state.renderedHighlights).withCodeBlockPlaceholders(state.renderedCodeBlocks)
        else
            state.annotatedString.withWrappedCodeLines(wrappedCodeLines).withCodeBlockStyles(state.renderedCodeBlocks).withHighlights(state.renderedHighlights)
    }

    CodeBlockActionLayout(state = state, source = textLayoutSource, modifier = modifier, action = codeBlockAction) { textModifier ->
        CompositionLocalProvider(
            LocalImageLoader provides imageLoader,
            LocalRichTextMaxImageWidthProvider provides maxImageWidthProvider,
        ) {
            BasicText(
                text = text,
                modifier = textModifier
                    .drawRichSpanStyle(state, textLayoutSource)
                    .pointerHoverIcon(pointerIcon.value)
                    .pointerInput(state, textLayoutSource, effectiveTokenClick != null, effectiveTokenHover) {
                        var lastHoveredToken: RichSpanStyle.Token? = null
                        try {
                            awaitEachGesture {
                                val event = awaitPointerEvent()
                                val position = event.changes.first().position
                                val exited = event.type == PointerEventType.Exit

                                val tokenUnderPointer =
                                    if (exited) null else state.getTokenByOffset(position, textLayoutSource.layoutResult)
                                val isInteractive = !exited && (
                                    state.getOpenableLink(position, textLayoutSource.layoutResult) != null ||
                                        (effectiveTokenClick != null && tokenUnderPointer != null)
                                    )

                                pointerIcon.value =
                                    if (isInteractive)
                                        PointerIcon.Hand
                                    else
                                        PointerIcon.Default

                                if (effectiveTokenHover != null && tokenUnderPointer != lastHoveredToken) {
                                    lastHoveredToken = tokenUnderPointer
                                    effectiveTokenHover.invoke(tokenUnderPointer, position)
                                }
                            }
                        } catch (_: Exception) {

                        }
                    }
                    .pointerInput(state, textLayoutSource, effectiveTokenClick) {
                        detectTapGestures(
                            onTap = { offset ->
                                val token = state.getTokenByOffset(offset, textLayoutSource.layoutResult)
                                if (token != null && effectiveTokenClick != null) {
                                    effectiveTokenClick.invoke(token, offset)
                                    return@detectTapGestures
                                }
                                state.getOpenableLink(offset, textLayoutSource.layoutResult)?.let(uriHandler::openLink)
                            },
                            consumeDown = { offset ->
                                state.getOpenableLink(offset, textLayoutSource.layoutResult) != null ||
                                    (effectiveTokenClick != null && state.isToken(offset, textLayoutSource.layoutResult))
                            },
                        )
                    }
                    .onSizeChanged { size ->
                        val newWidth = with(density) { size.width.toSp() }
                        if (newWidth != maxImageWidthProvider.maxWidth) {
                            maxImageWidthProvider.maxWidth = newWidth
                        }
                    },
                style = style,
                onTextLayout = {
                    state.onTextLayout(
                        textLayoutResult = it,
                        density = density,
                        source = textLayoutSource,
                    )
                    onTextLayout(it)
                },
                overflow = overflow,
                softWrap = softWrap,
                maxLines = maxLines,
                minLines = minLines,
                inlineContent = remember(inlineContent, state.inlineContentMap.toMap(), scrollingCodeBlocks) {
                    inlineContent + state.inlineContentMap + scrollingCodeBlocks
                }
            )
        }
    }
}

@Deprecated("Kept for binary compatibility.", level = DeprecationLevel.HIDDEN)
@Composable
public fun BasicRichText(
    state: RichTextState,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = mapOf(),
    imageLoader: ImageLoader = LocalImageLoader.current,
    onTokenClick: TokenClickHandler? = null,
    onTokenHover: TokenHoverHandler? = null,
) {
    BasicRichText(
        state = state,
        modifier = modifier,
        style = style,
        onTextLayout = onTextLayout,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        inlineContent = inlineContent,
        imageLoader = imageLoader,
        onTokenClick = onTokenClick,
        onTokenHover = onTokenHover,
        codeBlockAction = null,
    )
}

/** The address of the link at [offset]. A link that must not open counts as text, see [canOpenLink]. */
private fun RichTextState.getOpenableLink(offset: Offset, layout: TextLayoutResult?): String? =
    getLinkByOffset(offset, layout)?.takeIf(::canOpenLink)
