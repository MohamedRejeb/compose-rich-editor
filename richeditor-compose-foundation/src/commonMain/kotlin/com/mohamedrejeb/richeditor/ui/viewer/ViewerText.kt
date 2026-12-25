package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.model.LaidOutSpanDrawScope
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.parser.utils.takeIfUsable
import com.mohamedrejeb.richeditor.platform.currentPlatform
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import com.mohamedrejeb.richeditor.ui.RichTextViewerSlots
import com.mohamedrejeb.richeditor.utils.getBoundingBoxes
import kotlin.math.ceil

private const val CheckboxId = "richeditor-viewer-checkbox"
private const val CheckedText = "\u2611"
private const val UncheckedText = "\u2610"
private val CheckboxPlaceholder = Placeholder(1.1.em, 1.1.em, PlaceholderVerticalAlign.TextCenter)

/** The font size Compose uses when a style names none. */
internal val DefaultFontSize = 14.sp

internal fun TextStyle.fontSizeInSp(): Float = (if (fontSize.isSp) fontSize else DefaultFontSize).value

/** A paragraph, heading or list item. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun ViewerTextBlock(block: RichTextBlock, marker: ListMarker?, context: ViewerContext) {
    val blockStyle = remember(block, context.textStyle, context.style) {
        val base =
            if (block.headingLevel == 0) context.textStyle
            else context.style.headingTextStyle(HeadingStyle.fromLevel(block.headingLevel), context.textStyle)
        base.merge(
            TextStyle(
                textAlign = block.textAlign,
                textDirection = block.textDirection,
                lineHeight = block.lineHeight.drawableLineHeightOrUnspecified(
                    largestFontSize(block.spans, base.fontSizeInSp())
                ),
                textIndent = block.textIndent?.takeIfUsable(),
            )
        )
    }
    val modifier = (if (block.headingLevel == 0) Modifier else Modifier.semantics { heading() })
        .then(if (blockStyle.isAlignedInItsWidth()) Modifier.fillMaxWidth() else Modifier)

    if (marker == null) {
        ViewerText(block.text, block.spans, blockStyle, context.style, context.inlineEntries, modifier)
        return
    }

    val markerText = remember(marker, context.style.list.markerColor) {
        marker.toAnnotatedString(SpanStyle(color = context.style.list.markerColor))
    }
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 1)
    val itemStyle = remember(markerText, blockStyle, context.style.list.indent, density, textMeasurer) {
        // The marker is part of the text, so it is selected, copied and read with its item. It ends
        // where the text of the item starts, and one that is wider than the indent moves the text.
        val markerWidth = textMeasurer.measure(
            text = markerText,
            style = blockStyle.copy(textIndent = null),
            softWrap = false,
            placeholders = checkboxPlaceholders(marker.checkboxRange),
        ).multiParagraph.maxIntrinsicWidth
        with(density) {
            val markerStart = (context.style.list.indent.toPx() - markerWidth).coerceAtLeast(0f)
            blockStyle.copy(
                textIndent = TextIndent(firstLine = markerStart.toSp(), restLine = (markerStart + markerWidth).toSp()),
            )
        }
    }
    val checkbox = remember(marker.checked, context.style.list.markerColor, blockStyle.color) {
        val color = context.style.list.markerColor.takeOrElseColor(blockStyle.color.takeOrElseColor(Color.Black))
        if (marker.checked == null) emptyMap()
        else mapOf(CheckboxId to InlineTextContent(CheckboxPlaceholder) { Checkbox(marker.checked, color) })
    }
    ViewerText(block.text, block.spans, itemStyle, context.style, context.inlineEntries, modifier, markerText, checkbox, marker.checkboxRange)
}

/** Whether a text of this style only looks right when it is as wide as the room for it. */
internal fun TextStyle.isAlignedInItsWidth(): Boolean =
    (textAlign != TextAlign.Unspecified && textAlign != TextAlign.Start) || textDirection != TextDirection.Unspecified

private fun Color.takeOrElseColor(other: Color): Color = if (this == Color.Unspecified) other else this

private fun checkboxPlaceholders(range: TextRange?): List<AnnotatedString.Range<Placeholder>> =
    listOfNotNull(range?.let { AnnotatedString.Range(CheckboxPlaceholder, it.min, it.max, CheckboxId) })

/** Where the checkbox is in the text of this marker. */
private val ListMarker.checkboxRange: TextRange?
    get() = if (checked == null) null else (if (label == null) 0 else label.length + 1).let { TextRange(it, it + 1) }

private fun ListMarker.toAnnotatedString(style: SpanStyle): AnnotatedString = buildAnnotatedString {
    label?.let { append("$it ") }
    if (checked != null) {
        appendInlineContent(CheckboxId, if (checked) CheckedText else UncheckedText)
        append(" ")
    }
    addStyle(style, 0, length)
}

/** What a text draws where an [InlineSlot] is placed over it. A lambda would be in the public ABI files. */
@Suppress("UNUSED_PARAMETER")
@Composable
private fun RoomOnly(alternateText: String) = Unit

/** Drawn, because the characters for a checkbox are colour emoji in some fonts. */
@Composable
private fun Checkbox(checked: Boolean, color: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val stroke = size.minDimension * 0.09f
        val inset = size.minDimension * 0.1f
        val side = size.minDimension - 2 * inset
        drawRoundRect(
            color = color,
            topLeft = Offset(inset, inset),
            size = Size(side, side),
            cornerRadius = CornerRadius(side * 0.2f),
            style = Stroke(stroke),
        )
        if (checked) {
            val check = Path().apply {
                moveTo(inset + side * 0.24f, inset + side * 0.52f)
                lineTo(inset + side * 0.43f, inset + side * 0.71f)
                lineTo(inset + side * 0.77f, inset + side * 0.31f)
            }
            drawPath(check, color, style = Stroke(stroke * 1.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/**
 * [text] with [spans] applied, behind [prefix], and what the app draws in it from [entries]. Images in it are loaded here, so the room they take
 * is known when the text is laid out. They, and the content of an app in the text, are not wider than
 * [imageLimit], in pixels.
 */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun ViewerText(
    text: String,
    spans: List<RichTextSpanMark>,
    textStyle: TextStyle,
    style: RichTextStyle,
    entries: RichTextViewerSlots?,
    modifier: Modifier = Modifier,
    prefix: AnnotatedString = AnnotatedString(""),
    prefixContent: Map<String, InlineTextContent> = emptyMap(),
    checkboxRange: TextRange? = null,
    imageLimit: Int = Constraints.Infinity,
) {
    val uriHandler = LocalUriHandler.current
    // An entry decides which links it replaces, and may read a state for that.
    val slots by remember(text, spans, textStyle, entries) {
        derivedStateOf { entries?.let { inlineSlotsOf(text, spans, textStyle, it) }.orEmpty() }
    }
    val images = remember(spans, slots) { imagesOutside(slots, spans) }
    var maxWidth by remember { mutableIntStateOf(Constraints.Infinity) }
    val indent = with(LocalDensity.current) { textStyle.textIndent?.widestIn(this, textStyle) ?: 0 }
    val maxImageWidth = if (maxWidth == Constraints.Infinity) maxWidth else (maxWidth - indent).coerceAtLeast(0)
    val inlineImages = images.mapIndexed { index, image ->
        key(index) { rememberInlineImage(image, maxImageWidth, imageLimit) }
    }
    val loaded = inlineImages.map { it != null }
    val fontSize = textStyle.fontSizeInSp()
    // An entry that captures a value is a new one each time, and the text only needs to know what is replaced.
    val replaced = slots.map { it.mark }
    val content = remember(text, spans, style, uriHandler, prefix, images, loaded, fontSize, replaced) {
        viewerTextContent(text, spans, style, uriHandler, images, { loaded[it] }, prefix, fontSize, replaced)
    }
    var layoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val naturalWidth =
        if (content.imageRanges.isEmpty()) null
        else if (slots.isNotEmpty()) null
        else naturalWidthOf(content, textStyle, inlineImages.map { it?.atLimit }, checkboxRange)
    val indentModifier =
        if (indent == 0 || isIndentInIntrinsicWidth()) Modifier
        else IndentedTextModifier(with(LocalDensity.current) { textStyle.textIndent?.widthOnOneLine(content.text, this, textStyle) ?: 0 })
    val widestImage = with(LocalDensity.current) {
        ceil(inlineImages.maxOfOrNull { it?.atLimit?.width?.toPx() ?: 0f } ?: 0f).toInt()
    }
    val tallestImage = inlineImages.maxOfOrNull { it?.content?.placeholder?.height?.value ?: 0f } ?: 0f

    // The room for each of [slots], what is drawn in the place of what, and what to do with the layout.
    val drawText: @Composable (List<Placeholder>, InlineOrder, (TextLayoutResult) -> Unit) -> Unit = { rooms, order, onLayout ->
        val inline = prefixContent +
            inlineImages.mapIndexedNotNull { index, image -> image?.let { inlineImageId(index) to it.content } } +
            rooms.mapIndexed { index, room -> inlineSlotId(index) to InlineTextContent(room, ::RoomOnly) }
        val tallest = maxOf(tallestImage, rooms.maxOfOrNull { it.height.value } ?: 0f)
        BasicText(
            text = order.textOf(content.text, LocalDensity.current),
            style = textStyle.withRoomFor(tallest),
            onTextLayout = {
                layoutResult = it
                onLayout(it)
            },
            inlineContent = if (order.swapped.isEmpty()) inline else inline.mapValues { (id, own) -> inline[order.swapped[id]] ?: own },
            modifier = modifier
                .then(indentModifier)
                .then(if (naturalWidth == null) Modifier else NaturalWidthModifier(naturalWidth, widestImage))
                .then(if (images.isEmpty()) Modifier else Modifier.onMaxWidth { maxWidth = it })
                .then(
                    if (content.codeRanges.isEmpty() && content.customStyles.isEmpty()) Modifier
                    else Modifier.drawBehind {
                        layoutResult?.takeIf { it.layoutInput.text.length == content.text.length }
                            ?.let { drawSpanBackgrounds(it, content, style) }
                    }
                ),
        )
    }
    if (slots.isEmpty()) {
        drawText(emptyList(), InlineOrder()) {}
    } else {
        InlineSlotLayout(
            slots = slots,
            content = content,
            textStyle = textStyle,
            otherPlaceholders = checkboxPlaceholders(checkboxRange) + content.imageRanges.mapNotNull { (index, range) ->
                inlineImages[index]?.atLimit?.let { AnnotatedString.Range(it, range.min, range.max, inlineImageId(index)) }
            },
            maxSlotWidth = imageLimit,
            drawText = drawText,
        )
    }
}

/**
 * On Android a line with a fixed height does not grow for inline content of [height] sp, which then
 * covers the text above. Without one, the other lines of the text are closer together there.
 * LineHeightStyle.Mode.Minimum does not help, because it gives every line the height of the first one.
 */
internal fun TextStyle.withRoomFor(height: Float): TextStyle =
    if (currentPlatform.isAndroid && height > lineHeightInSp()) copy(lineHeight = TextUnit.Unspecified) else this

/**
 * How wide [content] is on one line. The images in the text itself are as wide as the last layout
 * let them be, so a layout that asked it for its width would make them smaller each time.
 */
@Composable
private fun naturalWidthOf(content: ViewerTextContent, textStyle: TextStyle, images: List<Placeholder?>, checkboxRange: TextRange?): Int {
    val textMeasurer = rememberTextMeasurer(cacheSize = 1)
    return remember(content, textStyle, images, checkboxRange, textMeasurer) {
        val width = textMeasurer.measure(
            text = content.text,
            style = textStyle,
            softWrap = false,
            placeholders = content.imageRanges.mapNotNull { (index, range) ->
                images[index]?.let { AnnotatedString.Range(it, range.min, range.max) }
            } + checkboxPlaceholders(checkboxRange),
        ).multiParagraph.maxIntrinsicWidth
        ceil(width).toInt().coerceAtMost(MaxContentWidth)
    }
}

/** Answers [width] when a parent asks how wide its content wants to be, and [minWidth] or more for the least. */
private data class NaturalWidthModifier(private val width: Int, private val minWidth: Int) : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int = width

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        maxOf(measurable.minIntrinsicWidth(height), minWidth)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        measurable.minIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        measurable.maxIntrinsicHeight(width)
}

internal fun TextUnit.indentIn(density: Density, textStyle: TextStyle): Float = when {
    isSp -> with(density) { toPx() }
    isEm -> with(density) { (if (textStyle.fontSize.isSp) textStyle.fontSize else DefaultFontSize).toPx() } * value
    else -> 0f
}

internal fun TextIndent.widestIn(density: Density, textStyle: TextStyle): Int =
    ceil(maxOf(firstLine.indentIn(density, textStyle), restLine.indentIn(density, textStyle), 0f)).toInt()

/** The room this indent takes when [text] is not wrapped. */
internal fun TextIndent.widthOnOneLine(text: AnnotatedString, density: Density, textStyle: TextStyle): Int =
    if ('\n' in text) widestIn(density, textStyle)
    else ceil(firstLine.indentIn(density, textStyle).coerceAtLeast(0f)).toInt()

private fun TextStyle.lineHeightInSp(): Float = when {
    lineHeight.isSp -> lineHeight.value
    lineHeight.isEm -> lineHeight.value * fontSizeInSp()
    else -> Float.POSITIVE_INFINITY
}

/** Whether the width a text asks for has its indent in it. It is the same for every text on a platform. */
private var isIndentCounted: Boolean? = null

/** Android counts the indent of a text in the width it asks for, and the other platforms do not. */
@Composable
internal fun isIndentInIntrinsicWidth(): Boolean {
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    return isIndentCounted ?: remember(textMeasurer) {
        fun width(indent: TextIndent?) =
            textMeasurer.measure("a", TextStyle(textIndent = indent)).multiParagraph.maxIntrinsicWidth
        (width(TextIndent(firstLine = 100.sp)) > width(null) * 2).also { isIndentCounted = it }
    }
}

/**
 * A text can leave its indent out of the width it asks for, and would then break into lines in a
 * parent that wraps its content. This adds the [indent], in pixels.
 */
private data class IndentedTextModifier(private val indent: Int) : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val wanted = (measurable.maxIntrinsicWidth(constraints.maxHeight) + indent).coerceAtMost(MaxContentWidth)
        val placeable = measurable.measure(constraints.copy(minWidth = constraints.constrainWidth(wanted)))
        return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.minIntrinsicWidth(height) + indent

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int): Int =
        measurable.maxIntrinsicWidth(height) + indent

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        measurable.minIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int): Int =
        measurable.maxIntrinsicHeight(width)
}

/** Constraints cannot hold any width. This is the largest one a viewer without a width gives its content. */
internal const val MaxContentWidth = 100_000

/**
 * Gives a viewer the width of its content as the limit when there is none, such as in a row that
 * scrolls. Without one, blocks that fill the width have none, and code and tables cannot scroll.
 */
internal fun Modifier.boundedWidth(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(
        if (constraints.hasBoundedWidth) constraints
        else {
            val width = measurable.maxIntrinsicWidth(constraints.maxHeight).coerceAtMost(MaxContentWidth)
            constraints.copy(maxWidth = maxOf(width, constraints.minWidth))
        }
    )
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Reports the width the content may take. Placing is not part of answering an intrinsic size. */
private fun Modifier.onMaxWidth(action: (Int) -> Unit): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        action(constraints.maxWidth)
        placeable.place(0, 0)
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun DrawScope.drawSpanBackgrounds(layout: TextLayoutResult, content: ViewerTextContent, style: RichTextStyle) {
    val cornerRadius = CornerRadius(style.inlineCode.cornerRadius.toPx())
    val overhang = InlineCodeOverhang * density
    content.codeRanges.fastForEach { range ->
        // Code that ends where its line breaks also has a box on the next line, with no code in it.
        val nextLine = layout.getLineForOffset(range.max).takeIf { layout.getLineStart(it) == range.max }
        val nextLineTop = nextLine?.let { layout.getLineTop(it) }
        layout.getBoundingBoxes(range.min, range.max).fastForEach { box ->
            if (box.top == nextLineTop) return@fastForEach
            val left = minOf(box.left, box.right) - overhang
            val right = maxOf(box.left, box.right) + overhang
            drawRoundRect(
                color = style.inlineCode.background,
                topLeft = Offset(left, box.top),
                size = Size(right - left, box.height),
                cornerRadius = cornerRadius,
            )
        }
    }
    content.customStyles.fastForEach { (spanStyle, range) ->
        with(spanStyle) {
            drawCustomStyle(layout, range, ViewerSpanConfig)
            LaidOutSpanDrawScope(this@drawSpanBackgrounds, style, layout, range, 0f, 0f).drawBehind()
        }
    }
}

/** How far the background of inline code reaches past the code on each side, in dp. */
private const val InlineCodeOverhang = 2f

/** The text style of a heading whose surroundings are drawn in [base]. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextStyle.headingTextStyle(heading: HeadingStyle, base: TextStyle): TextStyle {
    val defaults = heading.defaultSpanStyle
    // The line height around the heading is for smaller text.
    val default = TextStyle(fontSize = defaults.fontSize, fontWeight = defaults.fontWeight, lineHeight = HeadingLineHeight)
    return base.mergeSized(default.merge(headings[heading]))
}

/** This style with [other] over it. A font size in `em` in [other] is relative to the size of this style. */
internal fun TextStyle.mergeSized(other: TextStyle): TextStyle {
    val merged = merge(other)
    return if (other.fontSize.isEm) merged.copy(fontSize = (if (fontSize.isSp) fontSize else DefaultFontSize) * other.fontSize.value) else merged
}

private val HeadingLineHeight = 1.3.em
