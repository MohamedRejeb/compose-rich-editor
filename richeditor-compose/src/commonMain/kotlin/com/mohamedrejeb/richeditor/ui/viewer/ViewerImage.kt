package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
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

/** An image that is a block of its own: as large as it is, and never wider than the viewer. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun ViewerImage(image: RichTextSpanMark.Image, linkUrl: String?, context: ViewerContext) {
    val data = LocalImageLoader.current.load(image.url)
    val uriHandler = LocalUriHandler.current
    val openableUrl = linkUrl?.takeIf(::canOpenLink)
    if (data == null) {
        val description = image.description
        if (!description.isNullOrBlank()) {
            val link = openableUrl?.let { RichTextSpanMark.Link(description.indices, it) }
            ViewerTextBlock(RichTextBlock(text = description, spans = listOfNotNull(link)), marker = null, context)
        }
        return
    }
    ImageContent(
        data = data,
        description = image.description,
        modifier = Modifier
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

/** The inline content of an image between words, or null when there is no data for it. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun rememberInlineImage(image: RichTextSpanMark.Image, maxWidth: Int): InlineTextContent? {
    val data = LocalImageLoader.current.load(image.url) ?: return null
    val placeholder = with(LocalDensity.current) {
        val size = image.sizeIn(this, data.painter.intrinsicSize, maxWidth)
        Placeholder(size.width.toSp(), size.height.toSp(), PlaceholderVerticalAlign.TextBottom)
    }
    return InlineTextContent(placeholder) { ImageContent(data, image.description, Modifier) }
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

    val namedWidth = width.pixels()
    val namedHeight = height.pixels()
    val fullWidth = namedWidth ?: ratio?.let { r -> namedHeight?.times(r) } ?: ownWidth ?: return IntSize.Zero
    val fullHeight = namedHeight ?: ratio?.let { fullWidth / it } ?: ownHeight ?: return IntSize.Zero
    val scale = minOf(1f, minOf(maxWidth.toFloat(), MaxImageSide) / fullWidth, MaxImageSide / fullHeight)
    return IntSize((fullWidth * scale).roundToInt(), (fullHeight * scale).roundToInt())
}
