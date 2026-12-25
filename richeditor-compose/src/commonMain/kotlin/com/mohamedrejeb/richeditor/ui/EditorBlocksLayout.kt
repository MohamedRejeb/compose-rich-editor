package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.model.LineBlockId
import com.mohamedrejeb.richeditor.model.RenderedLineBlock
import com.mohamedrejeb.richeditor.model.ReservedLine
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TextLayoutSource
import com.mohamedrejeb.richeditor.model.isForModelText
import com.mohamedrejeb.richeditor.paragraph.EmbeddedBlockSpanStyle
import com.mohamedrejeb.richeditor.paragraph.EmbeddedBlockText
import com.mohamedrejeb.richeditor.paragraph.codeBlocksOf
import com.mohamedrejeb.richeditor.ui.viewer.ViewerContent
import com.mohamedrejeb.richeditor.ui.viewer.ViewerContext
import com.mohamedrejeb.richeditor.ui.viewer.ViewerEntries
import com.mohamedrejeb.richeditor.ui.viewer.canOpenLink
import com.mohamedrejeb.richeditor.ui.viewer.viewerEntries
import kotlin.math.roundToInt

/** The room above and below a block, which is a part of its line. */
private val BlockVerticalGap: Dp = 6.dp

/** The room between a block and the caret beside it, which would be under the block otherwise. */
private val BlockCaretGap: Dp = 3.dp

/** The size of a text without one, as Compose has it. */
private val DefaultFontSize = 14.sp

/** Opens an editor for a table: the one it has now, what to do with the new one, and what to do when it closes. */
@OptIn(ExperimentalRichTextApi::class)
internal typealias TableEditor = @Composable (table: RichTextTable, onTableChange: (RichTextTable) -> Unit, onDismiss: () -> Unit) -> Unit

/** What an editor draws its blocks with. */
@OptIn(ExperimentalRichTextApi::class)
@Immutable
internal class EditorBlocksStyle(
    val blocks: RichTextEditorBlocksScope.() -> Unit = {},
    /** Null for the one of the design system. */
    val style: RichTextStyle? = null,
    val tableEditor: TableEditor? = null,
    /** The look of the text itself, or null for the one in the config of the state. */
    val look: RichTextStyle? = null,
)

internal val DefaultEditorBlocksStyle = EditorBlocksStyle()

/** Hands the blocks of an editor of a design system to the [BasicRichTextEditor] in it. */
internal val LocalEditorBlocksStyle: ProvidableCompositionLocal<EditorBlocksStyle> = compositionLocalOf { DefaultEditorBlocksStyle }

/** A style that makes a character that is [natural] pixels wide without letter spacing [wanted] pixels wide. */
internal expect fun reservedWidthStyle(natural: Float, wanted: Float, density: Density): SpanStyle

@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun rememberEditorBlockSlots(blocks: RichTextEditorBlocksScope.() -> Unit): RichTextEditorBlockSlots {
    val latest = rememberUpdatedState(blocks)
    val slots by remember {
        derivedStateOf(referentialEqualityPolicy()) { RichTextEditorBlockSlots().apply(latest.value) }
    }
    return slots
}

/**
 * Lays [text] out and puts the blocks of [state] over it. A text layout has no composables in it, so each block is
 * one character in the text, which is given the size of the block. The blocks are measured first.
 *
 * @param scroll how far the text is scrolled up in its own bounds.
 * @param requestFocus moves the focus to the text, or null when it cannot be selected.
 */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun EditorBlocksLayout(
    state: RichTextState,
    source: TextLayoutSource,
    textStyle: TextStyle,
    blocksStyle: EditorBlocksStyle,
    isEditable: Boolean,
    modifier: Modifier = Modifier,
    scroll: () -> Int = { 0 },
    requestFocus: (() -> Unit)? = null,
    text: @Composable () -> Unit,
) {
    val slots = rememberEditorBlockSlots(blocksStyle.blocks)
    val hasOwnDividers = slots.divider != null
    val hasOwnTaskBoxes = slots.taskCheckbox != null
    SideEffect {
        source.hasOwnDividers = hasOwnDividers
        source.hasOwnTaskBoxes = hasOwnTaskBoxes
    }

    // The place of a block changes with each letter typed above it, and only the layout has to know.
    val shown by remember(state, hasOwnDividers, hasOwnTaskBoxes) {
        derivedStateOf {
            state.renderedLineBlocks.mapNotNull { block ->
                val isShown = when (val content = block.content) {
                    is RenderedLineBlock.Content.TaskBox -> hasOwnTaskBoxes
                    is RenderedLineBlock.Content.Line -> hasOwnDividers || content.style is EmbeddedBlockSpanStyle
                }
                if (isShown) block.id to block.content else null
            }
        }
    }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val hasLines = shown.any { it.second is RenderedLineBlock.Content.Line }
    val room = remember(textStyle, density, measurer, hasLines) {
        // The letter spacing of the text is not a part of the reserved width.
        if (hasLines) measurer.measure(EmbeddedBlockText, textStyle.copy(letterSpacing = 0.sp))
            .let { BlockRoom(it.multiParagraph.maxIntrinsicWidth, it.size.height, textStyle, density) }
        else null
    }
    val policy = remember(state, source, shown, room, scroll) {
        EditorBlocksMeasurePolicy(state, source, shown.map { it.first }, room, scroll)
    }

    Layout(
        content = {
            text()
            // An editor in a block has blocks of its own.
            CompositionLocalProvider(LocalEditorBlocksStyle provides DefaultEditorBlocksStyle) {
                shown.forEach { (id, content) ->
                    key(id) {
                        when (content) {
                            is RenderedLineBlock.Content.TaskBox -> Box(contentAlignment = Alignment.Center) {
                                slots.taskCheckbox?.invoke(
                                    content.isChecked,
                                    if (isEditable) { checked -> state.setTaskChecked(id, checked) } else null,
                                )
                            }
                            is RenderedLineBlock.Content.Line -> {
                                val scope = remember(state, id) { EditorBlockScope(state, id) }
                                scope.isEditable = isEditable
                                scope.requestFocus = requestFocus
                                EditorBlock(scope, content.style as? EmbeddedBlockSpanStyle, slots, textStyle, blocksStyle)
                            }
                        }
                    }
                }
            }
        },
        // A block that is scrolled partly out must not cover what is around the text.
        modifier = if (shown.isEmpty()) modifier else modifier.clipToBounds(),
        measurePolicy = policy,
    )
}

/** The size of the character of a block, and what is needed to give it another one. */
private class BlockRoom(private val width: Float, private val height: Int, textStyle: TextStyle, private val density: Density) {
    private val fontSize: Float = with(density) {
        (textStyle.fontSize.takeIf { it.isSp && it.value > 0f } ?: DefaultFontSize).toPx()
    }

    fun lineFor(block: Placeable): ReservedLine = with(density) {
        val wantedWidth = block.width + 2 * BlockCaretGap.toPx()
        val wantedHeight = maxOf(block.height + 2 * BlockVerticalGap.toPx(), height.toFloat())
        ReservedLine(
            spanStyle = reservedWidthStyle(width, wantedWidth, this),
            paragraphStyle = ReservedLine.paragraphStyle(wantedHeight / fontSize),
        )
    }
}

private class EditorBlocksMeasurePolicy(
    private val state: RichTextState,
    private val source: TextLayoutSource,
    private val ids: List<LineBlockId>,
    private val room: BlockRoom?,
    private val scroll: () -> Int,
) : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val blocks = if (ids.isEmpty()) emptyMap() else state.renderedLineBlocks.associateBy { it.id }
        val placeables = ids.mapIndexed { index, id ->
            val block = blocks[id]
            if (block == null || block.isTaskBox) return@mapIndexed null
            val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else UnboundedBlockWidth.roundToPx()
            val width = (maxWidth - indentOf(block) - 2 * BlockCaretGap.toPx()).toInt().coerceAtLeast(1)
            // Rounding up in the text layout must not break the line.
            measurables[index + 1].measure(Constraints(maxWidth = (width - 1).coerceAtLeast(1)))
        }
        val sizes = mutableMapOf<LineBlockId, ReservedLine>()
        placeables.forEachIndexed { index, placeable ->
            if (placeable != null && room != null) sizes[ids[index]] = room.lineFor(placeable)
        }
        // The text reads this while it is measured below. Only a change may write it, or the two would never settle.
        if (source.blockSizes != sizes) source.blockSizes = sizes

        val text = measurables.first().measure(constraints)
        return layout(text.width, text.height) {
            text.place(0, 0)
            if (ids.isEmpty()) return@layout
            val layoutResult = source.layoutResult?.takeIf { it.isForModelText(source.rendered.text.length) } ?: return@layout
            val laidOut = layoutResult.getLineEnd(layoutResult.lineCount - 1)
            val scrolledBy = scroll()
            val current = state.renderedLineBlocks.associateBy { it.id }
            ids.forEachIndexed { index, id ->
                // Lines below maxLines have no place.
                val block = current[id]?.takeIf { it.range.max <= laidOut } ?: return@forEachIndexed
                val line = layoutResult.getLineForOffset(block.range.min)
                val top = layoutResult.getLineTop(line)
                val height = layoutResult.getLineBottom(line) - top
                val placeable = placeables[index]
                if (placeable != null) {
                    val start = indentOf(block) + BlockCaretGap.toPx()
                    val isRtl = layoutResult.getParagraphDirection(block.range.min) == ResolvedTextDirection.Rtl
                    var x = if (isRtl) layoutResult.size.width - start - placeable.width else start
                    // Behind a word that is being composed, which gets a line of its own when it is finished.
                    if (block.range.min != layoutResult.getLineStart(line)) {
                        val box = layoutResult.getBoundingBox(block.range.min)
                        x = if (isRtl) minOf(x, box.right - BlockCaretGap.toPx() - placeable.width) else maxOf(x, box.left + BlockCaretGap.toPx())
                    }
                    placeable.place(x.roundToInt(), (top + (height - placeable.height) / 2).roundToInt() - scrolledBy)
                } else {
                    val box = layoutResult.getBoundingBox(block.range.min)
                    val content = measurables[index + 1].measure(Constraints(maxHeight = height.roundToInt()))
                    content.place(
                        x = (box.center.x - content.width / 2f).roundToInt(),
                        y = (top + (height - content.height) / 2).roundToInt() - scrolledBy,
                    )
                }
            }
        }
    }

    /** The room in front of [block] for the quotes and list items it is in. */
    private fun Density.indentOf(block: RenderedLineBlock): Float {
        val style = source.rendered.text.paragraphStyles.firstOrNull { block.range.min in it.start..<it.end }?.item
        val indent = style?.textIndent?.firstLine ?: return 0f
        return if (indent.isSp) indent.toPx() else 0f
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.first().minIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.first().maxIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.first().minIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        measurables.first().maxIntrinsicHeight(width)
}

/** How wide a block can be in a text that can be as wide as it likes. */
private val UnboundedBlockWidth = 600.dp

@OptIn(ExperimentalRichTextApi::class)
@Stable
private class EditorBlockScope(private val state: RichTextState, val id: LineBlockId) : RichTextEditorBlockScope {
    override var isEditable: Boolean by mutableStateOf(false)
    var requestFocus: (() -> Unit)? by mutableStateOf(null)
    var default: @Composable () -> Unit by mutableStateOf({})

    override val isSelected: Boolean by derivedStateOf {
        val range = state.renderedLineBlocks.firstOrNull { it.id == id }?.range
        val selection = state.selection
        range != null && !selection.collapsed && selection.min <= range.min && selection.max >= range.max
    }

    override fun select() {
        val requestFocus = requestFocus ?: return
        requestFocus()
        state.selectLineBlock(id)
    }

    override fun remove() {
        if (isEditable) state.removeLineBlock(id)
    }

    fun change(blocks: List<RichTextBlock>) {
        if (isEditable) state.changeEmbeddedBlock(id, blocks)
    }

    @Composable
    override fun DefaultContent() = default()
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun EditorBlock(
    scope: EditorBlockScope,
    embedded: EmbeddedBlockSpanStyle?,
    slots: RichTextEditorBlockSlots,
    textStyle: TextStyle,
    blocksStyle: EditorBlocksStyle,
) {
    val selectionColor = LocalTextSelectionColors.current.backgroundColor
    val canSelect = scope.requestFocus != null
    Box(
        Modifier
            // An element of its own for a screen reader, which would read the block as text of the editor otherwise. It
            // has no action to select the block: beside a button in the block it would be a second one without a name.
            .semantics(mergeDescendants = true) { if (scope.isSelected) selected = true }
            .drawWithContent {
                drawContent()
                if (scope.isSelected) drawRect(selectionColor)
            }
            // A key that a field in the block has no use for must not edit the text around the block.
            .onKeyEvent { it.key != Key.Tab && it.key != Key.Escape }
            .then(if (canSelect) Modifier.pointerInput(scope) { detectTapGestures { scope.select() } } else Modifier)
    ) {
        val block = embedded?.blocks?.first()
        val context = remember(textStyle, blocksStyle.style) {
            ViewerContext(textStyle, blocksStyle.style ?: RichTextStyle(), RichTextViewerSlots())
        }
        val isEditable = scope.isEditable
        val entries = remember(embedded, isEditable) {
            val blocks = embedded?.blocks ?: listOf(RichTextBlock(type = RichTextBlockType.Divider))
            // A tap on an image selects it where it can be edited, and does not leave the app.
            val shown = if (isEditable) blocks.map { it.withoutLinkOfImage() } else blocks
            viewerEntries(RichTextDocument(shown), isLastBlockOpen = false)
        }
        scope.default = remember(entries, context) { { ViewerEntries(entries, context) } }
        when (val type = block?.type) {
            null -> slots.divider?.invoke(scope)
            is RichTextBlockType.Table -> {
                val onTableChange: (RichTextTable) -> Unit = { scope.change(listOf(block.copy(type = RichTextBlockType.Table(it)))) }
                val slot = slots.table
                if (slot != null) scope.slot(type.table, onTableChange)
                else DefaultTable(scope, type.table, onTableChange, blocksStyle.tableEditor)
            }
            is RichTextBlockType.Math -> {
                val slot = slots.math
                val formula = remember(type) { MathBlockInfo(type.latex) }
                if (slot != null) scope.slot(formula) { scope.change(listOf(block.copy(type = RichTextBlockType.Math(it)))) }
                else scope.DefaultContent()
            }
            is RichTextBlockType.CodeBlock -> {
                val slot = slots.codeBlockFor(type.language)
                val code = remember(embedded) { CodeBlockInfo(embedded.blocks.joinToString("\n") { it.text }, type.language) }
                if (slot != null) scope.slot(code) { scope.change(codeBlocksOf(it, type.language)) }
                else scope.DefaultContent()
            }
            else -> {
                val slot = slots.image
                val content = entries.firstOrNull()?.content as? ViewerContent.Image
                val linkUrl = block.spans.firstNotNullOfOrNull { it as? RichTextSpanMark.Link }?.url
                if (slot != null && content != null) {
                    val image = remember(content) { ImageBlockInfo(content.image, linkUrl?.takeIf(::canOpenLink)) }
                    scope.slot(image) { changed -> scope.change(listOf(block.withImage(changed))) }
                } else {
                    scope.DefaultContent()
                }
            }
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.withImage(image: RichTextSpanMark.Image): RichTextBlock =
    copy(spans = spans.map { if (it is RichTextSpanMark.Image) image.copy(range = it.range) else it })

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.withoutLinkOfImage(): RichTextBlock =
    if (type !is RichTextBlockType.Paragraph) this else copy(spans = spans.filter { it !is RichTextSpanMark.Link })

/** The table as a viewer draws it. A tap opens [editor], when there is one. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun DefaultTable(
    scope: EditorBlockScope,
    table: RichTextTable,
    onTableChange: (RichTextTable) -> Unit,
    editor: TableEditor?,
) {
    if (editor == null || !scope.isEditable) {
        scope.DefaultContent()
        return
    }
    var isOpen by remember { mutableStateOf(false) }
    val open = Modifier.clickable(interactionSource = null, indication = null, role = Role.Button) { isOpen = true }
    Box(open) { scope.DefaultContent() }
    if (isOpen) editor(table, onTableChange) { isOpen = false }
}
