package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.model.history.PendingEdit
import com.mohamedrejeb.richeditor.model.history.RichTextSnapshot
import com.mohamedrejeb.richeditor.model.history.deepCopy
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.codeBlockGroups
import com.mohamedrejeb.richeditor.paragraph.isDivider
import com.mohamedrejeb.richeditor.paragraph.outerListDepth
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.paragraph.type.ParagraphType.Companion.startText
import com.mohamedrejeb.richeditor.parser.markdown.completeMarkdown
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

/**
 * New text in the editor that the user has not accepted or rejected yet, such as a paragraph that an AI model wrote
 * again. It is made by [RichTextState.suggestMarkdown], and [RichTextState.suggestedEdit] is the current one.
 *
 * It ends with [accept] or [reject], and then it changes nothing any more.
 */
@ExperimentalRichTextApi
@Stable
public class RichTextSuggestedEdit internal constructor(
    private val state: RichTextState,
    range: TextRange,
    isStreaming: Boolean,
) {
    /** What the new text replaces. It is one empty paragraph when the text is only added. */
    public val originalDocument: RichTextDocument = state.toRichTextDocument(range)

    /** The Markdown so far, exactly as it was received. */
    public var markdown: String by mutableStateOf("")
        private set

    /** Whether more text is expected. The user can't change the text of the editor until this is false. */
    public var isStreaming: Boolean by mutableStateOf(isStreaming)
        private set

    /**
     * Where the new text is in [RichTextState.annotatedString]. Until the first of it can be shown, this is the text
     * that it will replace.
     */
    public var textRange: TextRange by mutableStateOf(range)
        private set

    /** Whether the new text is in the editor, and not still the original one. */
    internal var isShown: Boolean by mutableStateOf(false)
        private set

    /** Set while the text comes from a flow, to stop reading it. */
    internal var stopStream: (() -> Unit)? = null

    /** The whole content from before, which [reject] and undo bring back. */
    internal val before: RichTextSnapshot = state.history.captureForCommit(timestampMs = 0)

    // The selection when the edit began, if that is what the new text replaces.
    private val replacedSelection: TextRange? =
        state.selection.takeIf { !it.collapsed && state.withoutOuterSpaces(it) == range }

    // The content without the replaced text, and where the new one goes. Each new piece starts from it.
    private var gap: Gap? = null
    private var shownText: String? = null
    private var shownSource: String? = null

    internal val isActive: Boolean get() = state.suggestedEdit === this

    internal val pendingEdit = object : PendingEdit {
        override fun undo() = reject()
        override fun dismiss() = end()
    }

    /**
     * Keeps the new text. The whole edit is one undo step, however many pieces it came in. While the text is still
     * arriving, this keeps what is shown and stops the rest.
     */
    public fun accept() {
        if (!isActive) return
        end()
        if (isShown) state.history.commitSuggestedEdit(before)
    }

    /**
     * Brings back the content and the selection from before the edit, and stops the rest of a text that is still
     * arriving. It leaves no undo step.
     */
    public fun reject() {
        if (!isActive) return
        end()
        if (isShown) state.restoreSnapshot(before)
    }

    private fun end() {
        isStreaming = false
        state.endSuggestedEdit()
        stopStream?.invoke()
        stopStream = null
    }

    internal fun append(chunk: String) {
        if (isActive) markdown += chunk
    }

    /** Shows the text so far the way it will most likely look, without the characters that only start something. */
    internal fun showUnfinished() {
        if (isActive) show(completeMarkdown(markdown).text)
    }

    /**
     * No more text comes. [isWhole] is false when it was cut off: then what is shown stays as it is, because a `**`
     * without its end would become text.
     */
    internal fun finish(isWhole: Boolean) {
        if (!isActive) return
        try {
            if (isWhole) show(markdown) else showUnfinished()
        } finally {
            isStreaming = false
            stopStream = null
        }
        if (!isShown) end()
    }

    /** Shows [text], which is the text so far or what it will most likely be. */
    private fun show(text: String) {
        // Code is shown as it was received, and not as what it will be in Markdown.
        val source = if (gap?.target?.isCode == false) text else markdown
        if (text == shownText && source == shownSource) return
        shownText = text
        shownSource = source
        val parsed = state.admit(state.paragraphsOfMarkdown(text))
        // Code can be something that is nothing in Markdown, such as an HTML comment.
        val hasContent = if (state.isCode(textRange)) text.isNotBlank()
        else parsed.any { it.isNotEmpty() || it.isDivider || it.unknownBlock != null || it.type is CodeBlock }
        // The original text stays until there is something to put in its place.
        if (!hasContent && !isShown) return

        val oldRange = textRange
        val oldSelection = state.selection
        // The text to replace is still selected, as it was when the user asked for the edit. Later, a selection is the user's own.
        val isReplaced = !isShown && oldSelection == replacedSelection
        val startBehind = if (oldSelection.start > oldRange.max) state.placeOf(oldSelection.start) else null
        val endBehind = if (oldSelection.end > oldRange.max) state.placeOf(oldSelection.end) else null
        val newRange = state.changeForSuggestedEdit { fillGap(parsed) }
        textRange = newRange
        isShown = true
        state.selection =
            if (isReplaced) TextRange(newRange.max)
            else TextRange(
                start = startBehind?.let(state::offsetOf) ?: oldSelection.start.movedWith(oldRange, newRange),
                end = endBehind?.let(state::offsetOf) ?: oldSelection.end.movedWith(oldRange, newRange),
            )
    }

    /** Puts the text so far, which is [parsed] as Markdown, where the replaced text was, and returns the range they take. */
    private fun fillGap(parsed: List<RichParagraph>): TextRange {
        val gap = gap?.also {
            state.updateRichParagraphList(
                newRichParagraphList = it.paragraphs.map { paragraph -> paragraph.deepCopy() },
                newSelection = TextRange(it.position),
            )
        } ?: makeGap().also { gap = it }

        if (gap.target.replacesBlock(markdown, parsed)) state.richParagraphList[gap.index].type = DefaultParagraph()
        val paragraphs = gap.target.paragraphsOf(markdown, parsed)
        state.insertParagraphs(newParagraphs = paragraphs, position = gap.position)
        return gap.filledRange()
    }

    private fun makeGap(): Gap {
        val replacedText = state.annotatedString.text.substring(textRange.min, textRange.max)
        val list = state.richParagraphList
        val block = list.codeBlockGroups().find {
            state.paragraphStart(it.first) == textRange.min && state.paragraphEnd(it.last) == textRange.max
        }?.let { list[it.first].type.copy() }
        state.removeTextRange(textRange)
        // Not where the range began: the marker of an item can go too, and a line break beside a divider can stay.
        val position = if (textRange.collapsed) textRange.min else state.textFieldValue.selection.min
        val index = state.richParagraphList.indices.last { it == 0 || state.paragraphStart(it) <= position }
        // Without any text left, the document has forgotten that it was code.
        if (block != null && list[index].type is DefaultParagraph && list[index].isEmpty()) list[index].type = block
        val text = state.annotatedString.text
        val paragraphs = state.richParagraphList.map { it.deepCopy() }
        val hasTextBefore = position > state.paragraphStart(index) + paragraphs[index].type.startText.length
        val lengthBehind = (state.paragraphEnd(index) - position).coerceAtLeast(0)
        return Gap(
            paragraphs = paragraphs,
            position = position,
            index = index,
            hasTextBefore = hasTextBefore,
            lengthBehind = lengthBehind,
            target = SuggestedEditTarget(
                paragraphs = paragraphs,
                index = index,
                hasTextBefore = hasTextBefore,
                hasTextBehind = lengthBehind > 0,
                charBefore = text.getOrNull(position - 1),
                charBehind = text.getOrNull(position),
                replacedText = replacedText,
                outerListDepth = state.richParagraphList[index].outerListDepth,
            ),
        )
    }

    /**
     * The new range is counted from the paragraphs around it and not from the length of the text, because an edit can
     * change the numbers of the list items below.
     */
    private fun Gap.filledRange(): TextRange {
        val list = state.richParagraphList
        var last = list.lastIndex - (paragraphs.lastIndex - index)
        var end = state.paragraphEnd(last.coerceIn(list.indices)) - lengthBehind
        // The text behind can have got a paragraph of its own.
        while (last > index && end <= state.paragraphStart(last) + list[last].type.startText.length && lengthBehind > 0) {
            last--
            end = state.paragraphEnd(last)
        }
        val first = list[index.coerceIn(list.indices)]
        // A list marker that came with the new text is a part of it.
        val start = if (!hasTextBefore && first.type.startText != paragraphs[index].type.startText) state.paragraphStart(index) else position
        return TextRange(start, end.coerceIn(start, state.annotatedString.text.length))
    }

    private class Gap(
        val paragraphs: List<RichParagraph>,
        val position: Int,
        /** The paragraph that [position] is in. */
        val index: Int,
        val hasTextBefore: Boolean,
        /** How much of that paragraph is behind [position]. */
        val lengthBehind: Int,
        val target: SuggestedEditTarget,
    )
}

/** Where an offset up to the end of [old] goes when the text there is replaced by the one in [new]. At its end, the caret follows it. */
private fun Int.movedWith(old: TextRange, new: TextRange): Int = when {
    this >= old.max -> new.max
    this <= old.min -> this
    else -> minOf(this, new.max)
}

/**
 * A place behind the new text, counted from the end of the document and of its paragraph, because an edit can change the
 * numbers of the list items below.
 */
private class PlaceBehind(
    val paragraphsBelow: Int,
    /** How much of the paragraph is behind the place, or null for its very start, in front of a marker. */
    val lengthBehind: Int?,
)

private fun RichTextState.placeOf(offset: Int): PlaceBehind {
    val index = richParagraphList.indices.last { it == 0 || paragraphStart(it) <= offset }
    return PlaceBehind(richParagraphList.lastIndex - index, (paragraphEnd(index) - offset).takeIf { offset > paragraphStart(index) })
}

private fun RichTextState.offsetOf(place: PlaceBehind): Int {
    val index = (richParagraphList.lastIndex - place.paragraphsBelow).coerceAtLeast(0)
    val offset = if (place.lengthBehind == null) paragraphStart(index) else paragraphEnd(index) - place.lengthBehind
    return offset.coerceIn(0, annotatedString.text.length)
}

private fun RichTextState.paragraphStart(index: Int): Int =
    richParagraphList[index].type.startRichSpan.textRange.min

private fun RichTextState.paragraphEnd(index: Int): Int =
    paragraphStart(index) + paragraphLength(richParagraphList[index])

/**
 * This range without spaces and line breaks at its edges, so that the text around it does not join the new text. A
 * selection of whole lines often ends at the start of the next one, and one of a word can have the space behind it. The
 * indentation of code stays in the range, because the new text brings its own.
 */
internal fun RichTextState.withoutOuterSpaces(range: TextRange): TextRange {
    val text = annotatedString.text
    val whole = TextRange(range.min.coerceIn(0, text.length), range.max.coerceIn(0, text.length))
    val start = whole.min
    var end = whole.max
    // A list marker is no text of its own.
    val lastIndex = richParagraphList.indices.lastOrNull { paragraphStart(it) < end } ?: 0
    val lastStart = paragraphStart(lastIndex)
    if (start < lastStart && end <= lastStart + richParagraphList[lastIndex].type.startText.length) end = lastStart
    while (end > start && text[end - 1].isWhitespace()) end--
    if (start == end) return whole
    val textStart = (start until end).first { !text[it].isWhitespace() }
    val firstIndex = richParagraphList.indices.last { it == 0 || paragraphStart(it) <= textStart }
    val firstStart = paragraphStart(firstIndex)
    val type = richParagraphList[firstIndex].type
    val newStart = when {
        type is CodeBlock -> maxOf(start, firstStart)
        // Without its marker the item would leave the list. Several whole items can become something else.
        type is ConfigurableListLevel && end <= paragraphEnd(firstIndex) -> maxOf(textStart, firstStart + type.startText.length)
        else -> textStart
    }
    return TextRange(minOf(newStart, end), end)
}

/** Whether [range] is code, and not a whole table or formula, which can become something else. */
private fun RichTextState.isCode(range: TextRange): Boolean {
    val group = richParagraphList.codeBlockGroups().find {
        paragraphStart(it.first) <= range.min && range.max <= paragraphEnd(it.last)
    } ?: return false
    val isSource = (richParagraphList[group.first].type as? CodeBlock)?.source != null
    return !isSource || range.min > paragraphStart(group.first) || range.max < paragraphEnd(group.last)
}

/** The least time between two pieces that are shown. Each one builds the document and its layout again. */
private val PieceInterval = 50.milliseconds

/**
 * Shows [chunks] as they arrive, but not each one for itself when they come fast, so that the app has time to draw and to
 * react in between. Returns when the flow or [this] edit ends.
 */
@OptIn(ExperimentalRichTextApi::class)
internal suspend fun RichTextSuggestedEdit.showAll(chunks: Flow<String>) {
    var isWhole = false
    try {
        var failure: Throwable? = null
        coroutineScope {
            val reading = launch {
                // Pieces that arrive while the text is shown are shown together.
                val added = Channel<Unit>(Channel.CONFLATED)
                val showing = launch {
                    for (unit in added) {
                        val duration = measureTime { showUnfinished() }
                        delay(maxOf(PieceInterval, duration * 3))
                    }
                }
                try {
                    chunks.collect { chunk ->
                        append(chunk)
                        added.trySend(Unit)
                    }
                    isWhole = true
                } catch (e: Throwable) {
                    // A timeout in the flow is a cancellation too, which would end this coroutine without a word.
                    if (isActive) failure = e else throw e
                } finally {
                    // What is not shown yet is shown at the end.
                    showing.cancel()
                }
            }
            stopStream = { reading.cancel() }
        }
        failure?.let { throw it }
    } finally {
        finish(isWhole)
    }
}
