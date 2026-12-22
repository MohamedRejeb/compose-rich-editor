package com.mohamedrejeb.richeditor.paragraph.type

import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.DefaultListIndent
import com.mohamedrejeb.richeditor.model.DefaultOrderedListStyleType
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.paragraph.RichParagraph

@OptIn(ExperimentalRichTextApi::class)
internal class OrderedList private constructor(
    number: Int,
    initialIndent: Int = DefaultListIndent,
    startTextWidth: TextUnit = 0.sp,
    initialLevel: Int = 1,
    initialStyleType: OrderedListStyleType = DefaultOrderedListStyleType,
    initialPrefixAlignment: ListPrefixAlignment = ListPrefixAlignment.End,
    /**
     * The start number for the first item in this list group.
     * Defaults to 1. When > 1, the HTML output includes `start="N"` on the `<ol>` tag.
     */
    val startFrom: Int = 1,
    /**
     * The style type this item's list carries in the document (`list-style-type` in HTML),
     * or null to follow [RichTextConfig.orderedListStyleType].
     */
    val styleTypeOverride: OrderedListStyleType? = null,
    /** A numbered task shows its checkbox after the number. */
    override val checked: Boolean? = null,
) : ParagraphType, ConfigurableStartTextWidth, ConfigurableListLevel {

    constructor(
        number: Int,
        initialLevel: Int = 1,
        startFrom: Int = 1,
        styleTypeOverride: OrderedListStyleType? = null,
        checked: Boolean? = null,
    ) : this(
        number = number,
        initialIndent = DefaultListIndent,
        initialLevel = initialLevel,
        startFrom = startFrom,
        styleTypeOverride = styleTypeOverride,
        checked = checked,
    )

    constructor(
        number: Int,
        config: RichTextConfig,
        startTextWidth: TextUnit = 0.sp,
        initialLevel: Int = 1,
        startFrom: Int = 1,
        styleTypeOverride: OrderedListStyleType? = null,
        checked: Boolean? = null,
    ) : this(
        number = number,
        initialIndent = config.orderedListIndent,
        startTextWidth = startTextWidth,
        initialLevel = initialLevel,
        initialStyleType = config.orderedListStyleType,
        initialPrefixAlignment = config.listPrefixAlignment,
        startFrom = startFrom,
        styleTypeOverride = styleTypeOverride,
        checked = checked,
    )

    var number = number
        set(value) {
            field = value
            startRichSpan = getNewStartRichSpan(startRichSpan.textRange)
        }

    override var startTextWidth: TextUnit = startTextWidth
        set(value) {
            field = value
            style = getNewParagraphStyle()
        }

    private var indent = initialIndent
        set(value) {
            field = value
            style = getNewParagraphStyle()
        }

    override var level = initialLevel
        set(value) {
            field = value
            style = getNewParagraphStyle()
        }

    private var styleType = initialStyleType
        set(value) {
            field = value
            startRichSpan = getNewStartRichSpan(startRichSpan.textRange)
        }

    private var prefixAlignment = initialPrefixAlignment
        set(value) {
            field = value
            style = getNewParagraphStyle()
        }

    private var style: ParagraphStyle =
        getNewParagraphStyle()

    override fun getStyle(config: RichTextConfig): ParagraphStyle {
        if (config.orderedListIndent != indent) {
            indent = config.orderedListIndent
        }

        if (config.orderedListStyleType != styleType) {
            styleType = config.orderedListStyleType
        }

        if (config.listPrefixAlignment != prefixAlignment) {
            prefixAlignment = config.listPrefixAlignment
        }

        return style
    }

    private fun getNewParagraphStyle(): ParagraphStyle {
        val base = (indent * level).toFloat()
        val prefix = startTextWidth.value
        // End: HTML-style alignment - prefix lives in the indent "gutter" and dots align
        // vertically. Clamp firstLine at 0 so the prefix stays visible when the indent is
        // smaller than the prefix width; clamping per-item keeps all paragraphs on the
        // same formula so items with different marker widths stay visually consistent.
        // Start: every item's prefix starts at the indent origin, giving a uniform left edge.
        val textIndent =
            if (prefixAlignment == ListPrefixAlignment.End)
                TextIndent(firstLine = (base - prefix).coerceAtLeast(0f).sp, restLine = base.sp)
            else
                TextIndent(firstLine = base.sp, restLine = (base + prefix).sp)

        return ParagraphStyle(textIndent = textIndent)
    }

    override var startRichSpan: RichSpan =
        getNewStartRichSpan()

    @OptIn(ExperimentalRichTextApi::class)
    private fun getNewStartRichSpan(textRange: TextRange = TextRange(0)): RichSpan {
        val effectiveStyleType = styleTypeOverride ?: styleType
        val text = effectiveStyleType.format(number, level) + effectiveStyleType.getSuffix(level) + taskBox(checked)

        return RichSpan(
            paragraph = RichParagraph(type = this),
            text = text,
            textRange = TextRange(
                textRange.min,
                textRange.min + text.length
            )
        )
    }

    /**
     * The number this item is pinned to when it follows an item numbered [previousNumber] in
     * the same run, or null when it simply counts up. A [startFrom] of 1 means "not set", so a
     * later item cannot restart a run at 1; one equal to the next number is no restart either.
     */
    fun restartNumberAfter(previousNumber: Int): Int? =
        startFrom.takeIf { it != 1 && it != previousNumber + 1 }

    override fun getNextParagraphType(): ParagraphType =
        OrderedList(
            number = number + 1,
            initialIndent = indent,
            startTextWidth = startTextWidth,
            initialLevel = level,
            initialStyleType = styleType,
            initialPrefixAlignment = prefixAlignment,
            styleTypeOverride = styleTypeOverride,
            checked = checked?.let { false },
        )

    override fun copy(): ParagraphType =
        copy(startFrom = startFrom)

    override fun withChecked(checked: Boolean?): OrderedList =
        copy(
            checked = checked,
            startTextWidth = if ((checked == null) == (this.checked == null)) startTextWidth else 0.sp,
        )

    /**
     * Full-fidelity copy with a different [startFrom]. Used by range extraction to pin the
     * item's visible [number] as the extract's starting number, so a snapshot beginning
     * mid-list keeps the numbering the user sees.
     */
    fun copy(
        startFrom: Int = this.startFrom,
        styleTypeOverride: OrderedListStyleType? = this.styleTypeOverride,
        checked: Boolean? = this.checked,
        startTextWidth: TextUnit = this.startTextWidth,
    ): OrderedList =
        OrderedList(
            number = number,
            initialIndent = indent,
            startTextWidth = startTextWidth,
            initialLevel = level,
            initialStyleType = styleType,
            initialPrefixAlignment = prefixAlignment,
            startFrom = startFrom,
            styleTypeOverride = styleTypeOverride,
            checked = checked,
        )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OrderedList) return false

        if (number != other.number) return false
        if (indent != other.indent) return false
        if (startTextWidth != other.startTextWidth) return false
        if (level != other.level) return false
        if (styleType != other.styleType) return false
        if (styleTypeOverride != other.styleTypeOverride) return false
        if (prefixAlignment != other.prefixAlignment) return false
        if (checked != other.checked) return false

        return true
    }

    override fun hashCode(): Int {
        var result = indent
        result = 31 * result + number
        result = 31 * result + indent
        result = 31 * result + startTextWidth.hashCode()
        result = 31 * result + level
        result = 31 * result + styleType.hashCode()
        result = 31 * result + styleTypeOverride.hashCode()
        result = 31 * result + prefixAlignment.hashCode()
        result = 31 * result + checked.hashCode()
        return result
    }
}
