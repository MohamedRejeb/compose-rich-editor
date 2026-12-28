package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.highlight.CodeLanguage
import com.mohamedrejeb.richeditor.highlight.highlightCode
import com.mohamedrejeb.richeditor.ui.AlertStyle
import com.mohamedrejeb.richeditor.ui.CodeBlockCopyButton
import com.mohamedrejeb.richeditor.ui.CodeBlockInfo
import com.mohamedrejeb.richeditor.ui.CodeBlockOverflow
import com.mohamedrejeb.richeditor.ui.DefaultRichTextBlockScope
import com.mohamedrejeb.richeditor.ui.ImageBlockInfo
import com.mohamedrejeb.richeditor.ui.MathBlockInfo
import com.mohamedrejeb.richeditor.ui.RichTextBlockScope
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import com.mohamedrejeb.richeditor.ui.RichTextViewerSlots
import com.mohamedrejeb.richeditor.ui.languageName

/** What every block of one viewer is drawn with. */
@OptIn(ExperimentalRichTextApi::class)
@Immutable
internal data class ViewerContext(
    val textStyle: TextStyle,
    val style: RichTextStyle,
    val slots: RichTextViewerSlots,
) {
    /** The entries for parts of a text, or null when there are none, so a text skips when other entries change. */
    val inlineEntries: RichTextViewerSlots? get() = slots.takeIf { it.hasInline }
}

/** Draws [entries] below each other. It has to be called in a column. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun ViewerEntries(entries: List<ViewerEntry>, context: ViewerContext) {
    entries.forEachIndexed { index, entry ->
        key(index) { ViewerEntryContent(entry, context) }
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun ViewerEntryContent(entry: ViewerEntry, context: ViewerContext) {
    val style = context.style
    val gap = when (entry.gap) {
        ViewerGap.None -> 0.dp
        ViewerGap.Item -> style.list.itemSpacing
        ViewerGap.Block -> style.blockSpacing
    }
    Box(Modifier.padding(start = style.list.indent * entry.listDepth, top = gap)) {
        val slots = context.slots
        when (val content = entry.content) {
            is ViewerContent.Text -> {
                val level = content.block.headingLevel
                WithSlot(slots.heading.takeIf { level > 0 }?.let { slot -> { slot(level) } }) {
                    ViewerTextBlock(content.block, content.marker, context)
                }
            }
            is ViewerContent.Code -> {
                val block = remember(content) { CodeBlockInfo(content.code, content.language, content.isComplete) }
                WithSlot(slots.codeBlockFor(content.language)?.let { slot -> { slot(block) } }) {
                    ViewerCodeBlock(block, context)
                }
            }
            is ViewerContent.Quote ->
                WithSlot(slots.quote?.let { slot -> { slot(content.quote) } }) {
                    ViewerQuote(content.quote, content.entries, context)
                }
            is ViewerContent.Table ->
                WithSlot(slots.table?.let { slot -> { slot(content.table) } }) {
                    ViewerTable(content.table, context)
                }
            is ViewerContent.Math -> {
                val formula = remember(content) { MathBlockInfo(content.latex) }
                // An app cannot draw half a formula, so its source is shown until the rest is there.
                WithSlot(slots.math?.takeIf { content.isComplete }?.let { slot -> { slot(formula) } }) {
                    ViewerCodeText(content.latex, language = null, context, softWrap = true)
                }
            }
            is ViewerContent.Image -> {
                val image = remember(content) { ImageBlockInfo(content.image, content.linkUrl?.takeIf(::canOpenLink)) }
                WithSlot(slots.image?.let { slot -> { slot(image) } }) { ViewerImage(content, context) }
            }
            ViewerContent.Divider ->
                WithSlot(slots.divider) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(style.dividerColor))
                }
        }
    }
}

/** Draws [slot] when there is one, and hands it [default] to call. Else draws [default]. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun WithSlot(
    slot: (@Composable RichTextBlockScope.() -> Unit)?,
    default: @Composable () -> Unit,
) {
    if (slot == null) default() else DefaultRichTextBlockScope(default).slot()
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun ViewerCodeBlock(block: CodeBlockInfo, context: ViewerContext) {
    val style = context.style.codeBlock
    // Code always reads left to right, so the button is on the right in every layout direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().clip(style.shape).background(style.background)) {
            ViewerCodeText(
                code = block.code,
                language = block.language?.let { CodeLanguage.fromName(languageName(it)) },
                context = context,
                softWrap = style.overflow == CodeBlockOverflow.Wrap,
                modifier = Modifier.weight(1f).padding(style.contentPadding),
            )
            if (style.showCopyButton) CodeBlockCopyButton(block.code, Modifier.padding(top = 4.dp, end = 4.dp))
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun ViewerCodeText(
    code: String,
    language: CodeLanguage?,
    context: ViewerContext,
    softWrap: Boolean,
    modifier: Modifier = Modifier,
) {
    val style = context.style.codeBlock
    val textStyle = remember(context.textStyle, style.textStyle) {
        // The font and the direction of the text around the code are not for code.
        TextStyle(color = context.textStyle.color, fontSize = context.textStyle.fontSize, lineHeight = context.textStyle.lineHeight)
            .merge(MonospaceSpanStyle)
            .mergeSized(TextStyle.Default.merge(style.textStyle))
    }
    val parts = remember(code, language, style.colors) {
        val text = highlightCode(code, language, style.colors)
        if (code.countLines(MaxLinesInOneText + 1) > MaxLinesInOneText) text.linesInParts(LinesInPart) else listOf(text)
    }
    val codeStyle = remember(textStyle) { TextStyle(textDirection = TextDirection.Ltr).merge(textStyle) }
    // One scroll for all parts, so they move as one block. It stays when a block that grows gets its second part.
    val scrollState = rememberScrollState()
    val scrolling = if (softWrap) modifier else modifier.horizontalScroll(scrollState)
    if (parts.size == 1) {
        BasicText(text = parts.single(), modifier = scrolling, style = codeStyle, softWrap = softWrap)
        return
    }
    Column(modifier = scrolling, horizontalAlignment = AbsoluteAlignment.Left) {
        parts.forEachIndexed { index, part ->
            key(index) { CodePart(part, codeStyle, softWrap, isFirst = index == 0, isLast = index == parts.lastIndex) }
        }
    }
}

/** Some lines of a long code block. A text is laid out as a whole, so while code streams in only its last part is. */
@Composable
private fun CodePart(text: AnnotatedString, style: TextStyle, softWrap: Boolean, isFirst: Boolean, isLast: Boolean) {
    val partStyle = remember(style, isFirst, isLast) {
        // The space of a line height is only left out at the ends of the whole block.
        val trim = when {
            isFirst -> LineHeightStyle.Trim.FirstLineTop
            isLast -> LineHeightStyle.Trim.LastLineBottom
            else -> LineHeightStyle.Trim.None
        }
        style.copy(lineHeightStyle = style.lineHeightStyle ?: LineHeightStyle(LineHeightStyle.Default.alignment, trim))
    }
    BasicText(text = text, style = partStyle, softWrap = softWrap)
}

private const val MaxLinesInOneText = 80
private const val LinesInPart = 40

private fun String.countLines(atMost: Int): Int {
    var count = 1
    var index = indexOf('\n')
    while (index >= 0 && count < atMost) {
        count++
        index = indexOf('\n', index + 1)
    }
    return count
}

/** This text in parts of [size] lines, without the line break between two parts. The styles are in the order of the text. */
internal fun AnnotatedString.linesInParts(size: Int): List<AnnotatedString> {
    val parts = mutableListOf<AnnotatedString>()
    val spans = spanStyles
    var next = 0
    var start = 0
    while (true) {
        var end = start - 1
        repeat(size) { if (end < length) end = text.indexOf('\n', end + 1).let { if (it < 0) length else it } }
        while (next < spans.size && spans[next].end <= start) next++
        val own = mutableListOf<AnnotatedString.Range<SpanStyle>>()
        var index = next
        while (index < spans.size && spans[index].start < end) {
            val span = spans[index++]
            if (span.end <= start) continue
            own += AnnotatedString.Range(span.item, maxOf(span.start, start) - start, minOf(span.end, end) - start)
        }
        parts += AnnotatedString(text.substring(start, end), own)
        if (end >= length) return parts
        start = end + 1
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun ViewerQuote(quote: RichTextQuote, entries: List<ViewerEntry>, context: ViewerContext) {
    val style = context.style.quote
    val alert = quote.alert?.let { alert ->
        style.alerts[alert] ?: AlertStyle(alert.name.replaceFirstChar { it.uppercaseChar() }, style.barColor)
    }
    val barColor = alert?.color ?: style.barColor
    val quoteContext = remember(context, alert) {
        if (alert != null || style.textColor == Color.Unspecified) context
        else context.copy(textStyle = context.textStyle.copy(color = style.textColor))
    }
    Column(
        Modifier
            .drawBehind {
                val width = style.barWidth.toPx()
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRect(barColor, topLeft = Offset(left, 0f), size = Size(width, size.height))
            }
            .padding(start = style.barWidth + style.contentPadding)
    ) {
        if (alert != null) {
            BasicText(
                text = alert.title,
                style = context.textStyle.merge(TextStyle(color = alert.color, fontWeight = FontWeight.Bold)),
                modifier = Modifier.padding(bottom = context.style.list.itemSpacing),
            )
        }
        ViewerEntries(entries, quoteContext)
    }
}
