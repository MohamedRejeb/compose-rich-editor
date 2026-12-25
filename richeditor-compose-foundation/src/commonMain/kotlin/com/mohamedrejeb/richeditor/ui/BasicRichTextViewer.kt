package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.model.ImageLoader
import com.mohamedrejeb.richeditor.model.LocalImageLoader
import com.mohamedrejeb.richeditor.model.RichTextStreamState
import com.mohamedrejeb.richeditor.ui.viewer.ViewerContext
import com.mohamedrejeb.richeditor.ui.viewer.ViewerEntries
import com.mohamedrejeb.richeditor.ui.viewer.boundedWidth
import com.mohamedrejeb.richeditor.ui.viewer.viewerEntries

/**
 * Shows a [document], each block as a composable of its own: text, lists, tasks, quotes, code,
 * tables, images, formulas and dividers. It takes no design system into account. For Material 3 use
 * `RichTextViewer`.
 *
 * The blocks are in a column that does not scroll, so the viewer fits in a chat list. Put it in a
 * container that scrolls when it can be taller than the screen. Every block is composed, also those
 * that are off the screen.
 *
 * ```kotlin
 * BasicRichTextViewer(document = document) {
 *     codeBlock("mermaid") { block -> MermaidDiagram(block.code) }
 *     math { formula -> Latex(formula.latex) }
 * }
 * ```
 *
 * To let the user select text across blocks, put the viewer in a `SelectionContainer`.
 *
 * @param textStyle the style of the text. Headings, code and links are derived from it.
 * On Android, a paragraph with an image or content of an entry that is taller than its lines does not use its line height.
 * @param style the space between the blocks and the look of each kind of block.
 * @param imageLoader loads the images of the document. An image it has no data for is shown as its
 * description.
 * @param content replaces the way kinds of blocks, and formulas and links in text, are drawn, see
 * [RichTextViewerScope]. When a value
 * it captures changes, every block is composed again, so read values that change often inside an entry.
 */
@ExperimentalRichTextApi
@Composable
public fun BasicRichTextViewer(
    document: RichTextDocument,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
    style: RichTextStyle = RichTextStyle(),
    imageLoader: ImageLoader = LocalImageLoader.current,
    content: RichTextViewerScope.() -> Unit = {},
) {
    ViewerColumn(document, isLastBlockOpen = false, modifier, textStyle, style, imageLoader, content)
}

/**
 * Shows the text of a [state] while it streams in, such as the answer of an AI model. Only the
 * blocks that change are drawn again. See the overload for a document for the other parameters.
 *
 * ```kotlin
 * BasicRichTextViewer(state = viewModel.answer) {
 *     codeBlock("mermaid") { block -> if (block.isComplete) MermaidDiagram(block.code) else DefaultContent() }
 * }
 * ```
 */
@ExperimentalRichTextApi
@Composable
public fun BasicRichTextViewer(
    state: RichTextStreamState,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
    style: RichTextStyle = RichTextStyle(),
    imageLoader: ImageLoader = LocalImageLoader.current,
    content: RichTextViewerScope.() -> Unit = {},
) {
    val shown = state.content
    ViewerColumn(shown.document, shown.isLastBlockOpen, modifier, textStyle, style, imageLoader, content)
}

/**
 * Shows a [markdown] text, which can grow while an answer streams in. See the overload for a
 * document for the other parameters.
 *
 * ```kotlin
 * BasicRichTextViewer(markdown = message.text, isStreaming = message.isGenerating)
 * ```
 *
 * The first text is read right away, so the viewer has its size from the start. Later ones are read
 * in the background, except on web, and only their new end when they start with the one before. To stop,
 * retry or edit an answer, or to read a long one before it is shown, keep a [RichTextStreamState]
 * and use the overload for it.
 *
 * @param isStreaming more text is still to come. Then what is unfinished at the end is shown as
 * [RichTextStreamState] describes. Set it to false when the text is whole, also when the user stopped it.
 */
@ExperimentalRichTextApi
@Composable
public fun BasicRichTextViewer(
    markdown: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    textStyle: TextStyle = TextStyle.Default,
    style: RichTextStyle = RichTextStyle(),
    imageLoader: ImageLoader = LocalImageLoader.current,
    content: RichTextViewerScope.() -> Unit = {},
) {
    BasicRichTextViewer(
        state = rememberStreamState(markdown, isStreaming),
        modifier = modifier,
        textStyle = textStyle,
        style = style,
        imageLoader = imageLoader,
        content = content,
    )
}

/** A state that follows [markdown]. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun rememberStreamState(markdown: String, isStreaming: Boolean): RichTextStreamState {
    val state = remember { RichTextStreamState(markdown, isStreaming) }
    val latest = rememberUpdatedState(markdown to isStreaming)
    LaunchedEffect(state) {
        // A text that arrives while another one is read waits, and only the last one of them is read.
        snapshotFlow { latest.value }.collect { (markdown, isStreaming) -> state.show(markdown, isStreaming) }
    }
    return state
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun ViewerColumn(
    document: RichTextDocument,
    isLastBlockOpen: Boolean,
    modifier: Modifier,
    textStyle: TextStyle,
    style: RichTextStyle,
    imageLoader: ImageLoader,
    content: RichTextViewerScope.() -> Unit,
) {
    val latestContent = rememberUpdatedState(content)
    // Runs the builder again only when it is another one or a state it read has changed.
    val slots by remember {
        derivedStateOf(referentialEqualityPolicy()) { RichTextViewerSlots().apply(latestContent.value) }
    }
    val context = remember(textStyle, style, slots) { ViewerContext(textStyle, style, slots) }
    val entries = remember(document, isLastBlockOpen) { viewerEntries(document, isLastBlockOpen) }

    CompositionLocalProvider(LocalImageLoader provides imageLoader) {
        Column(modifier = modifier.boundedWidth()) {
            ViewerEntries(entries, context)
        }
    }
}
