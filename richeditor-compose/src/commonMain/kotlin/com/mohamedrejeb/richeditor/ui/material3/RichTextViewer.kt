package com.mohamedrejeb.richeditor.ui.material3

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
    val color = textStyle.color.takeOrElse { LocalContentColor.current }
    BasicRichTextViewer(
        document = document,
        modifier = modifier,
        textStyle = remember(textStyle, color) { textStyle.copy(color = color) },
        style = style,
        imageLoader = imageLoader,
        content = content,
    )
}

/** The defaults of [RichTextViewer]. */
@ExperimentalRichTextApi
public object RichTextViewerDefaults {

    /** A [RichTextStyle] with the colours and the typography of the [MaterialTheme]. */
    @Composable
    public fun style(): RichTextStyle {
        val colors = MaterialTheme.colorScheme
        val typography = MaterialTheme.typography
        val shapes = MaterialTheme.shapes
        return remember(colors, typography, shapes) {
            RichTextStyle(
                headings = mapOf(
                    HeadingStyle.H1 to typography.headlineMedium,
                    HeadingStyle.H2 to typography.headlineSmall,
                    HeadingStyle.H3 to typography.titleLarge,
                    HeadingStyle.H4 to typography.titleMedium,
                    HeadingStyle.H5 to typography.titleSmall,
                    HeadingStyle.H6 to typography.labelMedium,
                ),
                links = TextLinkStyles(
                    style = SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline),
                ),
                inlineCode = InlineCodeStyle(background = colors.surfaceContainerHighest),
                codeBlock = CodeBlockStyle(background = colors.surfaceContainerHigh, shape = shapes.small),
                quote = QuoteStyle(barColor = colors.outlineVariant, textColor = colors.onSurfaceVariant),
                table = TableStyle(borderColor = colors.outlineVariant, headerBackground = colors.surfaceContainerHigh),
                dividerColor = colors.outlineVariant,
            )
        }
    }
}
