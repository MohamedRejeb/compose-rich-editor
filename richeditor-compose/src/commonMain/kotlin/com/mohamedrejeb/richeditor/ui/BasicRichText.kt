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
import com.mohamedrejeb.richeditor.model.TextLayoutSource
import com.mohamedrejeb.richeditor.model.reservedLines
import com.mohamedrejeb.richeditor.model.withReservedLines
import com.mohamedrejeb.richeditor.model.TokenClickHandler
import com.mohamedrejeb.richeditor.model.TokenHoverHandler
import com.mohamedrejeb.richeditor.model.withCodeBlockPlaceholders
import com.mohamedrejeb.richeditor.model.withCodeBlockStyles
import com.mohamedrejeb.richeditor.model.withHighlights
import com.mohamedrejeb.richeditor.model.withWrappedCodeLines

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
    BasicRichText(
        state = state,
        look = null,
        modifier = modifier,
        textStyle = style,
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
        codeBlockOverflow = codeBlockOverflow,
    )
}

/**
 * Read-only rich text in a [style] of its own. The look in `state.config` has no effect on it, so texts and editors
 * that show the same state can each have another one.
 *
 * [RichTextStyle.blockSpacing], [RichTextStyle.table], [ListStyle.itemSpacing], [CodeBlockStyle.contentPadding] and
 * [CodeBlockStyle.showCopyButton] only have an effect in a viewer, such as [BasicRichTextViewer].
 *
 * @param style the look of links, lists, headings, code, quotes and dividers.
 * @param textStyle the style of the text around them.
 * @param codeBlockAction drawn over the top right corner of each code block and given the block,
 * for example a [CodeBlockCopyButton]. Null draws nothing.
 */
@ExperimentalRichTextApi
@Composable
public fun BasicRichText(
    state: RichTextState,
    style: RichTextStyle,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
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
) {
    BasicRichText(
        state = state,
        look = style,
        modifier = modifier,
        textStyle = textStyle,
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
        codeBlockOverflow = style.codeBlock.overflow,
    )
}

/** A null [look] is the one in the config of [state]. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun BasicRichText(
    state: RichTextState,
    look: RichTextStyle?,
    modifier: Modifier,
    textStyle: TextStyle,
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
    codeBlockOverflow: CodeBlockOverflow,
) {
    val source = rememberTextLayoutSource(state, isEditor = false, textStyle = textStyle, style = look)
    val rendered = source.rendered
    val scrollCodeBlocks = codeBlockOverflow == CodeBlockOverflow.Scroll &&
        rendered.codeBlocks.any { !it.range.collapsed }

    if (scrollCodeBlocks) {
        val textMeasurer = rememberTextMeasurer()
        val fontFamilyResolver = LocalFontFamilyResolver.current
        // Answers a parent that asks for intrinsic size, which BoxWithConstraints cannot.
        val measurePolicy = remember(
            state, source, textStyle, overflow, softWrap, maxLines, minLines, inlineContent, textMeasurer, fontFamilyResolver,
        ) {
            ScrollingCodeBlocksMeasurePolicy(
                state = state,
                source = source,
                style = textStyle,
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
                textLayoutSource = source,
                look = look,
                modifier = Modifier,
                style = textStyle,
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
            textLayoutSource = source,
            look = look,
            modifier = modifier,
            style = textStyle,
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
    textLayoutSource: TextLayoutSource,
    look: RichTextStyle?,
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
    val rendered = textLayoutSource.rendered

    val scrollingCodeBlocks =
        if (codeBlockMaxWidth != null) rememberScrollingCodeBlocks(state, rendered, style, codeBlockMaxWidth) else emptyMap()

    // A block that scrolls has no lines that wrap.
    val wrappedCodeLines =
        if (codeBlockMaxWidth != null) emptySet()
        else textLayoutSource.wrappedCodeLines(rendered.text.text, rendered.codeBlocks.flatMap { it.edgeLines })

    val reservedLines = textLayoutSource.reservedLines(state, rendered.text.length)

    val text = remember(rendered.text, rendered.codeBlocks, state.highlights, wrappedCodeLines, codeBlockMaxWidth != null, reservedLines) {
        // A placeholder has no highlights: the code it stands for is drawn with them.
        val styled = if (codeBlockMaxWidth != null)
            rendered.text.withHighlights(state.highlights).withCodeBlockPlaceholders(rendered.codeBlocks)
        else
            rendered.text.withWrappedCodeLines(wrappedCodeLines).withCodeBlockStyles(rendered.codeBlocks).withHighlights(state.highlights)
        styled.withReservedLines(reservedLines)
    }

    CodeBlockActionLayout(source = textLayoutSource, modifier = modifier, action = codeBlockAction) { textModifier ->
        RichTextWithBlocks(state = state, source = textLayoutSource, look = look, textStyle = style, modifier = textModifier) { textModifier ->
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
                                    state.isLink(position, textLayoutSource.layoutResult) ||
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
                                state.getLinkByOffset(offset, textLayoutSource.layoutResult)?.let { url ->
                                    try {
                                        uriHandler.openUri(url)
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                            },
                            consumeDown = { offset ->
                                state.isLink(offset, textLayoutSource.layoutResult) ||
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
                    textLayoutSource.layoutResult = it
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
}

/** Puts the embedded blocks of [state] over [text]. Without them the text is emitted as it is. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun RichTextWithBlocks(
    state: RichTextState,
    source: TextLayoutSource,
    look: RichTextStyle?,
    textStyle: TextStyle,
    modifier: Modifier,
    text: @Composable (Modifier) -> Unit,
) {
    if (state.renderedLineBlocks.none { it.isEmbedded }) {
        text(modifier)
        return
    }
    EditorBlocksLayout(
        state = state,
        source = source,
        textStyle = textStyle,
        blocksStyle = if (look == null) LocalEditorBlocksStyle.current else remember(look) { EditorBlocksStyle(style = look) },
        isEditable = false,
        modifier = modifier,
        text = { text(Modifier) },
    )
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
