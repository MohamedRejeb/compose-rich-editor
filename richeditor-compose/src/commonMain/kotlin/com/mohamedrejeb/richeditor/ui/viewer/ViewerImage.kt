package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.ImageData
import com.mohamedrejeb.richeditor.model.LocalImageLoader
import kotlin.math.roundToInt

/** The longest side an image is drawn with, in pixels. A layout cannot measure any size. */
private const val MaxImageSide = 8_000f

/** A document that names a longer side than this, in pixels, is damaged, and the side counts as missing. */
private const val MaxNamedImageSide = 100_000f

/** An image that is a block of its own: as large as it is, and never wider than the viewer. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun ViewerImage(content: ViewerContent.Image, context: ViewerContext) {
    val image = content.image
    val data = LocalImageLoader.current.load(image.url)
    val uriHandler = LocalUriHandler.current
    val openableUrl = content.linkUrl?.takeIf(::canOpenLink)
    if (data == null) {
        val description = image.description
        if (!description.isNullOrBlank()) {
            val link = openableUrl?.let { RichTextSpanMark.Link(description.indices, it) }
            val block = RichTextBlock(
                text = description,
                spans = listOfNotNull(link),
                textAlign = content.textAlign,
                textDirection = content.textDirection,
            )
            ViewerTextBlock(block, marker = null, context)
        }
        return
    }
    val textStyle = context.textStyle.merge(
        TextStyle(textAlign = content.textAlign, textDirection = content.textDirection)
    )
    ImageContent(
        data = data,
        description = image.description,
        modifier = Modifier
            .then(
                if (textStyle.isAlignedInItsWidth()) Modifier.fillMaxWidth().wrapContentWidth(textStyle.horizontalAlignment())
                else Modifier
            )
            .layout { measurable, constraints ->
                val size = image.sizeIn(this, data.painter.intrinsicSize, constraints.maxWidth)
                val placeable = measurable.measure(Constraints.fixed(size.width, size.height))
                layout(size.width, size.height) { placeable.place(0, 0) }
            }
            .then(
                if (openableUrl == null) Modifier
                else Modifier.clickable(role = Role.Button) { uriHandler.openLink(openableUrl) }
            ),
    )
}

/** Where an image goes that stands in for a text of this style. */
private fun TextStyle.horizontalAlignment(): Alignment.Horizontal {
    val start = when (textDirection) {
        TextDirection.Ltr, TextDirection.ContentOrLtr -> AbsoluteAlignment.Left
        TextDirection.Rtl, TextDirection.ContentOrRtl -> AbsoluteAlignment.Right
        else -> Alignment.Start
    }
    return when (textAlign) {
        TextAlign.Left -> AbsoluteAlignment.Left
        TextAlign.Right -> AbsoluteAlignment.Right
        TextAlign.Center -> Alignment.CenterHorizontally
        TextAlign.End -> when (start) {
            AbsoluteAlignment.Left -> AbsoluteAlignment.Right
            AbsoluteAlignment.Right -> AbsoluteAlignment.Left
            else -> Alignment.End
        }
        else -> start
    }
}

/**
 * An image between words.
 *
 * @property content the image, as wide as there is room for now.
 * @property atLimit the room it takes when only the limit counts, whatever the layout looks like.
 */
internal class InlineImage(val content: InlineTextContent, val atLimit: Placeholder)

/** The image between words, not wider than [maxWidth] and [limit], or null when there is no data for it. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun rememberInlineImage(image: RichTextSpanMark.Image, maxWidth: Int, limit: Int): InlineImage? {
    val data = LocalImageLoader.current.load(image.url) ?: return null
    val density = LocalDensity.current
    fun placeholder(maxWidth: Int) = with(density) {
        val size = image.sizeIn(this, data.painter.intrinsicSize, maxWidth)
        Placeholder(size.width.toSp(), size.height.toSp(), PlaceholderVerticalAlign.TextBottom)
    }
    return InlineImage(
        content = InlineTextContent(placeholder(minOf(maxWidth, limit))) { ImageContent(data, image.description, Modifier) },
        atLimit = placeholder(limit),
    )
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun ImageContent(data: ImageData, description: String?, modifier: Modifier) {
    Image(
        painter = data.painter,
        contentDescription = data.contentDescription ?: description,
        alignment = data.alignment,
        contentScale = data.contentScale,
        modifier = modifier.then(data.modifier).fillMaxSize(),
    )
}

/**
 * The size to draw this image with, in pixels: the one the document names, else the [intrinsic] one
 * of the painter. A side that is missing follows from the other one.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextSpanMark.Image.sizeIn(density: Density, intrinsic: Size, maxWidth: Int): IntSize {
    fun Float.orNull() = takeIf { it > 0f && it.isFinite() }
    fun TextUnit.pixels() = if (isSp) with(density) { toPx() }.orNull() else null
    val ownWidth = if (intrinsic.isSpecified) intrinsic.width.orNull() else null
    val ownHeight = if (intrinsic.isSpecified) intrinsic.height.orNull() else null
    val ratio = if (ownWidth != null && ownHeight != null) ownWidth / ownHeight else null

    val namedWidth = width.pixels()?.takeIf { it <= MaxNamedImageSide }
    val namedHeight = height.pixels()?.takeIf { it <= MaxNamedImageSide }
    // A side that follows from the other one can still overflow, when the painter is a very thin line.
    val fullWidth = namedWidth ?: ratio?.let { r -> namedHeight?.times(r)?.orNull() } ?: ownWidth ?: return IntSize.Zero
    val fullHeight = namedHeight ?: ratio?.let { (fullWidth / it).orNull() } ?: ownHeight ?: return IntSize.Zero
    val scale = minOf(1f, minOf(maxWidth.toFloat(), MaxImageSide) / fullWidth, MaxImageSide / fullHeight)
    return IntSize((fullWidth * scale).roundToInt(), (fullHeight * scale).roundToInt())
}
