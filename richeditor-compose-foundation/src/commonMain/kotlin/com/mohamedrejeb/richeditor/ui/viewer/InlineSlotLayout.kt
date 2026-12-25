package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.mohamedrejeb.richeditor.platform.currentPlatform
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * What a text draws in the place of what.
 *
 * @property swapped the id of the inline content that is drawn in the place of another, by the id of that other.
 * @property gaps the pixels added after the characters in a range of the text.
 * @property widened what is added to the room of a slot, by its id.
 */
internal data class InlineOrder(
    val swapped: Map<String, String> = emptyMap(),
    private val gaps: Map<TextRange, Float> = emptyMap(),
    val widened: Map<String, ExtraRoom> = emptyMap(),
) {
    fun textOf(text: AnnotatedString, density: Density): AnnotatedString =
        if (gaps.isEmpty()) text
        else buildAnnotatedString {
            append(text)
            gaps.forEach { (range, gap) -> addStyle(SpanStyle(letterSpacing = with(density) { gap.toSp() }), range.min, range.max) }
        }

    fun roomsFor(sizes: List<IntSize>): List<IntSize> =
        if (widened.isEmpty()) sizes
        else sizes.mapIndexed { index, size -> IntSize(size.width + (widened[inlineSlotId(index)]?.width ?: 0), size.height) }
}

/** [width] more pixels in the room of a slot, on the side where the text of the paragraph ends. */
internal data class ExtraRoom(val width: Int, val isOnLeft: Boolean)

/** What the measure pass of an [InlineSlotLayout] hands to the text in it. */
private class InlineSlotState {
    var sizes: List<IntSize> by mutableStateOf(emptyList())
    var order: InlineOrder by mutableStateOf(InlineOrder())
    var textLayout: TextLayoutResult? by mutableStateOf(null)
}

/**
 * A text with content of any size in it.
 *
 * Compose needs the size of inline content before it composes a text. So the content of [slots] is
 * measured first, and [drawText] is composed while the layout is measured, with the room each one
 * needs. The text is then right in the first frame. A layout that composes while it measures cannot
 * answer a parent that asks for its size, so this measures the text with a [TextMeasurer] for that.
 *
 * @param otherPlaceholders the inline content of the text that is not from [slots], with its id as the tag.
 * @param maxSlotWidth the most width one of [slots] gets, in pixels.
 * @param drawText draws the text in the given order, with the room for each of [slots].
 */
@Composable
internal fun InlineSlotLayout(
    slots: List<InlineSlot>,
    content: ViewerTextContent,
    textStyle: TextStyle,
    otherPlaceholders: List<AnnotatedString.Range<Placeholder>>,
    maxSlotWidth: Int,
    drawText: @Composable (rooms: List<Placeholder>, order: InlineOrder, onLayout: (TextLayoutResult) -> Unit) -> Unit,
) {
    val state = remember { InlineSlotState() }
    val textMeasurer = rememberTextMeasurer(cacheSize = 4)
    val isIndentCounted = isIndentInIntrinsicWidth()
    val measurePolicy = remember(content, textStyle, otherPlaceholders, maxSlotWidth, textMeasurer, isIndentCounted, state) {
        InlineSlotMeasurePolicy(content, textStyle, otherPlaceholders, maxSlotWidth, textMeasurer, isIndentCounted, state)
    }

    Layout(
        content = {
            slots.forEachIndexed { index, slot ->
                key(index) { Box { DisableSelection { slot.content() } } }
            }
            SubcomposeLayout { constraints ->
                // Reading [content] here measures this again in the frame in which a slot is added.
                val rooms = content.slotRanges.indices.map { placeholderOf(state.sizes.getOrElse(it) { IntSize.Zero }) }
                val text = subcompose(Unit) { drawText(rooms, state.order) { state.textLayout = it } }.map { it.measure(constraints) }
                layout(text.maxOf { it.width }, text.maxOf { it.height }) { text.forEach { it.place(0, 0) } }
            }
        },
        measurePolicy = measurePolicy,
    )
}

/** The most room a slot gets in height, in pixels. A layout that is as wide as [MaxContentWidth] cannot be higher. */
private const val MaxSlotHeight = 8_000

/** More characters than this do not make up one that is drawn, such as an emoji of a family. */
private const val MaxCharactersInOne = 32

/** The same for letters, such as those of a Korean syllable. The text engine is asked about each, which is slow. */
private const val MaxLettersInOne = 4

private val AttachedCategories =
    setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK, CharCategory.ENCLOSING_MARK, CharCategory.FORMAT)

/** A longer number is not looked at, because the text says how far the search goes. */
private const val MaxCharactersInNumber = 64

private const val InlineContentCharacter = '\uFFFC'

/** Whether the character at [offset] is drawn as one with the one before it. */
private fun CharSequence.isInsideOne(offset: Int): Boolean =
    this[offset].isLowSurrogate() || this[offset].category in AttachedCategories || this[offset - 1] == '\u200D'

/**
 * Whether the character at [offset] ends a number in right to left text. A number goes from left to
 * right there too, but it is on the left of the text before it and not on the right.
 *
 * [isRightToLeft] asks the text engine, which is slow in the middle of a long run of accents. So it is not
 * asked about those.
 */
internal fun isNumberInRightToLeft(text: CharSequence, offset: Int, lineStart: Int, isRightToLeft: (Int) -> Boolean): Boolean {
    for (index in offset downTo maxOf(lineStart, offset - MaxCharactersInNumber + 1)) {
        if (index > lineStart && text.isInsideOne(index)) continue
        // Arabic digits count as right to left text wherever they are.
        if (text[index] in '\u0660'..'\u0669' || isRightToLeft(index)) return true
        if (text[index].isLetter() || text[index] == InlineContentCharacter) return false
    }
    return false
}

private fun Density.placeholderOf(size: IntSize): Placeholder = Placeholder(
    width = size.width.coerceAtMost(MaxContentWidth).toSp(),
    height = size.height.coerceAtMost(MaxSlotHeight).toSp(),
    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter,
)

/** Measures the slots, which come first, and then the text around them, which is last. */
private class InlineSlotMeasurePolicy(
    private val content: ViewerTextContent,
    private val textStyle: TextStyle,
    private val otherPlaceholders: List<AnnotatedString.Range<Placeholder>>,
    private val maxSlotWidth: Int,
    private val textMeasurer: TextMeasurer,
    private val isIndentCounted: Boolean,
    private val state: InlineSlotState,
) : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val slotConstraints = Constraints(maxWidth = slotWidth(constraints.maxWidth))
        val slots = measurables.dropLast(1).map { it.measure(slotConstraints) }
        val sizes = slots.map { IntSize(it.width, it.height) }
        val order = inlineOrder(sizes, constraints.maxWidth)
        state.sizes = order.roomsFor(sizes)
        state.order = order
        val text = measurables.last().measure(constraints)

        return layout(text.width, text.height) {
            text.place(0, 0)
            val textLayout = state.textLayout ?: return@layout
            val rectAt = HashMap<Int, Int>()
            textLayout.layoutInput.placeholders.forEachIndexed { index, placeholder -> rectAt[placeholder.start] = index }
            val roomOf = order.swapped.entries.associate { (room, id) -> id to room }
            val startOf = HashMap<String, Int>()
            otherPlaceholders.forEach { startOf[it.tag] = it.start }
            content.slotRanges.forEachIndexed { index, range -> startOf[inlineSlotId(index)] = range.min }
            slots.forEachIndexed { index, slot ->
                val id = inlineSlotId(index)
                val room = rectAt[startOf[roomOf[id] ?: id]]?.let { textLayout.placeholderRects.getOrNull(it) }
                val extra = order.widened[id]?.takeIf { it.isOnLeft }?.width ?: 0
                if (room != null) slot.place(room.left.roundToInt() + extra, room.top.roundToInt())
            }
        }
    }

    /** The width that a text of [width] has for what is in a line. */
    private fun Density.lineWidth(width: Int): Int =
        if (width == Constraints.Infinity) width
        else (width - (textStyle.textIndent?.widestIn(this, textStyle) ?: 0)).coerceAtLeast(0)

    /** The most width a slot gets in a text that is [width] wide. */
    private fun Density.slotWidth(width: Int): Int = minOf(lineWidth(width), maxSlotWidth)

    /** This inline content made as small as [width] asks for, the way an image in a text is. */
    private fun AnnotatedString.Range<Placeholder>.fitIn(width: Int, density: Density): AnnotatedString.Range<Placeholder> {
        // The checkbox has a size in em, which is no pixels, and always fits.
        if (width == Constraints.Infinity || !item.width.isSp) return this
        val ownWidth = with(density) { item.width.toPx() }
        if (ownWidth <= width) return this
        val scale = width / ownWidth
        return copy(item = item.copy(width = item.width * scale, height = item.height * scale))
    }

    /** The text as it is laid out in [width], when each slot has the size it asks for. */
    private fun IntrinsicMeasureScope.textIn(width: Int, measurables: List<IntrinsicMeasurable>): TextLayoutResult {
        val slotWidth = slotWidth(width)
        val sizes = measurables.dropLast(1).map { slot ->
            // Compose throws when it is asked for the height at a width that is too large for it.
            val ownWidth = minOf(slot.maxIntrinsicWidth(Constraints.Infinity), slotWidth, MaxContentWidth)
            IntSize(ownWidth, slot.maxIntrinsicHeight(ownWidth))
        }
        return textIn(width, sizes, layoutDirection)
    }

    /** The text as it is laid out in [width], when the slots have these [sizes]. */
    private fun Density.textIn(
        width: Int,
        sizes: List<IntSize>,
        layoutDirection: LayoutDirection,
        order: InlineOrder = InlineOrder(),
    ): TextLayoutResult {
        val lineWidth = lineWidth(width)
        val rooms = content.slotRanges.zip(order.roomsFor(sizes)).mapIndexed { index, (range, size) ->
            AnnotatedString.Range(placeholderOf(size), range.min, range.max, inlineSlotId(index))
        }
        // In text order, because the text engines outside Android take them one after the other.
        val own = (otherPlaceholders.map { it.fitIn(lineWidth, this) } + rooms).sortedBy { it.start }
        val byId = own.associate { it.tag to it.item }
        val placeholders = own.map { room -> order.swapped[room.tag]?.let { room.copy(item = byId.getValue(it)) } ?: room }
        return textMeasurer.measure(
            text = order.textOf(content.text, this),
            style = textStyle.withRoomFor(placeholders.maxOfOrNull { it.item.height.value } ?: 0f),
            softWrap = width != Constraints.Infinity,
            placeholders = placeholders,
            // A text that may be narrower takes the width it asks for, which can leave out its indent.
            constraints = if (width == Constraints.Infinity) Constraints() else Constraints.fixedWidth(width.coerceIn(0, MaxContentWidth)),
            layoutDirection = layoutDirection,
            density = this,
        )
    }

    /**
     * The order that puts each inline content next to its own words.
     *
     * Outside Android, what is inline on a line gets its place from left to right in text order, also
     * where the text goes from right to left. The first one of such a line would be drawn in the place
     * of the last. So each one is handed over, with its size, in the place that it belongs in.
     */
    private fun MeasureScope.inlineOrder(sizes: List<IntSize>, width: Int): InlineOrder {
        if (currentPlatform.isAndroid || sizes.size + otherPlaceholders.size < 2 || !canHaveRightToLeft(layoutDirection)) return InlineOrder()

        val layout = textIn(width, sizes, layoutDirection)
        val inline = layout.layoutInput.placeholders
        // The closest characters around each one that are text themselves.
        val before = HashMap<Int, Int>()
        inline.forEach { before[it.start] = before[visibleFrom(it.start, step = -1)] ?: (it.start - 1) }
        val after = HashMap<Int, Int>()
        inline.asReversed().forEach { after[it.start] = after[visibleFrom(it.start, step = 1)] ?: (it.start + 1) }

        // Read from the layout, so nothing is swapped once a text engine gets the places right.
        val rects = inline.indices.associate { inline[it].tag to layout.placeholderRects.getOrNull(it) }
        val swapped = HashMap<String, String>()
        inline.groupBy { layout.getLineForOffset(it.start) }.forEach { (line, onLine) ->
            if (onLine.size < 2) return@forEach
            val places = onLine.associateWith { layout.placeOf(it.start, line, before.getValue(it.start), after.getValue(it.start)) }
            val fromLeft = onLine.sortedWith(compareBy({ places.getValue(it).first }, { places.getValue(it).second }))
            onLine.sortedBy { rects[it.tag]?.left ?: 0f }.forEachIndexed { index, room -> if (room.tag != fromLeft[index].tag) swapped[room.tag] = fromLeft[index].tag }
        }
        if (swapped.isEmpty()) return InlineOrder()

        // Some text engines do not add a gap after a letter with accents, so there is a second way. Without
        // one that keeps the lines, two in the wrong order are better than one on the wrong line.
        return listOf(true, false).firstNotNullOfOrNull { isGapInText ->
            keepLines(layout, swapped, isGapInText).takeIf { order ->
                val result = textIn(width, sizes, layoutDirection, order)
                inline.all { result.getLineForOffset(it.start) == layout.getLineForOffset(it.start) }
            }
        } ?: InlineOrder()
    }

    /**
     * [swapped] with what keeps the lines of [layout]. A line that starts with something narrower than
     * before could move that up to the end of the line above. So what is missing there is added to the end
     * of that line, where it is not seen: after its last character when [isGapInText], or else to the
     * inline content that is closest to the end. When text follows that content on its line, the space
     * is seen between the two, which is still better than two citations in each other's place.
     */
    private fun MeasureScope.keepLines(layout: TextLayoutResult, swapped: Map<String, String>, isGapInText: Boolean): InlineOrder {
        val inline = layout.layoutInput.placeholders
        val starts = inline.mapTo(HashSet()) { it.start }
        val rects = inline.indices.associate { inline[it].tag to layout.placeholderRects.getOrNull(it) }
        val gaps = HashMap<TextRange, Float>()
        val widened = HashMap<String, ExtraRoom>()
        val firstOnLine = HashMap<Int, String>()
        val lastOnLine = HashMap<Int, String>()
        inline.forEach {
            val line = layout.getLineForOffset(it.start)
            firstOnLine.getOrPut(line) { it.tag }
            lastOnLine[line] = it.tag
        }
        inline.forEach { room ->
            val line = layout.getLineForOffset(room.start)
            val end = room.start - 1
            if (line == 0 || room.start != layout.getLineStart(line) || content.text[end] == '\n') return@forEach
            val narrower = (rects[room.tag]?.width ?: 0f) - (rects[swapped[room.tag] ?: room.tag]?.width ?: 0f)
            if (narrower <= 0f) return@forEach
            if (content.text[end].isWhitespace()) {
                gaps[TextRange(end, end + 1)] = narrower + ownSpacing()
                return@forEach
            }
            // Not a space, which the line does not count. The gap has to fit in what the line has left.
            val indent = textStyle.textIndent?.let { if (line == 1) it.firstLine else it.restLine }?.indentIn(this, textStyle) ?: 0f
            val free = layout.size.width - (layout.getLineRight(line - 1) - layout.getLineLeft(line - 1)) - indent
            val gap = (free - (rects[swapped[room.tag]]?.width ?: 0f) + 1f).coerceIn(0f, narrower)
            if (gap == 0f) return@forEach
            if (end in starts || !isGapInText) {
                // The rooms are left to right in text order, also in right to left text.
                val isRtl = layout.getParagraphDirection(end) == ResolvedTextDirection.Rtl
                val last = (if (isRtl) firstOnLine else lastOnLine)[line - 1] ?: return@forEach
                widened[swapped[last] ?: last] = ExtraRoom(ceil(gap).toInt(), isOnLeft = isRtl)
            } else {
                gaps[TextRange(layout.visibleStart(end, layout.getLineStart(line - 1)), end + 1)] = gap + ownSpacing()
            }
        }
        return InlineOrder(swapped, gaps, widened)
    }

    /**
     * Where the inline content at [start] belongs on its [line], next to the closest text [before] or
     * [after] it, and how far it is from there, to order the ones at the same text.
     */
    private fun TextLayoutResult.placeOf(start: Int, line: Int, before: Int, after: Int): Pair<Float, Int> {
        val direction = getBidiRunDirection(start)
        val isRtl = direction == ResolvedTextDirection.Rtl
        val offsets = getLineStart(line) until getLineEnd(line)
        // The last characters of an emoji or a letter with accents have the direction of what comes next too.
        val visible = if (before in offsets) visibleStart(before, offsets.first) else before
        fun sideOfBefore() = getBoundingBox(visible).let {
            if (isRtl) it.left to before - start else it.right to start - before
        }
        return when {
            before in offsets && getBidiRunDirection(visible) == direction && (isRtl || !isNumberInRightToLeft(visible, offsets.first)) ->
                sideOfBefore()
            after in offsets && getBidiRunDirection(after) == direction ->
                if (isRtl) getBoundingBox(after).right to after - start else getBoundingBox(after).left to start - after
            // Between two texts of the other direction. A word before it can have other content in it, a number cannot.
            before in offsets && isRtl && isNumberInRightToLeft(visible, offsets.first) ->
                sideOfBefore()
            before in offsets && after in offsets ->
                if (isRtl) getBoundingBox(after).right to after - start else sideOfBefore()
            // Between text of the other direction and an end of the line, so it is at that end.
            (before in offsets) != isRtl -> getLineRight(line) to if (isRtl) -start else start
            else -> getLineLeft(line) to if (isRtl) -start else start
        }
    }

    private fun TextLayoutResult.isNumberInRightToLeft(offset: Int, lineStart: Int): Boolean =
        isNumberInRightToLeft(content.text, offset, lineStart) { getBidiRunDirection(it) == ResolvedTextDirection.Rtl }

    /** The closest offset from the one at [start], in the direction of [step], that is not an invisible character. */
    private fun visibleFrom(start: Int, step: Int): Int {
        var offset = start + step
        while (content.text.getOrNull(offset)?.category == CharCategory.FORMAT) offset += step
        return offset
    }

    /**
     * Where what is drawn for the character at [offset], before inline content, starts. An emoji and a
     * letter with accents are several characters, and the last ones report the box of what comes next.
     */
    private fun TextLayoutResult.visibleStart(offset: Int, lineStart: Int): Int {
        val next = getBoundingBox(offset + 1)
        var start = offset
        while (start > lineStart && offset - start < MaxCharactersInOne && content.text[start - 1] != InlineContentCharacter && (content.text.isInsideOne(start) || offset - start < MaxLettersInOne && getBoundingBox(start) == next)) start--
        return start
    }

    private fun Density.ownSpacing(): Float = if (textStyle.letterSpacing.isSp) textStyle.letterSpacing.toPx() else 0f

    private fun canHaveRightToLeft(layoutDirection: LayoutDirection): Boolean =
        layoutDirection == LayoutDirection.Rtl ||
            textStyle.textDirection == TextDirection.Rtl || textStyle.textDirection == TextDirection.ContentOrRtl ||
            // The last two ranges start the characters of the scripts that take two, such as Adlam.
            content.text.text.any { it in '\u0590'..'\u08FF' || it in '\uFB1D'..'\uFDFF' || it in '\uFE70'..'\uFEFF' || it in '\uD802'..'\uD803' || it in '\uD83A'..'\uD83B' }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int {
        val indent = if (isIndentCounted) 0 else textStyle.textIndent?.widthOnOneLine(content.text, this, textStyle) ?: 0
        return (ceil(textIn(Constraints.Infinity, measurables).multiParagraph.maxIntrinsicWidth).toInt() + indent).coerceAtMost(MaxContentWidth)
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int {
        val indent = textStyle.textIndent?.widestIn(this, textStyle) ?: 0
        val text = ceil(textIn(Constraints.Infinity, measurables).multiParagraph.minIntrinsicWidth).toInt()
        val slots = measurables.dropLast(1).maxOf { minOf(it.minIntrinsicWidth(Constraints.Infinity), maxSlotWidth) }
        return (maxOf(text, slots) + indent).coerceAtMost(MaxContentWidth)
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        textIn(width, measurables).size.height

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        textIn(width, measurables).size.height
}
