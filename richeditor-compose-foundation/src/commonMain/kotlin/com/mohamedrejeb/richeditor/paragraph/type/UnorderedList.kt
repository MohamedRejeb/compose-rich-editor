package com.mohamedrejeb.richeditor.paragraph.type

import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.DefaultListIndent
import com.mohamedrejeb.richeditor.model.DefaultUnorderedListStyleType
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.paragraph.RichParagraph

@OptIn(ExperimentalRichTextApi::class)
internal class UnorderedList private constructor(
    initialIndent: Int = DefaultListIndent,
    startTextWidth: TextUnit = 0.sp,
    initialLevel: Int = 1,
    initialStyleType: UnorderedListStyleType = DefaultUnorderedListStyleType,
    initialPrefixAlignment: ListPrefixAlignment = ListPrefixAlignment.End,
    /**
     * The style type this item's list carries in the document (`list-style-type` in HTML),
     * or null to follow [RichTextConfig.unorderedListStyleType].
     */
    val styleTypeOverride: UnorderedListStyleType? = null,
    /** A task shows its checkbox in place of the bullet. */
    override val checked: Boolean? = null,
): ParagraphType, ConfigurableStartTextWidth, ConfigurableListLevel {

    constructor(
        initialLevel: Int = 1,
        styleTypeOverride: UnorderedListStyleType? = null,
        checked: Boolean? = null,
    ): this(
        initialIndent = DefaultListIndent,
        initialLevel = initialLevel,
        styleTypeOverride = styleTypeOverride,
        checked = checked,
    )

    constructor(
        config: RichTextConfig,
        initialLevel: Int = 1,
        styleTypeOverride: UnorderedListStyleType? = null,
        checked: Boolean? = null,
    ): this(
        initialIndent = config.unorderedListIndent,
        initialLevel = initialLevel,
        initialStyleType = config.unorderedListStyleType,
        initialPrefixAlignment = config.listPrefixAlignment,
        styleTypeOverride = styleTypeOverride,
        checked = checked,
    )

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
            startRichSpan = getNewStartRichSpan()
        }

    private var styleType = initialStyleType
        set(value) {
            field = value
            startRichSpan = getNewStartRichSpan()
        }

    private var prefixAlignment = initialPrefixAlignment
        set(value) {
            field = value
            style = getNewParagraphStyle()
        }

    private var style: ParagraphStyle =
        getNewParagraphStyle()

    override fun getStyle(config: RichTextConfig): ParagraphStyle {
        if (config.unorderedListIndent != indent) {
            indent = config.unorderedListIndent
        }

        if (config.unorderedListStyleType != styleType) {
            styleType = config.unorderedListStyleType
        }

        if (config.listPrefixAlignment != prefixAlignment) {
            prefixAlignment = config.listPrefixAlignment
        }

        return style
    }

    private fun getNewParagraphStyle(): ParagraphStyle {
        val base = (indent * level).toFloat()
        val prefix = startTextWidth.value
        // End: HTML-style alignment - prefix lives in the indent "gutter". Clamp firstLine
        // at 0 so the prefix stays visible when the indent is smaller than the prefix;
        // clamping (instead of switching formulas) keeps the layout consistent across items.
        // Start: every item's prefix starts at the indent origin.
        val textIndent =
            if (prefixAlignment == ListPrefixAlignment.End)
                TextIndent(firstLine = (base - prefix).coerceAtLeast(0f).sp, restLine = base.sp)
            else
                TextIndent(firstLine = base.sp, restLine = (base + prefix).sp)

        return ParagraphStyle(textIndent = textIndent)
    }

    @OptIn(ExperimentalRichTextApi::class)
    override var startRichSpan: RichSpan =
        getNewStartRichSpan()

    @OptIn(ExperimentalRichTextApi::class)
    private fun getNewStartRichSpan(textRange: TextRange = TextRange(0)): RichSpan {
        val prefixes = (styleTypeOverride ?: styleType).prefixes
        val prefixIndex =
            (level - 1).coerceIn(prefixes.indices)

        val prefix = prefixes
            .getOrNull(prefixIndex)
            ?: "•"

        val text = if (checked == null) "$prefix " else taskBox(checked)

        return RichSpan(
            paragraph = RichParagraph(type = this),
            text = text,
            textRange = TextRange(
                textRange.min,
                textRange.min + text.length
            )
        )
    }

    override fun getNextParagraphType(): ParagraphType =
        if (checked == true) withChecked(false) else copy()

    override fun copy(): ParagraphType =
        copy(styleTypeOverride = styleTypeOverride)

    override fun withChecked(checked: Boolean?): UnorderedList =
        copy(
            checked = checked,
            startTextWidth = if ((checked == null) == (this.checked == null)) startTextWidth else 0.sp,
        )

    fun copy(
        styleTypeOverride: UnorderedListStyleType? = this.styleTypeOverride,
        checked: Boolean? = this.checked,
        startTextWidth: TextUnit = this.startTextWidth,
    ): UnorderedList =
        UnorderedList(
            initialIndent = indent,
            startTextWidth = startTextWidth,
            initialLevel = level,
            initialStyleType = styleType,
            initialPrefixAlignment = prefixAlignment,
            styleTypeOverride = styleTypeOverride,
            checked = checked,
        )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UnorderedList) return false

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
        result = 31 * result + startTextWidth.hashCode()
        result = 31 * result + level
        result = 31 * result + styleType.hashCode()
        result = 31 * result + styleTypeOverride.hashCode()
        result = 31 * result + prefixAlignment.hashCode()
        result = 31 * result + checked.hashCode()
        return result
    }
}
