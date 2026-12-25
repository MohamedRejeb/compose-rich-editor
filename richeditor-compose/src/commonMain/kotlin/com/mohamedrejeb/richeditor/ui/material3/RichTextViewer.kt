package com.mohamedrejeb.richeditor.ui.material3

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.ImageLoader
import com.mohamedrejeb.richeditor.model.LocalImageLoader
import com.mohamedrejeb.richeditor.model.RichTextStreamState
import com.mohamedrejeb.richeditor.ui.BasicRichTextViewer
import com.mohamedrejeb.richeditor.ui.CodeBlockStyle
import com.mohamedrejeb.richeditor.ui.InlineCodeStyle
import com.mohamedrejeb.richeditor.ui.QuoteStyle
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import com.mohamedrejeb.richeditor.ui.RichTextViewerScope
import com.mohamedrejeb.richeditor.ui.TableStyle

/**
 * Shows a [document] in the Material 3 theme, each block as a composable of its own: text, lists,
 * tasks, quotes, code, tables, images, formulas and dividers. For short text that needs `maxLines`,
 * use [RichText].
 *
 * The blocks are in a column that does not scroll, so the viewer fits in a chat list. Put it in a
 * container that scrolls when it can be taller than the screen. Every block is composed, also those
 * that are off the screen.
 *
 * ```kotlin
 * RichTextViewer(document = document) {
 *     codeBlock("mermaid") { block -> MermaidDiagram(block.code) }
 *     math { formula -> Latex(formula.latex) }
 * }
 * ```
 *
 * To let the user select text across blocks, put the viewer in a `SelectionContainer`.
 *
 * @param textStyle the style of the text. Without a colour it is drawn in [LocalContentColor].
 * On Android, a paragraph with an image or content of an entry that is taller than its lines does not use its line height.
 * @param style the space between the blocks and the look of each kind of block. Start from
 * [RichTextViewerDefaults.style] and change it with `copy`.
 * @param imageLoader loads the images of the document. An image it has no data for is shown as its
 * description.
 * @param content replaces the way kinds of blocks, and formulas and links in text, are drawn, see
 * [RichTextViewerScope]. When a value
 * it captures changes, every block is composed again, so read values that change often inside an entry.
 */
@ExperimentalRichTextApi
@Composable
public fun RichTextViewer(
    document: RichTextDocument,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = LocalTextStyle.current,
    style: RichTextStyle = RichTextViewerDefaults.style(),
    imageLoader: ImageLoader = LocalImageLoader.current,
    content: RichTextViewerScope.() -> Unit = {},
) {
    BasicRichTextViewer(
        document = document,
        modifier = modifier,
        textStyle = textStyle.withContentColor(),
        style = style,
        imageLoader = imageLoader,
        content = content,
    )
}

/**
 * Shows the text of a [state] in the Material 3 theme while it streams in, such as the answer of an
 * AI model. Only the blocks that change are drawn again. See the overload for a document for the
 * other parameters.
 *
 * ```kotlin
 * RichTextViewer(state = viewModel.answer) {
 *     codeBlock("mermaid") { block -> if (block.isComplete) MermaidDiagram(block.code) else DefaultContent() }
 * }
 * ```
 */
@ExperimentalRichTextApi
@Composable
public fun RichTextViewer(
    state: RichTextStreamState,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = LocalTextStyle.current,
    style: RichTextStyle = RichTextViewerDefaults.style(),
    imageLoader: ImageLoader = LocalImageLoader.current,
    content: RichTextViewerScope.() -> Unit = {},
) {
    BasicRichTextViewer(
        state = state,
        modifier = modifier,
        textStyle = textStyle.withContentColor(),
        style = style,
        imageLoader = imageLoader,
        content = content,
    )
}

/**
 * Shows a [markdown] text in the Material 3 theme, which can grow while an answer streams in. See
 * the overload for a document for the other parameters.
 *
 * ```kotlin
 * RichTextViewer(markdown = message.text, isStreaming = message.isGenerating)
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
public fun RichTextViewer(
    markdown: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    style: RichTextStyle = RichTextViewerDefaults.style(),
    imageLoader: ImageLoader = LocalImageLoader.current,
    content: RichTextViewerScope.() -> Unit = {},
) {
    BasicRichTextViewer(
        markdown = markdown,
        modifier = modifier,
        isStreaming = isStreaming,
        textStyle = textStyle.withContentColor(),
        style = style,
        imageLoader = imageLoader,
        content = content,
    )
}

/** This style, in [LocalContentColor] when it has no color. */
@Composable
private fun TextStyle.withContentColor(): TextStyle {
    val color = color.takeOrElse { LocalContentColor.current }
    return remember(this, color) { copy(color = color) }
}

/** The defaults of [RichText], [RichTextEditor] and [RichTextViewer]. */
@ExperimentalRichTextApi
public object RichTextDefaults {

    /**
     * A [RichTextStyle] with the colours and the typography of the [MaterialTheme]. Its backgrounds and lines are
     * translucent, so they are seen on every surface, also in a filled [RichTextEditor].
     */
    @Composable
    public fun style(): RichTextStyle {
        val colors = MaterialTheme.colorScheme
        val typography = MaterialTheme.typography
        val shapes = MaterialTheme.shapes
        return remember(colors, typography, shapes) {
            materialStyle(
                colors, typography, shapes,
                lineColor = colors.onSurface.copy(alpha = 0.24f),
                codeBackground = colors.onSurface.copy(alpha = 0.08f),
                inlineCodeBackground = colors.onSurface.copy(alpha = 0.1f),
            )
        }
    }
}

/** The defaults of [RichTextViewer]. */
@ExperimentalRichTextApi
public object RichTextViewerDefaults {

    /** A [RichTextStyle] with the colours and the typography of the [MaterialTheme]. */
    @Composable
    public fun style(): RichTextStyle = materialStyle(lineColor = MaterialTheme.colorScheme.outlineVariant)

    /** The background of a filled editor hides the lines of [style]. */
    @Composable
    internal fun editorStyle(): RichTextStyle = materialStyle(lineColor = MaterialTheme.colorScheme.outline)

    @Composable
    private fun materialStyle(lineColor: Color): RichTextStyle {
        val colors = MaterialTheme.colorScheme
        val typography = MaterialTheme.typography
        val shapes = MaterialTheme.shapes
        return remember(colors, typography, shapes, lineColor) {
            materialStyle(
                colors, typography, shapes, lineColor,
                codeBackground = colors.surfaceContainerHigh,
                inlineCodeBackground = colors.surfaceContainerHighest,
                barColor = colors.outlineVariant,
            )
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun materialStyle(
    colors: ColorScheme,
    typography: Typography,
    shapes: Shapes,
    lineColor: Color,
    codeBackground: Color,
    inlineCodeBackground: Color,
    barColor: Color = lineColor,
): RichTextStyle = RichTextStyle(
    headings = mapOf(
        HeadingStyle.H1 to typography.headlineMedium,
        HeadingStyle.H2 to typography.headlineSmall,
        HeadingStyle.H3 to typography.titleLarge,
        HeadingStyle.H4 to typography.titleMedium,
        HeadingStyle.H5 to typography.titleSmall,
        HeadingStyle.H6 to typography.labelMedium,
    ),
    links = TextLinkStyles(style = SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline)),
    inlineCode = InlineCodeStyle(background = inlineCodeBackground),
    codeBlock = CodeBlockStyle(background = codeBackground, shape = shapes.small),
    quote = QuoteStyle(barColor = barColor, textColor = colors.onSurfaceVariant),
    table = TableStyle(borderColor = lineColor, headerBackground = codeBackground),
    dividerColor = lineColor,
)
