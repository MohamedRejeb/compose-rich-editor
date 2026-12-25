package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.highlight.CodeBlockColors
import com.mohamedrejeb.richeditor.highlight.CodeTokenizer
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.paragraph.type.ListMarkerStyleBehavior
import com.mohamedrejeb.richeditor.paragraph.type.ListPrefixAlignment

private val MidGrey: Color = Color(0xFF8A8F98)
private val TranslucentGrey: Color = Color(0x1F808080)
private val HairlineGrey: Color = Color(0x4D808080)

private fun requireSize(name: String, size: Dp) {
    require(size.value >= 0f && size.value.isFinite()) { "$name must be zero or more, was $size" }
}

/**
 * How a viewer such as [BasicRichTextViewer] draws a document: the space between blocks and the
 * look of each kind of block. The defaults use mid-tone colours that work on a light and on a dark
 * background.
 *
 * @property blockSpacing the space between two blocks.
 * @property headings the typography of each heading level. An entry is applied over the default of
 * its level, so what it leaves unset keeps coming from there. [HeadingStyle.Normal] is ignored.
 * @property list the indent, the spacing and the markers of lists.
 * @property links the style of links, also while they are hovered, focused or pressed.
 * @property inlineCode the look of code inside text.
 * @property codeBlock the look of code blocks. Formulas use its text style only.
 * @property quote the look of quotes and alerts.
 * @property table the look of tables.
 * @property dividerColor the colour of a divider.
 */
@ExperimentalRichTextApi
@Immutable
public class RichTextStyle(
    public val blockSpacing: Dp = 12.dp,
    headings: Map<HeadingStyle, TextStyle> = emptyMap(),
    public val list: ListStyle = ListStyle(),
    public val links: TextLinkStyles = TextLinkStyles(
        style = SpanStyle(color = Color(0xFF3B82F6), textDecoration = TextDecoration.Underline),
    ),
    public val inlineCode: InlineCodeStyle = InlineCodeStyle(),
    public val codeBlock: CodeBlockStyle = CodeBlockStyle(),
    public val quote: QuoteStyle = QuoteStyle(),
    public val table: TableStyle = TableStyle(),
    public val dividerColor: Color = HairlineGrey,
) {
    public val headings: Map<HeadingStyle, TextStyle> = headings.toMap()

    init {
        requireSize("blockSpacing", blockSpacing)
    }

    /** This style with the given values replaced. */
    public fun copy(
        blockSpacing: Dp = this.blockSpacing,
        headings: Map<HeadingStyle, TextStyle> = this.headings,
        list: ListStyle = this.list,
        links: TextLinkStyles = this.links,
        inlineCode: InlineCodeStyle = this.inlineCode,
        codeBlock: CodeBlockStyle = this.codeBlock,
        quote: QuoteStyle = this.quote,
        table: TableStyle = this.table,
        dividerColor: Color = this.dividerColor,
    ): RichTextStyle =
        RichTextStyle(blockSpacing, headings, list, links, inlineCode, codeBlock, quote, table, dividerColor)

    private val values get() =
        listOf(blockSpacing, headings, list, links, inlineCode, codeBlock, quote, table, dividerColor)

    override fun equals(other: Any?): Boolean =
        this === other || (other is RichTextStyle && values == other.values)

    override fun hashCode(): Int = values.hashCode()

    override fun toString(): String =
        "RichTextStyle(blockSpacing=$blockSpacing, headings=$headings, list=$list, links=$links, " +
            "inlineCode=$inlineCode, codeBlock=$codeBlock, quote=$quote, table=$table, dividerColor=$dividerColor)"
}

/**
 * How a viewer draws lists.
 *
 * @property indent the room each level of a list takes at its start. The marker sits at its end.
 * @property itemSpacing the space between two items.
 * @property markerStyle the style of bullets, numbers and checkboxes, over the one of the text.
 * @property markerStyleBehavior whether markers follow the styles of the text of their item, such as bold. A viewer
 * never does that.
 * @property markerAlignment whether markers end or start at the indent. A viewer always ends them there.
 */
@ExperimentalRichTextApi
@Immutable
public class ListStyle(
    public val indent: Dp = 28.dp,
    public val itemSpacing: Dp = 4.dp,
    public val markerStyle: SpanStyle = SpanStyle(),
    public val markerStyleBehavior: ListMarkerStyleBehavior = ListMarkerStyleBehavior.InheritFromText,
    public val markerAlignment: ListPrefixAlignment = ListPrefixAlignment.End,
) {
    init {
        requireSize("indent", indent)
        requireSize("itemSpacing", itemSpacing)
    }

    /** This style with the given values replaced. */
    public fun copy(
        indent: Dp = this.indent,
        itemSpacing: Dp = this.itemSpacing,
        markerStyle: SpanStyle = this.markerStyle,
        markerStyleBehavior: ListMarkerStyleBehavior = this.markerStyleBehavior,
        markerAlignment: ListPrefixAlignment = this.markerAlignment,
    ): ListStyle = ListStyle(indent, itemSpacing, markerStyle, markerStyleBehavior, markerAlignment)

    private val values get() = listOf(indent, itemSpacing, markerStyle, markerStyleBehavior, markerAlignment)

    override fun equals(other: Any?): Boolean =
        this === other || (other is ListStyle && values == other.values)

    override fun hashCode(): Int = values.hashCode()

    override fun toString(): String =
        "ListStyle(indent=$indent, itemSpacing=$itemSpacing, markerStyle=$markerStyle, " +
            "markerStyleBehavior=$markerStyleBehavior, markerAlignment=$markerAlignment)"
}

/**
 * How a viewer draws code inside text.
 *
 * @property textStyle the style of the code. The font is monospace unless it names one.
 * @property background the colour behind the code.
 * @property cornerRadius the radius of the corners of that background.
 * @property borderColor the colour of the line around that background, or [Color.Unspecified] for no line.
 * @property borderWidth the width of that line.
 * @property contentPadding how far the background reaches past the code. It takes no room of its own, so keep it
 * small.
 */
@ExperimentalRichTextApi
@Immutable
public class InlineCodeStyle(
    public val textStyle: SpanStyle = SpanStyle(fontFamily = FontFamily.Monospace),
    public val background: Color = TranslucentGrey,
    public val cornerRadius: Dp = 4.dp,
    public val borderColor: Color = Color.Unspecified,
    public val borderWidth: Dp = 1.dp,
    public val contentPadding: PaddingValues = PaddingValues(horizontal = 2.dp),
) {
    init {
        requireSize("cornerRadius", cornerRadius)
        requireSize("borderWidth", borderWidth)
    }

    /** This style with the given values replaced. */
    public fun copy(
        textStyle: SpanStyle = this.textStyle,
        background: Color = this.background,
        cornerRadius: Dp = this.cornerRadius,
        borderColor: Color = this.borderColor,
        borderWidth: Dp = this.borderWidth,
        contentPadding: PaddingValues = this.contentPadding,
    ): InlineCodeStyle = InlineCodeStyle(textStyle, background, cornerRadius, borderColor, borderWidth, contentPadding)

    private val values get() =
        listOf(textStyle, background, cornerRadius, borderColor, borderWidth, contentPadding)

    override fun equals(other: Any?): Boolean =
        this === other || (other is InlineCodeStyle && values == other.values)

    override fun hashCode(): Int = values.hashCode()

    override fun toString(): String =
        "InlineCodeStyle(textStyle=$textStyle, background=$background, cornerRadius=$cornerRadius, " +
            "borderColor=$borderColor, borderWidth=$borderWidth, contentPadding=$contentPadding)"
}

/**
 * How a viewer draws a code block.
 *
 * @property background the colour behind the code.
 * @property shape the shape of that background.
 * @property contentPadding the space between the edge of the background and the code.
 * @property textStyle the style of the code. The font is monospace unless it names one, and the
 * token styles of [colors] are applied over it. A font size in `em` is relative to the text around
 * the code.
 * @property colors the style of each kind of token.
 * @property overflow what happens to a line that is wider than the block: it scrolls sideways or
 * it wraps.
 * @property showCopyButton whether a [CodeBlockCopyButton] is drawn at the top right corner,
 * beside the code. Only a viewer has one.
 * @property tokenizer finds the tokens that [colors] apply to in place of the library, which still colours what it
 * returns null for. Null leaves all code to the library. Keep one instance, a new one reads all code again.
 */
@ExperimentalRichTextApi
@Immutable
public class CodeBlockStyle(
    public val background: Color = TranslucentGrey,
    public val shape: Shape = RoundedCornerShape(8.dp),
    public val contentPadding: PaddingValues = PaddingValues(12.dp),
    public val textStyle: SpanStyle = SpanStyle(fontFamily = FontFamily.Monospace),
    public val colors: CodeBlockColors = CodeBlockColors.Default,
    public val overflow: CodeBlockOverflow = CodeBlockOverflow.Scroll,
    public val showCopyButton: Boolean = true,
    public val tokenizer: CodeTokenizer? = null,
) {
    /** This style with the given values replaced. */
    public fun copy(
        background: Color = this.background,
        shape: Shape = this.shape,
        contentPadding: PaddingValues = this.contentPadding,
        textStyle: SpanStyle = this.textStyle,
        colors: CodeBlockColors = this.colors,
        overflow: CodeBlockOverflow = this.overflow,
        showCopyButton: Boolean = this.showCopyButton,
        tokenizer: CodeTokenizer? = this.tokenizer,
    ): CodeBlockStyle =
        CodeBlockStyle(background, shape, contentPadding, textStyle, colors, overflow, showCopyButton, tokenizer)

    private val values get() =
        listOf(background, shape, contentPadding, textStyle, colors, overflow, showCopyButton, tokenizer)

    override fun equals(other: Any?): Boolean =
        this === other || (other is CodeBlockStyle && values == other.values)

    override fun hashCode(): Int = values.hashCode()

    override fun toString(): String =
        "CodeBlockStyle(background=$background, shape=$shape, contentPadding=$contentPadding, " +
            "textStyle=$textStyle, colors=$colors, overflow=$overflow, showCopyButton=$showCopyButton, tokenizer=$tokenizer)"
}

/**
 * How a viewer draws a quote and an alert, which is a quote with a title. An editor takes the same
 * style in `RichTextConfig.quoteStyle`, and draws an alert with its colour and without its title.
 *
 * @property barColor the colour of the bar at the start of a quote.
 * @property barWidth the width of that bar.
 * @property contentPadding the space between the bar and the content.
 * @property textColor the colour of the text in a quote that is no alert, or [Color.Unspecified] to
 * keep the colour of the text around it.
 * @property alerts the title and the colour of each kind of alert. A kind without an entry shows its
 * name as the title, in [barColor].
 */
@ExperimentalRichTextApi
@Immutable
public class QuoteStyle(
    public val barColor: Color = MidGrey,
    public val barWidth: Dp = 3.dp,
    public val contentPadding: Dp = 12.dp,
    public val textColor: Color = Color.Unspecified,
    alerts: Map<RichTextAlert, AlertStyle> = DefaultAlerts,
) {
    public val alerts: Map<RichTextAlert, AlertStyle> = alerts.toMap()

    init {
        requireSize("barWidth", barWidth)
        requireSize("contentPadding", contentPadding)
    }

    /** This style with the given values replaced. */
    public fun copy(
        barColor: Color = this.barColor,
        barWidth: Dp = this.barWidth,
        contentPadding: Dp = this.contentPadding,
        textColor: Color = this.textColor,
        alerts: Map<RichTextAlert, AlertStyle> = this.alerts,
    ): QuoteStyle = QuoteStyle(barColor, barWidth, contentPadding, textColor, alerts)

    private val values get() = listOf(barColor, barWidth, contentPadding, textColor, alerts)

    override fun equals(other: Any?): Boolean =
        this === other || (other is QuoteStyle && values == other.values)

    override fun hashCode(): Int = values.hashCode()

    override fun toString(): String =
        "QuoteStyle(barColor=$barColor, barWidth=$barWidth, contentPadding=$contentPadding, " +
            "textColor=$textColor, alerts=$alerts)"

    public companion object {
        /** An English title and a mid-tone colour for each kind of alert that [RichTextAlert] names. */
        public val DefaultAlerts: Map<RichTextAlert, AlertStyle> = mapOf(
            RichTextAlert.Note to AlertStyle(title = "Note", color = Color(0xFF3B82F6)),
            RichTextAlert.Tip to AlertStyle(title = "Tip", color = Color(0xFF2E9E5B)),
            RichTextAlert.Important to AlertStyle(title = "Important", color = Color(0xFF9266E0)),
            RichTextAlert.Warning to AlertStyle(title = "Warning", color = Color(0xFFBF8412)),
            RichTextAlert.Caution to AlertStyle(title = "Caution", color = Color(0xFFE05252)),
        )
    }
}

/**
 * The look of one kind of alert.
 *
 * @property title the line above the content. Pass a translated string for other languages.
 * @property color the colour of the title and of the bar.
 */
@ExperimentalRichTextApi
@Immutable
public class AlertStyle(
    public val title: String,
    public val color: Color,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is AlertStyle && title == other.title && color == other.color)

    override fun hashCode(): Int = 31 * title.hashCode() + color.hashCode()

    override fun toString(): String = "AlertStyle(title=$title, color=$color)"
}

/**
 * How a viewer draws a table.
 *
 * @property borderColor the colour of the lines around and between the cells.
 * @property headerBackground the colour behind the first row.
 * @property headerTextStyle the style of the text in the first row, applied over the style of the
 * text around the table. A font size in `em` is relative to that text.
 * @property cellPadding the space between the lines and the text of a cell.
 * @property showCopyButton whether a [TableCopyButton] is drawn below the table.
 */
@ExperimentalRichTextApi
@Immutable
public class TableStyle(
    public val borderColor: Color = HairlineGrey,
    public val headerBackground: Color = TranslucentGrey,
    public val headerTextStyle: TextStyle = TextStyle(fontWeight = FontWeight.Bold),
    public val cellPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    public val showCopyButton: Boolean = true,
) {
    /** This style with the given values replaced. */
    public fun copy(
        borderColor: Color = this.borderColor,
        headerBackground: Color = this.headerBackground,
        headerTextStyle: TextStyle = this.headerTextStyle,
        cellPadding: PaddingValues = this.cellPadding,
        showCopyButton: Boolean = this.showCopyButton,
    ): TableStyle = TableStyle(borderColor, headerBackground, headerTextStyle, cellPadding, showCopyButton)

    private val values get() =
        listOf(borderColor, headerBackground, headerTextStyle, cellPadding, showCopyButton)

    override fun equals(other: Any?): Boolean =
        this === other || (other is TableStyle && values == other.values)

    override fun hashCode(): Int = values.hashCode()

    override fun toString(): String =
        "TableStyle(borderColor=$borderColor, headerBackground=$headerBackground, " +
            "headerTextStyle=$headerTextStyle, cellPadding=$cellPadding, showCopyButton=$showCopyButton)"
}
