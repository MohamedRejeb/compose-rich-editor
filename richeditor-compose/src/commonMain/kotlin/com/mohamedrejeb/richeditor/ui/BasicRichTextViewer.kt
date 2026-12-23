package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.model.ImageLoader
import com.mohamedrejeb.richeditor.model.LocalImageLoader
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
    val latestContent = rememberUpdatedState(content)
    // Runs the builder again only when it is another one or a state it read has changed.
    val slots by remember {
        derivedStateOf(referentialEqualityPolicy()) { RichTextViewerSlots().apply(latestContent.value) }
    }
    val context = remember(textStyle, style, slots) { ViewerContext(textStyle, style, slots) }
    val entries = remember(document) { viewerEntries(document) }

    CompositionLocalProvider(LocalImageLoader provides imageLoader) {
        Column(modifier = modifier.boundedWidth()) {
            ViewerEntries(entries, context)
        }
    }
}
