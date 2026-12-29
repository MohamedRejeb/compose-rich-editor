package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.isSpecified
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
import com.mohamedrejeb.richeditor.utils.customMerge
import com.mohamedrejeb.richeditor.utils.unmerge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeSource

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

    // The selection when the edit began, if the new text takes its place.
    private val replacedSelection: TextRange? = state.selection.takeIf { state.withoutOuterSpaces(it) == range }

    // The content without the replaced text, and where the new one goes. Each new piece starts from it.
    private var gap: Gap? = null
    private var shownText: String? = null
    private var shownSource: String? = null

    internal val isActive: Boolean get() = state.suggestedEdit === this

    /** The scrolling of the editor, when the user has scrolled away from the caret. */
    internal val scrolledAway: ScrollState?
        get() = state.scrollState.takeIf { !it.isScrollInProgress && !state.isInView(state.selection.max) }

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
        end { if (isShown) state.history.commitSuggestedEdit(before) }
    }

    /**
     * Brings back the content and the selection from before the edit, and stops the rest of a text that is still
     * arriving. It leaves no undo step.
     */
    public fun reject() {
        if (!isActive) return
        end { if (isShown) state.restoreSnapshot(before) }
    }

    private inline fun end(finish: () -> Unit = {}) {
        isStreaming = false
        state.endSuggestedEdit()
        finish()
        // At the end, because the code of the app behind `suggestMarkdown` can run right in here.
        val stop = stopStream
        stopStream = null
        stop?.invoke()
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
        // The text to replace, or the place for the new one, is still selected, as it was when the user asked for the edit.
        // Later, a selection is the user's own.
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
            state.showParagraphsUnbuilt(it.paragraphs.map { paragraph -> paragraph.deepCopy() }, it.annotatedString)
        } ?: makeGap().also { gap = it }

        if (gap.target.replacesBlock(markdown, parsed)) state.richParagraphList[gap.index].type = DefaultParagraph()
        val paragraphs = gap.target.paragraphsOf(markdown, parsed)
        val headings = (paragraphs.map { it.headingStyle } + gap.headings).distinct() - HeadingStyle.Normal
        if (gap.target.replacesHeading(paragraphs.first())) state.richParagraphList[gap.index].applyHeadingStyle(HeadingStyle.Normal)
        state.insertParagraphs(newParagraphs = paragraphs, position = gap.position)
        // Nothing was inserted, so nothing was built.
        if (state.annotatedString === gap.annotatedString) state.updateRichParagraphList()
        val isLevelChanged = gap.restoreLevelsBelow()
        if (gap.fixHeadings(headings) || isLevelChanged) state.updateRichParagraphList()
        return gap.filledRange()
    }

    /**
     * The look of a heading is on its text. Text that got into a paragraph of another kind, such as the rest of a heading
     * that was split, or a heading in the middle of a line, takes the look of that paragraph.
     */
    private fun Gap.fixHeadings(headings: List<HeadingStyle>): Boolean {
        if (headings.isEmpty()) return false
        val list = state.richParagraphList
        var isChanged = false
        for (i in index..(list.lastIndex - (paragraphs.lastIndex - index)).coerceAtMost(list.lastIndex)) {
            val paragraph = list[i]
            if (paragraph.isDivider) continue
            if (paragraph.type is CodeBlock && paragraph.headingStyle != HeadingStyle.Normal) {
                paragraph.headingStyle = HeadingStyle.Normal
                isChanged = true
            }
            val style = paragraph.headingStyle.defaultSpanStyle
            for (span in paragraph.children) {
                val size = span.spanStyle.fontSize
                val old = headings.find { it.defaultSpanStyle.fontSize == size }
                if (size == style.fontSize || (old == null && size.isSpecified)) continue
                span.spanStyle = (if (old != null) span.spanStyle.unmerge(old.defaultSpanStyle) else span.spanStyle).customMerge(style)
                isChanged = true
            }
        }
        return isChanged
    }

    /**
     * Without the replaced items, the nested ones below moved up. They go back when the new items allow it.
     *
     * @return whether a level has changed
     */
    private fun Gap.restoreLevelsBelow(): Boolean {
        val list = state.richParagraphList
        var isChanged = false
        for ((i, level) in levelsBelow.withIndex()) {
            val below = list.size - countBelow + i
            val item = list.getOrNull(below)?.type as? ConfigurableListLevel ?: break
            val above = list.getOrNull(below - 1)?.type as? ConfigurableListLevel ?: break
            val restored = minOf(level, above.level + 1)
            if (restored <= item.level) continue
            item.level = restored
            isChanged = true
        }
        return isChanged
    }

    private fun makeGap(): Gap {
        val replacedText = state.annotatedString.text.substring(textRange.min, textRange.max)
        val list = state.richParagraphList
        val block = list.codeBlockGroups().find {
            state.paragraphStart(it.first) == textRange.min && state.paragraphEnd(it.last) == textRange.max
        }?.let { list[it.first].type.copy() }
        val replaced = list.filterIndexed { i, _ ->
            state.paragraphStart(i) <= textRange.max && state.paragraphEnd(i) >= textRange.min
        }
        // What several paragraphs do not have in common is not for the text that replaces them all.
        val headings = replaced.map { it.headingStyle }
        val heading = headings.distinct().singleOrNull() ?: HeadingStyle.Normal
        val paragraphStyle = replaced.map { it.paragraphStyle }.distinct().singleOrNull() ?: ParagraphStyle()
        val item = (replaced.first().type as? ConfigurableListLevel)?.let { replaced.first().type.copy() }
        val countBelow = list.lastIndex - list.indexOf(replaced.last())
        val levelsBelow = list.takeLast(countBelow).map { (it.type as? ConfigurableListLevel)?.level }.takeWhile { it != null }.filterNotNull()
        state.removeTextRange(textRange)
        // Not where the range began: the marker of an item can go too, and a line break beside a divider can stay.
        val position = if (textRange.collapsed) textRange.min else state.textFieldValue.selection.min
        val index = state.richParagraphList.indices.last { it == 0 || state.paragraphStart(it) <= position }
        // Without any text left, the document has forgotten that it was code.
        if (block != null && list[index].type is DefaultParagraph && list[index].isEmpty()) list[index].type = block
        val text = state.annotatedString.text
        val hasTextBefore = position > state.paragraphStart(index) + list[index].type.startText.length
        if (!hasTextBefore && !list[index].isDivider) {
            list[index].applyHeadingStyle(heading)
            list[index].paragraphStyle = paragraphStyle
        }
        val paragraphs = list.map { it.deepCopy() }
        val lengthBehind = (state.paragraphEnd(index) - position).coerceAtLeast(0)
        return Gap(
            paragraphs = paragraphs,
            annotatedString = state.annotatedString,
            position = position,
            index = index,
            hasTextBefore = hasTextBefore,
            lengthBehind = lengthBehind,
            headings = headings + paragraphs[index].headingStyle,
            countBelow = countBelow,
            levelsBelow = levelsBelow,
            target = SuggestedEditTarget(
                paragraphs = paragraphs,
                index = index,
                hasTextBefore = hasTextBefore,
                hasTextBehind = lengthBehind > 0,
                charBefore = text.getOrNull(position - 1),
                charBehind = text.getOrNull(position),
                replacedText = replacedText,
                outerListDepth = state.richParagraphList[index].outerListDepth,
                item = list[index].type as? ConfigurableListLevel ?: item as? ConfigurableListLevel,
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
        val annotatedString: AnnotatedString,
        val position: Int,
        /** The paragraph that [position] is in. */
        val index: Int,
        val hasTextBefore: Boolean,
        /** How much of that paragraph is behind [position]. */
        val lengthBehind: Int,
        /** What the paragraphs were that the text around the new one comes from. */
        val headings: List<HeadingStyle>,
        /** How many paragraphs are below the replaced ones, and the levels of the list items right there. */
        val countBelow: Int,
        val levelsBelow: List<Int>,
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

/** Whether the line with [offset] is in the part of the editor that its own scrolling shows. */
private fun RichTextState.isInView(offset: Int): Boolean {
    val layout = textLayoutResult ?: return true
    // A layout that is not up to date yet says nothing, and one line can only scroll sideways.
    if (layout.lineCount == 1 || offset > layout.layoutInput.text.length || scrollState.viewportSize == 0) return true
    val line = layout.getLineForOffset(offset)
    val top = scrollState.value
    return layout.getLineBottom(line) > top && layout.getLineTop(line) < top + scrollState.viewportSize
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
    if (start == end) {
        // Nothing to replace. An empty paragraph in the range is the place for the text, which can't go in front of a marker.
        val emptyLine = richParagraphList.indices.firstOrNull {
            val textStart = paragraphStart(it) + richParagraphList[it].type.startText.length
            textStart == paragraphEnd(it) && textStart in whole.min..whole.max
        }
        return TextRange(behindMarker(emptyLine?.let(::paragraphEnd) ?: whole.min))
    }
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
    // Nothing but the marker of an empty item is in the range when the end is the smaller one.
    return TextRange(newStart, maxOf(newStart, end))
}

private fun RichTextState.behindMarker(offset: Int): Int {
    val index = richParagraphList.indices.last { it == 0 || paragraphStart(it) <= offset }
    return maxOf(offset, paragraphStart(index) + richParagraphList[index].type.startText.length)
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

/** How long the layout of a text takes, compared with making it, when there are no frames to measure it with. */
private const val AssumedLayoutTime = 3

/** A frame without much to do takes no longer than this. */
private val ShortFrame = 17.milliseconds

/** Waits for the frame that lays out what was just changed, and returns how much longer than a short one it took. */
private suspend fun MonotonicFrameClock.timeOfNextLayout(): Duration {
    val layoutFrame = withFrameNanos { it }
    val nextFrame = withFrameNanos { it }
    return ((nextFrame - layoutFrame).nanoseconds - ShortFrame).coerceAtLeast(Duration.ZERO)
}

/**
 * Runs [block], which changes the text and waits for its layout. A text field scrolls back to the caret when its text
 * grows. When the user has scrolled away from the caret, this holds the scrolling until [block] is done.
 */
private suspend fun <T> RichTextSuggestedEdit.keepingScroll(block: suspend () -> T): T = coroutineScope {
    val holding = scrolledAway?.let { scroll ->
        // The text field scrolls with a lower priority, and a finger ends this.
        launch(start = CoroutineStart.UNDISPATCHED) { scroll.scroll(MutatePriority.UserInput) { awaitCancellation() } }
    }
    try {
        block()
    } finally {
        holding?.cancel()
    }
}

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
                    val frames = currentCoroutineContext()[MonotonicFrameClock]
                    for (unit in added) {
                        val start = TimeSource.Monotonic.markNow()
                        val pause = keepingScroll {
                            showUnfinished()
                            val shownAfter = start.elapsedNow()
                            if (frames == null) delay(PieceInterval)
                            (shownAfter + (frames?.timeOfNextLayout() ?: (shownAfter * AssumedLayoutTime))) * 3
                        }
                        delay(maxOf(PieceInterval - start.elapsedNow(), pause))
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
                    if (isActive) failure = e
                    // The text was accepted or rejected. How the flow takes that, such as a closed connection, is no failure.
                    else throw e as? CancellationException ?: CancellationException("The text is not needed any more", e)
                } finally {
                    // What is not shown yet is shown at the end.
                    showing.cancel()
                }
            }
            stopStream = { reading.cancel() }
        }
        // When the app changes the text itself, that ends the edit first. Its code behind this call waits for the change.
        if (!isActive) yield()
        failure?.let { throw it }
        if (scrolledAway != null) keepingScroll {
            finish(isWhole)
            // Long enough for the layout. Frames can stop when the app is in the background.
            delay(PieceInterval)
        }
    } finally {
        finish(isWhole)
    }
}
