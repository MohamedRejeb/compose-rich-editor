package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.paragraph.itemInSameQuote
import com.mohamedrejeb.richeditor.paragraph.itemTextIndent
import com.mohamedrejeb.richeditor.paragraph.readSourcesWith
import com.mohamedrejeb.richeditor.paragraph.updateListItemBlocks
import com.mohamedrejeb.richeditor.paragraph.listIndent
import com.mohamedrejeb.richeditor.paragraph.depthInItem
import com.mohamedrejeb.richeditor.paragraph.isLineBreakLine
import com.mohamedrejeb.richeditor.paragraph.nesting
import com.mohamedrejeb.richeditor.paragraph.nestingAsItem
import com.mohamedrejeb.richeditor.paragraph.openListDepth
import com.mohamedrejeb.richeditor.paragraph.isQuoteEdge
import com.mohamedrejeb.richeditor.paragraph.quoteSpanStyle
import com.mohamedrejeb.richeditor.paragraph.joinQuote
import com.mohamedrejeb.richeditor.paragraph.dividerParagraph
import com.mohamedrejeb.richeditor.paragraph.isDivider
import com.mohamedrejeb.richeditor.paragraph.movedBy
import com.mohamedrejeb.richeditor.paragraph.next
import com.mohamedrejeb.richeditor.paragraph.removeDividers
import com.mohamedrejeb.richeditor.paragraph.separateDividers
import com.mohamedrejeb.richeditor.paragraph.needsSeparateDividers
import com.mohamedrejeb.richeditor.paragraph.withSeparatedDividers
import com.mohamedrejeb.richeditor.paragraph.startsQuote
import com.mohamedrejeb.richeditor.paragraph.quoteIndent
import com.mohamedrejeb.richeditor.paragraph.indentedBy
import com.mohamedrejeb.richeditor.paragraph.renderQuotes
import com.mohamedrejeb.richeditor.paragraph.RenderedQuote
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.annotation.InternalRichTextApi
import androidx.compose.ui.util.fastCoerceAtLeast
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.util.fastForEachReversed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.QuoteCounters
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.model.history.CommitTrigger
import com.mohamedrejeb.richeditor.model.history.RichTextHistory
import com.mohamedrejeb.richeditor.model.history.RichTextHistoryHost
import com.mohamedrejeb.richeditor.model.history.RichTextSnapshot
import com.mohamedrejeb.richeditor.model.history.deepCopy
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import com.mohamedrejeb.richeditor.model.trigger.TriggerQuery
import com.mohamedrejeb.richeditor.model.trigger.detectActiveTrigger
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.asCodeLinesOf
import com.mohamedrejeb.richeditor.paragraph.baseSpanStyle
import com.mohamedrejeb.richeditor.paragraph.codeBlockEdgeStyle
import com.mohamedrejeb.richeditor.paragraph.passUnknownBlockTo
import com.mohamedrejeb.richeditor.paragraph.restoreUnknownBlocks
import com.mohamedrejeb.richeditor.paragraph.saveUnknownBlocks
import com.mohamedrejeb.richeditor.paragraph.takeUnknownBlockOf
import com.mohamedrejeb.richeditor.paragraph.withReadSources
import com.mohamedrejeb.richeditor.paragraph.isOutsideOf
import com.mohamedrejeb.richeditor.paragraph.joinListItemsOf
import com.mohamedrejeb.richeditor.paragraph.leaveList
import com.mohamedrejeb.richeditor.paragraph.outerListDepth
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.type.*
import com.mohamedrejeb.richeditor.platform.currentPlatform
import com.mohamedrejeb.richeditor.paragraph.type.ParagraphType.Companion.startText
import com.mohamedrejeb.richeditor.parser.html.RichTextStateHtmlParser
import com.mohamedrejeb.richeditor.parser.markdown.RichTextStateMarkdownParser
import com.mohamedrejeb.richeditor.utils.*
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.reflect.KClass
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** In sp. */
private const val MarkerWidthTolerance = 0.01f

private val RichTextStateHistoryClockStart = kotlin.time.TimeSource.Monotonic.markNow()

// Window after a physical key press during which a caret step is treated as
// keyboard navigation rather than an IME batch edit (#779), and a selection change
// as the keyboard's rather than a gesture's.
private const val PhysicalKeyNavigationWindowMs = 300L

// Window after an IME edit during which a caret step over a paragraph separator
// is treated as the follow-up of a split suggestion-pick batch (#779).
private const val ImeEditFollowUpWindowMs = 300L

// Window after a pointer press during which a caret step over a paragraph separator is
// treated as the press's own caret placement rather than an IME batch edit (#779).
private const val PressCaretWindowMs = 300L

/**
 * Keeps a selection gesture live across Android's press Cancel at long-press start
 * and short mid-drag pauses.
 */
private val SelectionGestureGrace = 1.seconds

/**
 * A pointer position older than this must not clamp: handle drags never cross the
 * editor node and leave the observed position stale.
 */
private val SelectionGesturePointerFreshness = 500.milliseconds

@Composable
public fun rememberRichTextState(
    historyLimit: Int = 100,
    coalesceWindowMs: Long = 500L,
): RichTextState {
    return rememberSaveable(saver = RichTextState.Saver) {
        RichTextState(historyLimit = historyLimit, coalesceWindowMs = coalesceWindowMs)
    }
}

/**
 * Creates and remembers a [RichTextState] that starts with content.
 *
 * [initialContent] runs on the new state, before the first composition uses it. Call
 * whichever setter matches the content: [RichTextState.setText], [RichTextState.setHtml],
 * [RichTextState.setMarkdown] or [RichTextState.setRichTextDocument].
 *
 * ```
 * val state = rememberRichTextState { setHtml(html) }
 * ```
 *
 * The block is an initializer, not a binding: it does not run again when the values it reads
 * change. To replace the content later, call the setter on the state.
 *
 * When the state is restored from saved instance state, such as after a rotation on Android, the
 * block runs on the new state first. What it sets up stays, such as [RichTextState.config], and
 * its content is replaced by the saved content.
 *
 * What the block does is the starting point of the undo history, not a step in it.
 */
@ExperimentalRichTextApi
@Composable
public fun rememberRichTextState(
    historyLimit: Int = 100,
    coalesceWindowMs: Long = 500L,
    initialContent: RichTextState.() -> Unit,
): RichTextState {
    fun newState() =
        RichTextState(historyLimit = historyLimit, coalesceWindowMs = coalesceWindowMs).apply {
            initialContent()
            history.onProgrammaticReplace()
        }
    // Only the first composition restores, so its block is the one to keep.
    val saver = remember { RichTextState.saverFor(::newState) }
    return rememberSaveable(saver = saver, init = ::newState)
}

@OptIn(ExperimentalRichTextApi::class)
public class RichTextState internal constructor(
    initialRichParagraphList: List<RichParagraph>,
    historyLimit: Int = 100,
    coalesceWindowMs: Long = 500L,
) {
    public constructor(
        historyLimit: Int = 100,
        coalesceWindowMs: Long = 500L,
    ) : this(listOf(RichParagraph()), historyLimit, coalesceWindowMs)

    /**
     * Undo/redo history for this editor. Snapshots the full rich-text tree
     * (paragraphs, spans, list prefixes, selection, staged styles) and overrides
     * `BasicTextField`'s native undo so rich content never desyncs from plain text.
     */
    public val history: RichTextHistory = RichTextHistory(
        host = HistoryHostImpl(),
        limit = historyLimit,
        coalesceWindowMs = coalesceWindowMs,
    )

    /**
     * When true, mutating entry points skip history capture. Used while restoring a
     * snapshot (so the restore itself is not recorded) and as a public opt-out for
     * internal replays.
     */
    private var suppressHistoryRecording: Boolean = false

    /**
     * Re-entrancy guard: prevents inner public-API calls from recording their own
     * history entries when they happen inside an outer public call that is already
     * recording.
     */
    private var historyRecordingDepth: Int = 0

    /**
     * When true, [onPreviewKeyEvent] does not intercept `Ctrl/Cmd+Z/Y`. Controlled
     * by `BasicRichTextEditor`'s `undoBehavior` parameter.
     */
    internal var suppressUndoShortcuts: Boolean = false

    internal val richParagraphList = mutableStateListOf<RichParagraph>()

    /**
     * Computed view over [textFieldState] and [annotatedString], not a separate stored
     * value. [pendingTextDuringSync] / [pendingSelectionDuringSync] take precedence so a
     * read taken mid-[setTextFieldStateFromValue] replay (while [skipTextFieldStateSync]
     * defers the real write) still sees the intended result. The text fallback reads
     * [annotatedString] rather than [textFieldState] directly: every text-changing
     * [setTextFieldStateFromValue] call is preceded by a tree rebuild that keeps it
     * unconditionally current, so it always stays in bounds for whatever selection
     * [pendingSelectionDuringSync] may still be holding once [pendingTextDuringSync]
     * itself has been cleared. Selection-only writes (no text change) don't rebuild the
     * tree, but don't need to: [annotatedString] is already current for them too.
     */
    internal val textFieldValue: TextFieldValue
        get() {
            val text = pendingTextDuringSync ?: annotatedString.text
            val selection = pendingSelectionDuringSync ?: textFieldState.selection
            return TextFieldValue(
                text = text,
                selection = selection,
                composition = textFieldState.composition,
            )
        }

    internal val textFieldState: TextFieldState =
        TextFieldState(initialText = "", initialSelection = TextRange.Zero)

    /**
     * Scroll position of the editor's internal text area. Hoisted so span overlays and
     * app code can observe and control the editor's own scrolling.
     */
    public val scrollState: ScrollState = ScrollState(initial = 0)

    /**
     * When true, [setTextFieldStateFromValue] skips the textFieldState.edit call. Set by the
     * editor's InputTransformation while it replays a user edit: the BTF2 buffer is already
     * canonical there and a nested edit would re-enter the transformation.
     * While suppressed, [pendingTextDuringSync] and [pendingSelectionDuringSync] record the
     * intended values so consecutive primitives inside one applyChange see each other's
     * results and the InputTransformation tail can reconcile the buffer.
     */
    internal var skipTextFieldStateSync: Boolean = false

    internal var pendingTextDuringSync: String? = null

    internal var pendingSelectionDuringSync: TextRange? = null

    /**
     * When true, the editor's InputTransformation returns early without calling
     * applyChangeList. Set around every programmatic textFieldState.edit so the write is not
     * re-interpreted as user input, which would corrupt richParagraphList by routing a
     * wholesale text swap through the primitives.
     */
    internal var isApplyingProgrammaticSync: Boolean = false

    /**
     * The lengths of the last texts that code set on web. Compose hands each to the browser, which moves its own caret to
     * the end, but the selection only when it is another one than before. Then the browser reports its caret, sometimes
     * after the next text is set.
     */
    internal val browserCaretJumps = ArrayDeque<Int>()

    /**
     * Whether [buffer] holds nothing but the caret at the end that the browser reports for one of [browserCaretJumps],
     * where nobody has put it. It comes as a change of the text to the same text. A selection by the user does not,
     * unless a phone keyboard moves the caret, so each text counts once.
     */
    @OptIn(ExperimentalFoundationApi::class)
    internal fun isBrowserCaretJump(buffer: TextFieldBuffer): Boolean {
        if (browserCaretJumps.isEmpty()) return false
        val jump =
            if (buffer.changes.changeCount > 0 && buffer.selection.collapsed &&
                buffer.asCharSequence().contentEquals(buffer.originalText)
            )
                // A caret behind a text that has become shorter is moved to its end.
                browserCaretJumps.indexOfFirst { it.coerceAtMost(buffer.length) == buffer.selection.end }
            else
                -1
        // The reports come in order, so none is left for the texts before this one.
        if (jump < 0) browserCaretJumps.clear() else repeat(jump + 1) { browserCaretJumps.removeFirst() }
        return jump >= 0
    }

    internal fun expectBrowserCaretJump(textLength: Int) {
        // Nothing is reported while the editor has no focus, so only the last few are kept.
        if (browserCaretJumps.size == 8) browserCaretJumps.removeFirst()
        browserCaretJumps.addLast(textLength)
    }

    internal fun setTextFieldStateFromValue(text: String, selection: TextRange) {
        if (skipTextFieldStateSync) {
            pendingTextDuringSync = text
            pendingSelectionDuringSync = selection
            return
        }
        pendingTextDuringSync = null
        pendingSelectionDuringSync = null
        val currentText = textFieldState.text.toString()
        val currentSelection = textFieldState.selection
        if (currentText == text && currentSelection == selection) return
        if (currentPlatform.isWeb && currentText != text) expectBrowserCaretJump(textLength = text.length)
        val previous = isApplyingProgrammaticSync
        isApplyingProgrammaticSync = true
        try {
            textFieldState.edit {
                if (asCharSequence().toString() != text) {
                    replace(0, length, text)
                }
                if (this.selection != selection) {
                    this.selection = selection
                }
            }
        } finally {
            isApplyingProgrammaticSync = previous
        }
        // The library's RichTextHistory is the only undo authority; BTF2's internal stack
        // must never accumulate entries it could replay outside our model. Gated on
        // suppressUndoShortcuts: when UndoBehavior.Disabled, the native stack is the
        // documented fallback for Ctrl/Cmd+Z and must survive programmatic writes like a
        // selection move; when Enabled, onPreviewKeyEvent already makes it unreachable, so
        // clearing here is defense in depth only.
        if (!suppressUndoShortcuts) {
            @OptIn(ExperimentalFoundationApi::class)
            textFieldState.undoState.clearHistory()
        }
    }

    internal val inlineContentMap = mutableStateMapOf<String, InlineTextContent>()
    internal val usedInlineContentMapKeys = mutableSetOf<String>()

    /**
     * Measured pixel widths (in `sp`) of list-prefix strings ("• ", "1. ", "10. ", etc.),
     * captured by [adjustRichParagraphLayout] after each text layout. Used to pre-populate
     * `startTextWidth` on freshly-created [ConfigurableStartTextWidth] paragraph types
     * before the first paint, so toggle-list, setMarkdown, setHtml, and paste paths render
     * the correct `TextIndent` on the very first frame instead of relying on the
     * onTextLayout self-correction (which causes a one-frame "indent jump" flicker).
     */
    internal val startTextWidthCache: MutableMap<String, TextUnit> = mutableMapOf()

    /**
     * Pending HTML from clipboard, set by platform clipboard managers during [getClipEntry].
     * Consumed by [onTextFieldValueChange] on the next text addition (paste).
     */
    internal var pendingClipboardHtml: String? = null

    /**
     * The plain text of the same clipboard content as [pendingClipboardHtml], stashed by the
     * platform clipboard managers. It is what the platform inserts on paste, so the next
     * text change can be recognized as a paste structurally instead of by length growth.
     */
    internal var pendingClipboardPlainText: String? = null

    /**
     * The last non-collapsed selection, for clipboard writes that find the selection already
     * collapsed. User edits record it before they apply, see [applyChangeList]; the selection
     * observer records it for the changes that are not user edits.
     */
    internal var lastNonCollapsedSelection: TextRange = TextRange.Zero

    /**
     * Returns the best available selection for copy operations.
     * Prefers the current selection if it's non-collapsed, otherwise falls back
     * to [lastNonCollapsedSelection]. Returns null if neither is usable.
     */
    internal val copySelection: TextRange?
        get() {
            if (!selection.collapsed) return selection
            if (!lastNonCollapsedSelection.collapsed) return lastNonCollapsedSelection
            return null
        }

    /**
     * What the last user edit removed, when it deleted exactly the selection: BTF2 cuts that
     * way and writes the clipboard after the model has dropped the content.
     */
    internal var pendingCutContent: RichTextState? = null

    /**
     * The content a clipboard write should carry: what a cut just removed, otherwise the
     * [copySelection]. Null when there is neither.
     */
    internal fun takeClipboardContent(): RichTextState? {
        val cutContent = pendingCutContent
        pendingCutContent = null
        if (cutContent != null && selection.collapsed) return cutContent

        val range = copySelection ?: return null
        return extractRangeState(range)
    }

    /**
     * Whether the text field is currently focused.
     * Updated by [BasicRichTextEditor] via [onFocusChanged].
     */
    internal var isFocused: Boolean = false

    internal fun onFocusChanged(focused: Boolean) {
        isFocused = focused
        if (!focused) restoreSelectionCollapsedByFocusLoss()
    }

    /**
     * The range a user selection change just collapsed to its end, the shape of the collapse
     * the text field makes when it loses focus (CMP-2569). A focus loss reports through
     * [onFocusChanged] in the same dispatch; the editor clears a range still pending a frame
     * later, since that collapse was the user's own. Only set under
     * [RichTextConfig.preserveSelectionOnFocusLoss].
     */
    internal var selectionCollapsedToEndFrom: TextRange? by mutableStateOf(null)

    internal fun noteUserSelectionChange(original: TextRange, current: TextRange, textChanged: Boolean) {
        if (!config.preserveSelectionOnFocusLoss) return
        val collapsedToEnd = !textChanged && !original.collapsed && current == TextRange(original.max)
        selectionCollapsedToEndFrom = if (collapsedToEnd) original else null
    }

    private fun restoreSelectionCollapsedByFocusLoss() {
        val lost = selectionCollapsedToEndFrom ?: return
        selectionCollapsedToEndFrom = null
        if (lost.max > textFieldState.text.length) return
        if (textFieldState.selection != TextRange(lost.max)) return
        setTextFieldStateFromValue(text = textFieldState.text.toString(), selection = lost)
    }

    /**
     * Set when the editor receives a copy, cut or paste shortcut key press. Key events only
     * reach the top layer, so the web clipboard handlers use it to tell a shortcut pressed in
     * the editor from one pressed in a dialog above it. Only right in time while the editor has
     * no text field of the browser, as when it is read-only: otherwise the key comes later than
     * the clipboard event.
     */
    internal var sawClipboardShortcutKey: Boolean = false

    /**
     * The annotated string representing the rich text.
     */
    public var annotatedString: AnnotatedString by mutableStateOf(AnnotatedString(text = ""))
        private set

    private val codeBlockTokenCache = CodeBlockTokenCache()

    /** The quoted paragraphs as located in [annotatedString]. Not part of the document. */
    internal var renderedQuotes: List<RenderedQuote> by mutableStateOf(emptyList())
        private set

    /** The code blocks as located in [annotatedString], with their token styles. Not part of the document. */
    internal var renderedCodeBlocks: List<RenderedCodeBlock> by mutableStateOf(emptyList())
        private set

    private fun updateRenderedBlocks() {
        renderedQuotes = renderQuotes(richParagraphList, annotatedString, config.quoteStyle) { it.itemTextIndent(config) }
        renderedCodeBlocks = renderCodeBlocks(
            richParagraphList,
            annotatedString,
            config.codeBlockColors,
            codeBlockTokenCache,
            config.codeBlockTokenizer,
            config.quoteStyle,
            listIndent = { it.listIndent(config) },
        )
    }

    private var highlightsState: List<RichTextHighlight> by mutableStateOf(emptyList())

    /**
     * Styles drawn over ranges of the text without being part of the document, for example the
     * matches of a find-in-text feature. The editor and the read-only rich text both render
     * them, on top of the text's own styles, and a later highlight wins over an earlier one
     * where they overlap.
     *
     * Highlights are presentation only: they are not exported by [toHtml], [toMarkdown],
     * [toText] or [toRichTextDocument], not copied to the clipboard, not recorded in the undo
     * [history], not reflected in [currentSpanStyle], and not kept by [copy] or the [Saver].
     *
     * Ranges are offsets in the current text of [annotatedString], where paragraphs are
     * separated by one character and list markers are part of the text. They do not follow
     * edits: assign a new list when the text changes. A range reaching past the end of the
     * text is clamped, and one that lies outside it is not drawn.
     *
     * Assign a new list to change the highlights and an empty list to clear them.
     */
    @ExperimentalRichTextApi
    public var highlights: List<RichTextHighlight>
        get() = highlightsState
        set(value) {
            highlightsState = value.toList()
        }

    /** What is drawn over the text: the mark of a suggested edit, then the [highlights] of the app. */
    internal val renderedHighlights: List<RichTextHighlight>
        get() {
            val edit = suggestedEdit?.takeIf { it.isShown } ?: return highlightsState
            return listOf(RichTextHighlight(edit.textRange, config.suggestedEditStyle)) + highlightsState
        }

    /**
     * The selection of the rich text.
     */
    public var selection: TextRange
        get() = textFieldState.selection
        set(value) {
            if (value.min < 0 || value.max > textFieldState.text.length) return
            if (textFieldState.selection == value) return
            // Routes through setTextFieldStateFromValue so skipTextFieldStateSync is honored:
            // a selection write during an InputTransformation replay (e.g. the paste branch)
            // must not nest a textFieldState.edit inside the in-flight edit.
            setTextFieldStateFromValue(text = textFieldState.text.toString(), selection = value)
            handleSelectionChanged(value)
        }

    public val composition: TextRange? get() = textFieldState.composition

    /**
     * The selection last processed by [handleSelectionChanged], or by a pass that already ran
     * the side effects itself: [updateTextFieldValue], [updateRichParagraphList] and
     * [restoreSnapshot] all write it so the observer's echo of their write is deduped away.
     * Needed because [textFieldState] is already updated before the handler runs, so the
     * previous value cannot be read from the state.
     */
    private var lastHandledSelection: TextRange = TextRange.Zero

    /**
     * The selection one observer tick before [lastHandledSelection]. [adjustGestureSelection]
     * needs the drag's previous range to tell the moving edge from the anchor, and the legacy
     * mirror can no longer serve as that memory now that it is refreshed on every tick.
     */
    private var selectionBeforeLastHandled: TextRange = TextRange.Zero

    /**
     * Unified handler for selection changes from any source. Every tick runs the full pass,
     * mid-drag ticks included: the toolbar state has to follow a drag as it moves, and on the
     * touch platforms a selection handle drag never delivers a gesture end that could catch it
     * up later. The #635 mask is the one thing a non-collapsed to non-collapsed gesture tick
     * leaves alone (see [runSelectionSideEffects]); [onSelectionGestureEnd] rebuilds it once
     * the pointer is up.
     *
     * This deliberately does not seal the pending undo group. The observer fires after every
     * keystroke (typing moves the selection), so a seal here would break typing coalescing;
     * the coalescer's caret-continuity rule already starts a new entry after a selection jump.
     */
    internal fun handleSelectionChanged(newSelection: TextRange, fromGestureObserver: Boolean = false) {
        if (lastHandledSelection == newSelection) return
        if (newSelection.min < 0 || newSelection.max > textFieldState.text.length) return

        // The IME half of #779. A drag never matches its collapsed one-step shape.
        if (
            fromGestureObserver &&
            isImeBoundarySpaceRefreshBtf2(
                previousSelection = lastHandledSelection,
                newSelection = newSelection,
            )
        ) {
            lastHandledSelection = newSelection
            lastObservedComposition = textFieldState.composition
            materializeBoundarySpace(boundary = newSelection.min - 1)
            return
        }
        pressCorrectedCaret = null
        lastObservedComposition = textFieldState.composition

        val previousSelection = lastHandledSelection
        val wasCollapsed = previousSelection.collapsed
        selectionBeforeLastHandled = previousSelection
        lastHandledSelection = newSelection

        // The paragraph-edge and pointer-line corrections for gesture selections (#730, #731).
        val adjusted = snapToAtomicSpans(
            range =
                if (fromGestureObserver)
                    adjustGestureSelection(newSelection, previousSelection)
                else
                    newSelection,
            previous = previousSelection,
        )
        if (adjusted != newSelection) {
            lastHandledSelection = adjusted
            setTextFieldStateFromValue(text = textFieldState.text.toString(), selection = adjusted)
        }
        val nowCollapsed = adjusted.collapsed

        // Covers the selection changes that are not user edits and so never reach the
        // pipeline, which records the range for the ones that are.
        if (!wasCollapsed)
            lastNonCollapsedSelection = previousSelection

        runSelectionSideEffects(
            selectionMaskChanged =
                if (fromGestureObserver)
                    wasCollapsed != nowCollapsed
                else
                    !wasCollapsed || !nowCollapsed
        )
    }

    /**
     * The derived-state tail of [handleSelectionChanged]: the #635 background mask, the staged
     * style bags, and the state the toolbar reads. Extracted so [onSelectionGestureEnd] can
     * rebuild the mask for the resting range; routing that through the handler would not work,
     * since it dedupes on [lastHandledSelection] and the resting selection is already recorded
     * there.
     *
     * @param selectionMaskChanged whether the transition can change the rendered mask.
     */
    private fun runSelectionSideEffects(selectionMaskChanged: Boolean) {
        // The annotatedString carries a selection-dependent mask that drops background colors
        // underneath the live selection, so a transition in or out of a non-collapsed selection
        // leaves the cached string stale (#635). The mask only changes the output when a span
        // has a background color; the OutputTransformation reads the annotatedString, so
        // rebuilding otherwise re-styles the output mid-gesture for an unchanged rendering
        // (#730, #731).
        if (selectionMaskChanged && treeHasBackgroundSpans())
            updateAnnotatedString(textFieldValue)

        // BTF1 parity: updateTextFieldValue cleared the staged bags on every pass, its
        // selection-only path included, so moving the caret discards styles staged for
        // text that was never typed.
        toAddSpanStyle = SpanStyle()
        toRemoveSpanStyle = SpanStyle()
        toAddRichSpanStyle = RichSpanStyle.Default
        toRemoveRichSpanStyleKClass = RichSpanStyle.Default::class

        updateCurrentSpanStyle()
        updateCurrentParagraphStyle()
        refreshActiveTriggerQuery()
    }

    // --- Triggers (mentions, hashtags, commands, ...) ---
    //
    // Triggers live on RichTextState (not on editor composables) so tokens
    // render correctly in read-only views and so programmatic insertion
    // works without a mounted editor.

    private val _triggers: MutableList<Trigger> = mutableStateListOf()

    /**
     * Registered triggers on this state. Use [registerTrigger] and [unregisterTrigger] to mutate.
     */
    @ExperimentalRichTextApi
    public val triggers: List<Trigger> get() = _triggers

    private var _activeTriggerQuery: TriggerQuery? by mutableStateOf(null)

    /**
     * Snapshot of the in-progress trigger query, or `null` if no trigger is active.
     *
     * Observed by suggestion UI composables (e.g. `TriggerSuggestions`) to know when to render
     * a popup, what trigger is active, what query text to match against, and where to anchor.
     *
     * Updated automatically after every text edit and selection change.
     */
    @ExperimentalRichTextApi
    public val activeTriggerQuery: TriggerQuery? get() = _activeTriggerQuery

    /**
     * Text range that was dismissed by [cancelActiveTrigger]. Used to suppress
     * immediate re-activation if the cursor is still within the dismissed range.
     */
    private var suppressedTriggerRange: TextRange? = null

    /**
     * Window-space position of the hosted [BasicTextField]. Captured via
     * [androidx.compose.ui.layout.onPlaced] on the editor's modifier
     * chain; used by suggestion popups to anchor relative to the caret in window coords.
     */
    internal var textFieldWindowPosition: Offset = Offset.Zero

    /**
     * Key handler installed by the currently-visible trigger suggestions popup.
     * Consulted by [onPreviewKeyEvent] before the editor's default behavior, so
     * ↑/↓/Enter/Esc can drive the popup instead of reaching the text field.
     */
    internal var triggerKeyHandler: ((KeyEvent) -> Boolean)? = null

    /**
     * Register a [trigger] on this state. Triggers that share a character with an already
     * registered trigger are rejected with [IllegalArgumentException] to keep detection deterministic.
     *
     * Registering a trigger with a previously used [Trigger.id] replaces the previous registration.
     */
    @ExperimentalRichTextApi
    public fun registerTrigger(trigger: Trigger) {
        val charCollision = _triggers.firstOrNull { it.char == trigger.char && it.id != trigger.id }
        require(charCollision == null) {
            "Trigger char '${trigger.char}' is already registered by trigger id='${charCollision?.id}'"
        }
        val existingIndex = _triggers.indexOfFirst { it.id == trigger.id }
        if (existingIndex >= 0) {
            // Remove + add instead of set() - Trigger's equals compares by id, so
            // list.set(i, trigger) may be a no-op under equality-tracking list
            // implementations even though the values differ.
            _triggers.removeAt(existingIndex)
            _triggers.add(existingIndex, trigger)
        } else {
            _triggers.add(trigger)
        }
    }

    /**
     * Remove the trigger registered under [id]. No-op if not registered.
     * If the currently active query belongs to [id], it is cleared.
     */
    @ExperimentalRichTextApi
    public fun unregisterTrigger(id: String) {
        _triggers.removeAll { it.id == id }
        if (_activeTriggerQuery?.triggerId == id) {
            _activeTriggerQuery = null
        }
    }

    /**
     * Internal lookup from trigger id to its [Trigger] definition, used by the render
     * path to resolve token styling. Returns `null` for unknown ids (e.g. a [RichSpanStyle.Token]
     * parsed from HTML whose trigger isn't registered on the receiving state).
     */
    internal fun findTrigger(id: String): Trigger? =
        _triggers.firstOrNull { it.id == id }

    /**
     * Commit a token for the currently active trigger query.
     *
     * Replaces the active query's raw-text range (trigger char + query chars) with an
     * atomic [RichSpanStyle.Token] span followed by a trailing space, then clears the query.
     *
     * @param triggerId Must match [activeTriggerQuery]'s triggerId.
     * @param id Stable identity for the referenced entity (e.g. "u123").
     * @param label Display text of the token. Must start with the trigger's character.
     * @throws IllegalStateException if no matching query is active.
     * @throws IllegalArgumentException if [label] does not start with the trigger character.
     *
     * When [RichTextFeature.Token] is not in [RichTextConfig.features], the query is cancelled
     * and nothing is inserted.
     */
    @ExperimentalRichTextApi
    public fun insertToken(triggerId: String, id: String, label: String) {
        if (RichTextFeature.Token !in config.features) {
            cancelActiveTrigger()
            return
        }
        recordHistory(CommitTrigger.Structural) {
            val query = _activeTriggerQuery
            checkNotNull(query) { "No active trigger query to commit" }
            check(query.triggerId == triggerId) {
                "Active query is for '${query.triggerId}', not '$triggerId'"
            }
            val trigger = findTrigger(triggerId)
            checkNotNull(trigger) { "Trigger '$triggerId' is not registered" }
            require(label.isNotEmpty() && label.first() == trigger.char) {
                "Token label must start with trigger char '${trigger.char}', got '$label'"
            }
            performInsertToken(query = query, triggerId = triggerId, id = id, label = label)
        }
    }

    /**
     * Dismiss the active trigger query without inserting a token. Leaves the typed text in place
     * (e.g. `@moh` stays as plain characters) and suppresses immediate re-detection until the
     * cursor leaves the typed range.
     */
    @ExperimentalRichTextApi
    public fun cancelActiveTrigger() {
        val query = _activeTriggerQuery ?: return
        suppressedTriggerRange = query.range
        _activeTriggerQuery = null
    }

    /**
     * Splice a [RichSpanStyle.Token] into the tree at [query]'s range in a single atomic edit:
     *
     *  1. remove the old query chars (e.g. "@moh") via the standard edit pipeline;
     *  2. build an atomic Token span + trailing plain-text space span manually;
     *  3. attach both as children of the span at the caret, which guarantees they
     *     land in the same paragraph regardless of document structure;
     *  4. update the raw text and caret in a single [updateTextFieldValue] pass.
     *
     * The earlier two-`addTextAtIndex` implementation was fragile around paragraph
     * boundaries: the trailing-space call could route the space into the next
     * paragraph when the Token sat at a paragraph end. `addRichSpanAtPosition`
     * inherits the target paragraph from the span at the caret, so the space
     * always lands next to the Token.
     */
    private fun performInsertToken(
        query: TriggerQuery,
        triggerId: String,
        id: String,
        label: String,
    ) {
        _activeTriggerQuery = null
        suppressedTriggerRange = null

        if (!query.range.collapsed) {
            removeTextRange(query.range)
        }

        val insertIndex = query.range.min
        val trigger = findTrigger(triggerId) ?: return
        val triggerSpanStyle = trigger.style(config)

        val anchor = getRichSpanByTextIndex(insertIndex - 1)
        val targetParagraph = anchor?.paragraph
            ?: richParagraphList.firstOrNull()
            ?: return

        val tokenSpan = RichSpan(
            text = label,
            paragraph = targetParagraph,
            richSpanStyle = RichSpanStyle.Token(
                triggerId = triggerId,
                id = id,
                label = label,
            ),
            spanStyle = triggerSpanStyle,
        )
        val spaceSpan = RichSpan(
            text = " ",
            paragraph = targetParagraph,
        )

        addRichSpanAtPosition(tokenSpan, spaceSpan, index = insertIndex)

        val currentText = textFieldValue.text
        val before = currentText.substring(0, insertIndex)
        val after = currentText.substring(insertIndex)
        val newText = before + label + " " + after
        val newSelection = TextRange(insertIndex + label.length + 1)

        updateTextFieldValue(
            newTextFieldValue = textFieldValue.copy(
                text = newText,
                selection = newSelection,
            )
        )
    }

    internal var singleParagraphMode by mutableStateOf(false)

    internal var textLayoutResult: TextLayoutResult? by mutableStateOf(null)
        private set

    // Monotonic timestamp of the last physical key press; distinguishes hardware
    // caret navigation from IME batch edits in [isImeBoundarySpaceRefreshBtf2] (#779)
    // and from selection gestures in [adjustGestureSelection].
    private var lastPhysicalKeyEventMs: Long? = null

    internal fun notePhysicalKeyEvent() {
        lastPhysicalKeyEventMs = currentMonotonicMs()
    }

    internal fun isWithinPhysicalKeyWindow(): Boolean {
        val lastKeyMs = lastPhysicalKeyEventMs ?: return false
        return currentMonotonicMs() - lastKeyMs <= PhysicalKeyNavigationWindowMs
    }

    // Monotonic timestamp of the last pointer press; a caret step shortly after one is the
    // tap's placement, not an IME batch edit, in [isImeBoundarySpaceRefreshBtf2] (#779).
    private var lastPressMs: Long? = null

    private fun isWithinPressWindow(): Boolean {
        val pressMs = lastPressMs ?: return false
        return currentMonotonicMs() - pressMs <= PressCaretWindowMs
    }

    // Caret position and timestamp right after the last IME text edit. Lets
    // [isImeBoundarySpaceRefreshBtf2] recognize the split form of a suggestion pick,
    // where the word commit and the trailing-space refresh arrive as separate
    // signals: a buffer change and then a selection change (#779).
    private var lastImeEditCaret: Int = -1
    private var lastImeEditMs: Long? = null

    /**
     * Records where an edit left the caret in the rich model, arming the follow-up window
     * [isImeBoundarySpaceRefreshBtf2] reads. Deliberately the model's caret and not the
     * buffer's: an IME that reports a caret past the text it inserted is exactly the
     * suggestion pick the check has to recognize.
     */
    internal fun noteImeEdit(caret: Int) {
        lastImeEditCaret = caret
        lastImeEditMs = currentMonotonicMs()
        // Read from inside an InputTransformation this is the composition as it stood
        // before the in-flight batch, which is exactly the composition a pick that also
        // changes text has just ended.
        lastObservedComposition = textFieldState.composition
    }

    /**
     * Disarms every signal of the follow-up window after a refresh that already happened
     * inside the batch, so the next caret step out of the paragraph is navigation.
     */
    internal fun clearImeEditWindow() {
        lastImeEditCaret = -1
        lastImeEditMs = null
        lastObservedComposition = null
        lastEndedComposition = null
        lastCompositionEndMs = null
    }

    /**
     * The composition observed at the end of the previous edit or selection pass. BTF2
     * clears [TextFieldState.composition] as part of the same batch that commits it, so the
     * composition a suggestion pick just ended can only be read from this memory.
     */
    private var lastObservedComposition: TextRange? = null

    /**
     * The composition that ended most recently without a text or caret change in the same
     * pass, and when. A keyboard that commits the word and steps the caret as two calls
     * instead of one batch is recognized through this, within [ImeEditFollowUpWindowMs].
     */
    private var lastEndedComposition: TextRange? = null
    private var lastCompositionEndMs: Long? = null

    /**
     * Reports a change of [TextFieldState.composition] from the editor's composition
     * observer. A composition can end without any text or caret change, which runs neither
     * the InputTransformation nor the selection observer; without this report the
     * composition would still look live to [isImeBoundarySpaceRefreshBtf2] at the next
     * caret step, however much later it comes.
     */
    internal fun handleCompositionChanged(composition: TextRange?) {
        val previous = lastObservedComposition
        if (composition == null && previous != null) {
            lastEndedComposition = previous
            lastCompositionEndMs = currentMonotonicMs()
        }
        lastObservedComposition = composition
    }

    // lastActivity keeps the gesture alive through Android's press Cancel at
    // long-press start; each routed non-collapsed selection change refreshes it.
    private var selectionGesturePressed = false
    private var selectionGestureLastActivity: kotlin.time.TimeMark? = null

    // On touch platforms no press signal is reliable (the selection handles are
    // separate popups, and the press interaction is cancelled at long-press start),
    // so every platform selection change counts as gesture-driven.
    internal var treatSelectionChangesAsGesture: Boolean =
        currentPlatform.isAndroid || currentPlatform.isIOS

    internal fun onSelectionGestureStart() {
        selectionGesturePressed = true
        selectionGestureLastActivity = kotlin.time.TimeSource.Monotonic.markNow()
    }

    internal fun onSelectionGestureEnd() {
        selectionGesturePressed = false
        selectionGestureLastActivity = kotlin.time.TimeSource.Monotonic.markNow()

        // The observer that clamps each tick runs asynchronously, so the last tick of the drag
        // may not have been handled when the release arrives. Clamp where the selection came to
        // rest and let the side effects run against that range; the observer's echo is deduped.
        val resting = textFieldState.selection
        val adjusted = adjustGestureSelection(resting, selectionBeforeLastHandled)
        if (adjusted != resting) {
            setTextFieldStateFromValue(text = textFieldState.text.toString(), selection = adjusted)
            handleSelectionChanged(adjusted)
            return
        }

        // The clamp was a no-op, so the handler would dedupe the resting selection away. The
        // mid-drag ticks skipped the mask rebuild, so run the tail here for the resting range.
        if (!resting.collapsed)
            runSelectionSideEffects(selectionMaskChanged = true)
    }

    // Latest pressed pointer position over the editor, feeding the geometric clamp
    // in [adjustGestureSelection].
    internal var selectionGesturePointer: Offset? = null
        private set
    private var selectionGesturePointerMark: kotlin.time.TimeMark? = null

    internal fun onSelectionGesturePointerMove(position: Offset) {
        selectionGesturePointer = position
        selectionGesturePointerMark = kotlin.time.TimeSource.Monotonic.markNow()
    }

    // True from a press until its release has been dispatched: the span in which the
    // platform makes the selections that [correctPressCaret] and
    // [correctTripleClickSelection] may correct.
    private var pressCaretCorrectionArmed = false

    // Press counting for the triple-click correction, with the framework's rules: a press
    // continues the series when it is within the double tap timeout and the slop of the one
    // before. Shift extends a selection instead of starting a series.
    private var pressSeriesCount = 0
    private var pressSeriesUptimeMs = 0L
    private var pressSeriesPosition: Offset? = null
    private var pressSlop = 0f

    // True from a third press until its selection has been seen by
    // [correctTripleClickSelection] or the pointer is up.
    internal var tripleClickArmed = false

    internal fun onSelectionGesturePointerDown(
        position: Offset,
        uptimeMillis: Long,
        doubleTapTimeoutMillis: Long,
        slop: Float,
        shiftPressed: Boolean,
    ) {
        pressCaretCorrectionArmed = true
        lastPressMs = currentMonotonicMs()

        val previousPosition = pressSeriesPosition
        val continuesSeries =
            previousPosition != null &&
                    uptimeMillis - pressSeriesUptimeMs < doubleTapTimeoutMillis &&
                    (position - previousPosition).getDistance() < slop
        pressSeriesCount = if (continuesSeries) pressSeriesCount + 1 else 1
        pressSeriesUptimeMs = uptimeMillis
        pressSeriesPosition = position
        pressSlop = slop
        tripleClickArmed = pressSeriesCount >= 3 && !shiftPressed
    }

    /**
     * Checks or unchecks the task whose checkbox a tap ended on. Called before
     * [onSelectionGesturePointerUp], with the release in the coordinates the press was
     * reported in. A press that moved further than the slop is a scroll or a drag, and one
     * held for the long press timeout is a selection.
     */
    internal fun toggleTaskOnTap(
        releasePosition: Offset,
        uptimeMillis: Long,
        longPressTimeoutMillis: Long,
    ) {
        val pressPosition = pressSeriesPosition ?: return
        if ((releasePosition - pressPosition).getDistance() >= pressSlop) return
        if (uptimeMillis - pressSeriesUptimeMs >= longPressTimeoutMillis) return
        val position = pressForCaretCorrection() ?: return
        val task = getTaskByBoxPosition(position) ?: return
        val isChecked = (task.type as? ConfigurableListLevel)?.checked ?: return

        setTasksChecked(listOf(task), !isChecked)
    }

    /** The task whose checkbox is drawn at [position] of the text layout. */
    private fun getTaskByBoxPosition(position: Offset): RichParagraph? {
        val layout = textLayoutResult ?: return null
        if (!layout.isForModelText(annotatedString.text.length)) return null
        // One lookup for all tasks. A position above or below the text gives the nearest line.
        val line = layout.getLineForVerticalPosition(position.y)
        if (position.y < layout.getLineTop(line) || position.y >= layout.getLineBottom(line)) return null
        val lineRange = layout.getLineStart(line) until layout.getLineEnd(line)

        return richParagraphList.firstOrNull { paragraph ->
            if (!paragraph.type.isTask) return@firstOrNull false
            val boxEnd = paragraph.type.startRichSpan.textRange.max
            val boxStart = boxEnd - TaskBoxLength
            // Also leaves out the text below maxLines, for which the layout throws.
            if (boxStart !in lineRange || boxEnd - 1 !in lineRange) return@firstOrNull false

            // The boxes of the characters, not the caret positions around them: the caret
            // after a marker that wraps onto its own line is on the next line.
            val first = layout.getBoundingBox(boxStart)
            val last = layout.getBoundingBox(boxEnd - 1)
            position.x >= minOf(first.left, last.left) && position.x < maxOf(first.right, last.right)
        }
    }

    /**
     * @param releasePosition where the pointer came up, in the coordinates the press was
     * reported in, or null when unknown.
     */
    internal fun onSelectionGesturePointerUp(releasePosition: Offset? = null) {
        if (pressCaretCorrectionArmed && releasePosition != null)
            correctTapOnUnchangedCaret(releasePosition)
        pressCaretCorrectionArmed = false
        tripleClickArmed = false
    }

    /**
     * [correctPressCaret] only runs when a press changes the selection. A tap in the empty
     * space after a paragraph while the caret already sits on the next paragraph's start
     * reports that same offset, so nothing changes and nothing is corrected. This covers that
     * tap once it is over. A press that moved further than the slop is a scroll or a drag.
     */
    private fun correctTapOnUnchangedCaret(releasePosition: Offset) {
        val pressPosition = pressSeriesPosition ?: return
        if ((releasePosition - pressPosition).getDistance() >= pressSlop) return
        val press = pressForCaretCorrection() ?: return

        val caret = textFieldState.selection
        if (singleParagraphMode || !caret.collapsed) return

        val text = textFieldState.text.toString()
        val layout = textLayoutResult ?: return
        if (!layout.isForModelText(text.length)) return

        val pressedLine = layout.getLineForVerticalPosition(
            press.y.coerceIn(0f, layout.size.height.toFloat())
        )
        if (layout.isPressOnEmptyLastLine(caret.start, text.length, pressedLine)) {
            pressCorrectedCaret = text.length
            setTextFieldStateFromValue(text = text, selection = TextRange(text.length))
            return
        }
        if (!isLaterParagraphStart(caret.start)) return
        if (layout.getLineForOffset(caret.start) <= pressedLine) return

        pressCorrectedCaret = caret.start - 1
        setTextFieldStateFromValue(text = text, selection = TextRange(caret.start - 1))
    }

    internal fun pressForCaretCorrection(): Offset? {
        if (!pressCaretCorrectionArmed) return null

        val pointerFresh =
            selectionGesturePointerMark?.let { it.elapsedNow() < SelectionGesturePointerFreshness } == true
        return selectionGesturePointer.takeIf { pointerFresh }
    }

    // The caret [correctPressCaret] committed in the last user edit, if it did. The step onto
    // it is press driven, however much it looks like the one that ends an IME pick (#779).
    internal var pressCorrectedCaret: Int? = null

    /**
     * The selection before the latest user selection change or edit, recorded by the
     * InputTransformation. [holdCaretHandleOnParagraphEnd] reads where a handle step came from.
     */
    internal var selectionBeforeUserSelectionChange: TextRange = TextRange.Zero

    /** The caret before and after the latest caret handle step. */
    internal var lastCaretHandleStep: Pair<Int, Int>? = null

    internal fun isLaterParagraphStart(offset: Int): Boolean =
        richParagraphList
            .asSequence()
            .drop(1)
            .any { paragraph -> paragraph.type.startRichSpan.textRange.min == offset }

    private var currentAppliedSpanStyle: SpanStyle by mutableStateOf(
        getRichSpanByTextIndex(textIndex = selection.min - 1)?.fullSpanStyle
            ?: RichSpanStyle.DefaultSpanStyle
    )

    private var currentAppliedRichSpanStyle: RichSpanStyle by mutableStateOf(
        getRichSpanByTextIndex(textIndex = selection.min - 1)?.richSpanStyle
            ?: RichSpanStyle.Default
    )

    /**
     * Returns whether the current selected text is a link.
     */
    public val isLink: Boolean get() = currentAppliedRichSpanStyle::class == RichSpanStyle.Link::class

    /**
     * Returns the whole text of the selected link, the one of [selectedLinkUrl].
     */
    public val selectedLinkText: String?
        get() =
            if (isLink)
                getSelectedLinkRichSpans().joinToString("") { it.linkText() }
            else
                null

    /**
     * Returns the selected link URL.
     */
    public val selectedLinkUrl: String? get() = (currentAppliedRichSpanStyle as? RichSpanStyle.Link)?.url

    @Deprecated(
        message = "Use isCodeSpan instead",
        replaceWith = ReplaceWith("isCodeSpan"),
        level = DeprecationLevel.ERROR,
    )
    public val isCode: Boolean get() = isCodeSpan

    /**
     * Returns whether the current selected text is a code span.
     */
    public val isCodeSpan: Boolean get() = currentRichSpanStyle::class == RichSpanStyle.Code::class

    private var toAddSpanStyle: SpanStyle by mutableStateOf(SpanStyle())
    private var toRemoveSpanStyle: SpanStyle by mutableStateOf(SpanStyle())

    private var toAddRichSpanStyle: RichSpanStyle by mutableStateOf(RichSpanStyle.Default)
    /** Whether [toRemoveRichSpanStyleKClass] comes from [clearRichSpans], so the styles around it go too. */
    private var toClearRichSpanStyles = false
    private var toRemoveRichSpanStyleKClass: KClass<out RichSpanStyle> by mutableStateOf(
        RichSpanStyle.Default::class
    )

    @Deprecated(
        message = "Use isRichSpan with T or KClass instead",
        replaceWith = ReplaceWith("isRichSpan<RichSpanStyle>()"),
        level = DeprecationLevel.WARNING,
    )
    public fun isRichSpan(spanStyle: RichSpanStyle): Boolean =
        isRichSpan(spanStyle::class)

    public inline fun <reified T : RichSpanStyle> isRichSpan(): Boolean =
        isRichSpan(T::class)

    public fun isRichSpan(kClass: KClass<out RichSpanStyle>): Boolean {
        return currentRichSpanStyle::class == kClass
    }

    /**
     * The current span style.
     * If the selection is collapsed, the span style is the style of the character preceding the selection.
     * If the selection is not collapsed, the span style is the style of the selection.
     */
    public val currentSpanStyle: SpanStyle
        get() = currentAppliedSpanStyle.customMerge(toAddSpanStyle).unmerge(toRemoveSpanStyle)

    /**
     * The current rich span style.
     * If the selection is collapsed, the rich span style is the style of the character preceding the selection.
     * If the selection is not collapsed, the rich span style is the style of the selection.
     */
    public val currentRichSpanStyle: RichSpanStyle
        get() = when {
            currentAppliedRichSpanStyle::class == RichSpanStyle.Default::class ->
                toAddRichSpanStyle

            currentAppliedRichSpanStyle::class == toRemoveRichSpanStyleKClass ->
                RichSpanStyle.Default

            else ->
                currentAppliedRichSpanStyle
        }

    internal var styledRichSpanList = mutableStateListOf<RichSpan>()
        private set

    private var currentAppliedParagraphStyle: ParagraphStyle by mutableStateOf(
        getRichParagraphByTextIndex(textIndex = selection.min - 1)?.paragraphStyle
            ?: richParagraphList.firstOrNull()?.paragraphStyle
            ?: RichParagraph.DefaultParagraphStyle
    )

    private var toAddParagraphStyle: ParagraphStyle by mutableStateOf(ParagraphStyle())
    private var toRemoveParagraphStyle: ParagraphStyle by mutableStateOf(ParagraphStyle())

    /**
     * The current paragraph style.
     * If the selection is collapsed, the paragraph style is the style of the paragraph containing the selection.
     * If the selection is not collapsed, the paragraph style is the style of the selection.
     */
    public val currentParagraphStyle: ParagraphStyle
        get() = currentAppliedParagraphStyle
            .merge(toAddParagraphStyle)
            .unmerge(toRemoveParagraphStyle)

    private var currentRichParagraphType: ParagraphType by mutableStateOf(
        getRichParagraphByTextIndex(textIndex = selection.min - 1)?.type
            ?: DefaultParagraph()
    )

    /** Whether every paragraph of the selection is a bullet item. A task with a checkbox is not, see [isTaskList]. */
    public var isUnorderedList: Boolean by mutableStateOf(currentRichParagraphType.isBullet)
        private set

    /** Whether every paragraph of the selection is a numbered item, also when it has a checkbox. */
    public var isOrderedList: Boolean by mutableStateOf(currentRichParagraphType is OrderedList)
        private set

    /** Whether every paragraph of the selection is a task, a list item with a checkbox. */
    @ExperimentalRichTextApi
    public var isTaskList: Boolean by mutableStateOf(currentRichParagraphType.isTask)
        private set

    /** Whether every paragraph of the selection is a checked task. */
    @ExperimentalRichTextApi
    public var isTaskListItemChecked: Boolean by mutableStateOf(
        (currentRichParagraphType as? ConfigurableListLevel)?.checked == true
    )
        private set

    /** Whether every paragraph of the selection is in a quote. A quoted list item is in a list too. */
    @ExperimentalRichTextApi
    public var isQuote: Boolean by mutableStateOf(
        getRichParagraphByTextIndex(textIndex = selection.min - 1)?.quote != null
    )
        private set

    /** Whether every paragraph of the selection is a list item of any kind. */
    public var isList: Boolean by mutableStateOf(currentRichParagraphType is ConfigurableListLevel)
        private set
    public var canIncreaseListLevel: Boolean by mutableStateOf(false)
        private set
    public var canDecreaseListLevel: Boolean by mutableStateOf(false)
        private set

    /**
     * The style type the ordered list at the selection carries, or null when the selection
     * is not in an ordered list, the list follows [RichTextConfig.orderedListStyleType], or
     * the selected items carry different style types.
     */
    @ExperimentalRichTextApi
    public var currentOrderedListStyleType: OrderedListStyleType? by mutableStateOf(null)
        private set

    /**
     * The style type the unordered list at the selection carries, or null when the selection
     * is not in an unordered list, the list follows [RichTextConfig.unorderedListStyleType],
     * or the selected items carry different style types. Tasks without a number count as items
     * of the list, although they show a checkbox instead of the bullet.
     */
    @ExperimentalRichTextApi
    public var currentUnorderedListStyleType: UnorderedListStyleType? by mutableStateOf(null)
        private set

    public val config: RichTextConfig = RichTextConfig(
        updateText = {
            // Config changes can alter paragraph prefix widths (e.g. switching
            // orderedListStyleType from Decimal to LowerRoman changes "10. " to
            // "x. "). Rebuild from the RichParagraph tree so the raw text and
            // the rendered prefixes stay in sync; `updateAnnotatedString` relies
            // on substring(...) against the current raw text and would read out
            // of bounds when the prefix width has shifted.
            updateRichParagraphList(keepsWordBesideDivider = true)
        }
    )

    /**
     * Descriptors for app-defined [RichSpanStyle]s, consulted by the serialization carriers
     * (JSON, HTML) when custom styles are exported or imported through this state. Register
     * once per state; see [RichSpanStyleDescriptor].
     */
    @ExperimentalRichTextApi
    public val spanStyleRegistry: RichSpanStyleRegistry = RichSpanStyleRegistry()

    /** A copy of a part or all of a state is built before it has the features of that state, so until then its sources stay theirs. */
    private var isBuilt = false

    init {
        updateRichParagraphList(initialRichParagraphList)
        isBuilt = true
    }

    /**
     * Public methods
     */

    @Deprecated(
        message = "Use config instead",
        replaceWith = ReplaceWith("config"),
        level = DeprecationLevel.WARNING,
    )
    public fun setConfig(
        linkColor: Color = Color.Unspecified,
        linkTextDecoration: TextDecoration? = null,
        codeColor: Color = Color.Unspecified,
        codeBackgroundColor: Color = Color.Unspecified,
        codeStrokeColor: Color = Color.Unspecified,
        listIndent: Int = -1
    ) {
        history.onProgrammaticReplace()
        if (linkColor.isSpecified)
            config.linkColor = linkColor

        if (linkTextDecoration != null)
            config.linkTextDecoration = linkTextDecoration

        if (codeColor.isSpecified)
            config.codeSpanColor = codeColor

        if (codeBackgroundColor.isSpecified)
            config.codeSpanBackgroundColor = codeBackgroundColor

        if (codeStrokeColor.isSpecified)
            config.codeSpanStrokeColor = codeStrokeColor

        if (listIndent > -1)
            config.listIndent = listIndent

        updateTextFieldValue(textFieldValue)
    }

    // Text

    /**
     * Removes the selected text from the current text input.
     *
     * This method removes the text specified by the `selection` from the current text input.
     *
     * @see removeTextRange
     */
    public fun removeSelectedText(): Unit =
        removeTextRange(selection)

    /**x
     * Removes the specified text range from the current text.
     *
     * @param textRange the range of text to be removed
     */
    public fun removeTextRange(
        textRange: TextRange
    ) {
        require(textRange.min >= 0) {
            "The start index must be non-negative."
        }

        require(textRange.max <= textFieldValue.text.length) {
            "The end index must be within the text bounds. " +
                    "The text length is ${textFieldValue.text.length}, " +
                    "but the end index is ${textRange.max}."
        }

        if (textRange.collapsed)
            return

        isRemovedByCode = true
        try {
            onTextFieldValueChange(
                newTextFieldValue = textFieldValue.copy(
                    text = textFieldValue.text.removeRange(
                        startIndex = textRange.min,
                        endIndex = textRange.max,
                    ),
                    selection = TextRange(textRange.min),
                )
            )
        } finally {
            isRemovedByCode = false
        }
    }

    /** Set during [removeTextRange], which removes the line break before a quote where Backspace leaves the quote. */
    private var isRemovedByCode = false

    /** Set when an edit leaves the text as it was but not how it is drawn, such as a line that leaves its quote. */
    private var drawingChanged = false

    /**
     * Replaces the currently selected text with the provided text.
     *
     * @param text The new text to be inserted
     */
    public fun replaceSelectedText(text: String): Unit =
        replaceTextRange(selection, text)

    /**
     * Replaces the text in the specified range with the provided text.
     *
     * @param textRange The range of text to be replaced
     * @param text The new text to be inserted
     */
    public fun replaceTextRange(
        textRange: TextRange,
        text: String
    ) {
        require(textRange.min >= 0) {
            "The start index must be non-negative."
        }

        require(textRange.max <= textFieldValue.text.length) {
            "The end index must be within the text bounds. " +
                    "The text length is ${textFieldValue.text.length}, " +
                    "but the end index is ${textRange.max}."
        }

        removeTextRange(textRange)
        addTextAfterSelection(text = text)
    }

    /**
     * Adds the provided text to the text field at the current selection.
     *
     * @param text The text to be added
     */
    public fun addTextAfterSelection(text: String): Unit =
        addTextAtIndex(
            index = if (selection.reversed) selection.start else selection.end,
            text = text
        )

    /**
     * Adds the provided text to the text field at the specified index.
     *
     * @param index The index at which the text should be added
     * @param text The text to be added
     */
    public fun addTextAtIndex(
        index: Int,
        text: String,
    ) {
        require(index >= 0) {
            "The index must be non-negative."
        }

        require(index <= textFieldValue.text.length) {
            "The index must be within the text bounds. " +
                    "The text length is ${textFieldValue.text.length}, " +
                    "but the index is $index."
        }

        val beforeText = textFieldValue.text.substring(0, index)
        val afterText = textFieldValue.text.substring(index, textFieldValue.text.length)
        val newText = "$beforeText$text$afterText"

        onTextFieldValueChange(
            newTextFieldValue = textFieldValue.copy(
                text = newText,
                selection = TextRange(index + text.length),
            )
        )
    }

    // SpanStyle

    /**
     * Returns the [SpanStyle] of the text at the specified text range.
     * If the text range is collapsed, the style of the character preceding the text range is returned.
     *
     * @param textRange the text range.
     * @return the [SpanStyle] of the text at the specified text range.
     */
    public fun getSpanStyle(textRange: TextRange): SpanStyle =
        if (textRange.collapsed) {
            val richSpan = getRichSpanByTextIndex(textIndex = textRange.min - 1)

            richSpan
                ?.fullSpanStyle
                ?: RichSpanStyle.DefaultSpanStyle
        } else {
            val richSpanList = getRichSpanListByTextRange(textRange)

            richSpanList
                .getCommonStyle()
                ?: RichSpanStyle.DefaultSpanStyle
        }

    /**
     * Returns the [RichSpanStyle] of the text at the specified text range.
     * If the text range is collapsed, the style of the character preceding the text range is returned.
     *
     * @param textRange the text range.
     * @return the [RichSpanStyle] of the text at the specified text range.
     */
    public fun getRichSpanStyle(textRange: TextRange): RichSpanStyle =
        if (textRange.collapsed) {
            val richSpan = getRichSpanByTextIndex(textIndex = textRange.min - 1)

            richSpan
                ?.appliedStyle
                ?: RichSpanStyle.Default
        } else {
            val richSpanList = getRichSpanListByTextRange(textRange)

            richSpanList
                .getCommonRichStyle()
                ?: RichSpanStyle.Default
        }

    /**
     * Returns the [ParagraphStyle] of the text at the specified text range.
     * If the text range is collapsed, the style of the paragraph containing the text range is returned.
     *
     * @param textRange the text range.
     * @return the [ParagraphStyle] of the text at the specified text range.
     */
    public fun getParagraphStyle(textRange: TextRange): ParagraphStyle =
        if (textRange.collapsed) {
            val richParagraph = getRichParagraphByTextIndex(textIndex = textRange.min - 1)

            richParagraph
                ?.paragraphStyle
                ?: RichParagraph.DefaultParagraphStyle
        } else {
            val richParagraphList = getTextParagraphs(textRange)

            richParagraphList
                .getCommonStyle()
                ?: RichParagraph.DefaultParagraphStyle
        }

    /**
     * Toggle the [SpanStyle]
     * If the passed span style doesn't exist in the [currentSpanStyle] it's going to be added.
     * If the passed span style already exists in the [currentSpanStyle] it's going to be removed.
     *
     * Example: You can toggle Bold FontWeight by passing:
     *
     * ```
     * SpanStyle(fontWeight = FontWeight.Bold)
     * ```
     *
     * @param spanStyle the span style that is going to be toggled.
     * Only the specified params are going to be toggled, and the non specified ones are going to be ignored.
     * @see [addSpanStyle]
     * @see [removeSpanStyle]
     */
    public fun toggleSpanStyle(spanStyle: SpanStyle) {
        val allowed = spanStyle.restrictedTo(config.features)
        if (allowed == SpanStyle()) return
        recordHistory(
            trigger = CommitTrigger.Formatting,
            // Only record if the mutation actually applies to existing text; with a
            // collapsed caret it only updates the staged-style bag for future typing,
            // which undoes naturally via re-toggling.
            enabled = !selection.collapsed,
        ) {
            if (currentSpanStyle.isSpecifiedFieldsEquals(allowed))
                removeSpanStyle(allowed)
            else
                addSpanStyle(allowed)
        }
    }

    /**
     * Add new [SpanStyle] to the [currentSpanStyle]
     *
     * Example: You can add Bold FontWeight by passing:
     *
     * ```
     * SpanStyle(fontWeight = FontWeight.Bold)
     * ```
     *
     * @param spanStyle the span style that is going to be added to the [currentSpanStyle].
     * Only the specified params are going to be applied, and the non specified ones are going to be ignored.
     * @see [removeSpanStyle]
     * @see [toggleSpanStyle]
     */
    public fun addSpanStyle(spanStyle: SpanStyle) {
        val allowed = spanStyle.restrictedTo(config.features)
        if (allowed == SpanStyle()) return
        recordHistory(
            trigger = CommitTrigger.Formatting,
            enabled = !selection.collapsed,
        ) {
            if (!currentSpanStyle.isSpecifiedFieldsEquals(allowed)) {
                toAddSpanStyle = toAddSpanStyle.customMerge(allowed)
                toRemoveSpanStyle = toRemoveSpanStyle.unmerge(allowed)
            }

            if (!selection.collapsed)
                applyRichSpanStyleToSelectedText()
        }
    }

    /**
     * Add new [SpanStyle] for a specific [TextRange]
     *
     * Example: You can add Bold FontWeight to a specific range by passing:
     *
     * ```
     * state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(0, 5))
     * ```
     *
     * @param spanStyle the span style that is going to be added to the rich span.
     * @param textRange the text range where the span style is going to be applied.
     */
    public fun addSpanStyle(spanStyle: SpanStyle, textRange: TextRange) {
        val allowed = spanStyle.restrictedTo(config.features)
        if (allowed == SpanStyle()) return
        recordHistory(
            trigger = CommitTrigger.Formatting,
            enabled = !textRange.collapsed,
        ) {
            val oldToRemoveSpanStyle = toRemoveSpanStyle
            val oldToAddSpanStyle = toAddSpanStyle

            toAddSpanStyle = allowed
            toRemoveSpanStyle = SpanStyle()

            applyRichSpanStyleToTextRange(textRange)

            toRemoveSpanStyle = oldToRemoveSpanStyle
            toAddSpanStyle = oldToAddSpanStyle
        }
    }

    /**
     * Remove an existing [SpanStyle] from the [currentSpanStyle]
     *
     * Example: You can remove Bold FontWeight by passing:
     *
     * ```
     * SpanStyle(fontWeight = FontWeight.Bold)
     * ```
     *
     * @param spanStyle the span style that is going to be removed from the [currentSpanStyle].
     * Only the specified params are going to be removed, and the non specified ones are going to be ignored.
     * @see [addSpanStyle]
     * @see [toggleSpanStyle]
     */
    public fun removeSpanStyle(spanStyle: SpanStyle): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !selection.collapsed,
    ) {
        if (currentSpanStyle.isSpecifiedFieldsEquals(spanStyle)) {
            toRemoveSpanStyle = toRemoveSpanStyle.customMerge(spanStyle)
            toAddSpanStyle = toAddSpanStyle.unmerge(spanStyle)
        }

        if (!selection.collapsed)
            applyRichSpanStyleToSelectedText()
    }

    /**
     * Remove an existing [SpanStyle] from a specific [TextRange]
     *
     * Example: You can remove Bold FontWeight from a specific range by passing:
     *
     * ```
     * state.removeSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(0, 5))
     * ```
     *
     * @param spanStyle the span style that is going to be removed from the rich span.
     * @param textRange the text range where the span style is going to be removed.
     */
    public fun removeSpanStyle(spanStyle: SpanStyle, textRange: TextRange): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !textRange.collapsed,
    ) {
        val oldToRemoveSpanStyle = toRemoveSpanStyle
        val oldToAddSpanStyle = toAddSpanStyle

        toRemoveSpanStyle = spanStyle
        toAddSpanStyle = SpanStyle()

        applyRichSpanStyleToTextRange(textRange)

        toRemoveSpanStyle = oldToRemoveSpanStyle
        toAddSpanStyle = oldToAddSpanStyle
    }

    /**
     * Clear all [SpanStyle]s.
     */
    public fun clearSpanStyles(): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !selection.collapsed,
    ) {
        removeSpanStyle(currentSpanStyle)
    }

    /**
     * Clear all [SpanStyle]s from a specific [TextRange].
     */
    public fun clearSpanStyles(textRange: TextRange): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !textRange.collapsed,
    ) {
        removeSpanStyle(currentSpanStyle, textRange)
    }

    /**
     * Heading style of the paragraph at the current selection start, or [HeadingStyle.Normal]
     * if the caret is not in any paragraph. Mirrors the [currentParagraphStyle] pattern so
     * toolbars can highlight the active heading level.
     */
    public val currentHeadingStyle: HeadingStyle
        get() = getRichParagraphByTextIndex(selection.min - 1)?.headingStyle ?: HeadingStyle.Normal

    /**
     * Sets the heading style for the currently selected paragraphs.
     *
     * Applied to every paragraph that intersects the current [selection]. If [headingStyle] is
     * [HeadingStyle.Normal], any existing heading style is removed from those paragraphs;
     * otherwise the specified heading style replaces any previous one. Wrapped in
     * [recordHistory] so undo/redo restores heading changes alongside other formatting.
     *
     * The lines of an imported `<br>` block look like any other paragraphs in the editor, so
     * the heading applies to the selected ones only. A line whose level now differs from its
     * neighbour's leaves the block; lines that still share a level stay linked.
     */
    public fun setHeadingStyle(headingStyle: HeadingStyle) {
        if (headingStyle != HeadingStyle.Normal && RichTextFeature.Heading !in config.features) return
        recordParagraphChange(CommitTrigger.Formatting) {
            setHeadingStyle(headingStyle, getTextParagraphs(selection))
        }
    }

    internal fun setHeadingStyle(headingStyle: HeadingStyle, paragraphs: List<RichParagraph>) {
        if (paragraphs.isEmpty()) return

        val changed = paragraphs.filter { it.headingStyle != headingStyle && !it.isDivider }
        changed.forEach { it.applyHeadingStyle(headingStyle) }
        // After every level is set, so two selected lines that end up alike stay linked.
        changed.forEach { cutLineBreakLinksAcrossHeadingLevels(it) }

        updateAnnotatedString()
        updateCurrentSpanStyle()
        updateCurrentParagraphStyle()
    }

    /**
     * Add a link to the text field.
     * The link is going to be added after the current selection.
     *
     * @param text the text of the link.
     * @param url the URL of the link.
     */
    public fun addLink(
        text: String,
        url: String,
    ) {
        if (RichTextFeature.Link !in config.features) {
            addTextAtIndex(index = selection.min, text = text)
            return
        }
        recordHistory(CommitTrigger.Formatting) {
            addLinkRecorded(text = text, url = url)
        }
    }

    private fun addLinkRecorded(text: String, url: String) {
        if (text.isEmpty()) return

        val paragraph = richParagraphList.firstOrNull() ?: return
        val linkStyle = RichSpanStyle.Link(
            url = url,
        )
        val linkRichSpan = RichSpan(
            text = text,
            richSpanStyle = linkStyle,
            paragraph = paragraph,
        )

        // A formula has no link inside of it, so one added there goes behind it.
        val formula = getRichSpanByTextIndex(selection.min - 1, ignoreCustomFiltering = true)?.formulaSpans()
            ?.takeIf { selection.min > it.start }
        val index = max(selection.min, formula?.let { it.start + it.text.length } ?: 0)

        addRichSpanAtPosition(
            linkRichSpan,
            index = index,
        )

        val beforeText = textFieldValue.text.substring(0, index)
        val afterText = textFieldValue.text.substring(index)
        val newText = "$beforeText$text$afterText"
        updateTextFieldValue(
            newTextFieldValue = textFieldValue.copy(
                text = newText,
                selection = TextRange(index + text.length),
            )
        )
    }

    /**
     * Add a link to the selected text.
     *
     * @param url the URL of the link.
     */
    public fun addLinkToSelection(
        url: String,
    ): Unit = recordHistory(CommitTrigger.Formatting) {
        if (selection.collapsed || RichTextFeature.Link !in config.features) return@recordHistory

        val linkStyle = RichSpanStyle.Link(
            url = url,
        )

        toAddRichSpanStyle = linkStyle
        toRemoveRichSpanStyleKClass = RichSpanStyle.Default::class

        addRichSpan(
            spanStyle = linkStyle
        )
    }

    /**
     * Add a link to a specific [TextRange].
     *
     * @param url the URL of the link.
     * @param textRange the text range where the link is going to be added.
     */
    public fun addLinkToTextRange(
        url: String,
        textRange: TextRange,
    ): Unit = recordHistory(CommitTrigger.Formatting) {
        if (textRange.collapsed || RichTextFeature.Link !in config.features) return@recordHistory

        val linkStyle = RichSpanStyle.Link(
            url = url,
        )

        toAddRichSpanStyle = linkStyle
        toRemoveRichSpanStyleKClass = RichSpanStyle.Default::class

        addRichSpan(
            spanStyle = linkStyle,
            textRange = textRange
        )
    }

    /**
     * Update the link of the selected text.
     *
     * @param url the new URL of the link.
     */
    public fun updateLink(
        url: String,
    ): Unit = recordHistory(CommitTrigger.Formatting) {
        if (!isLink) return@recordHistory

        val linkStyle = RichSpanStyle.Link(
            url = url,
        )

        getSelectedLinkRichSpans().fastForEach { it.setLinkStyle(linkStyle) }

        updateTextFieldValue(textFieldValue)
    }

    /**
     * Remove the link from the selected text.
     */
    public fun removeLink(): Unit = recordHistory(CommitTrigger.Formatting) {
        if (!isLink) return@recordHistory

        getSelectedLinkRichSpans().fastForEach { it.setLinkStyle(RichSpanStyle.Default) }

        updateTextFieldValue(textFieldValue)
    }

    @Deprecated(
        message = "Use toggleCodeSpan instead",
        replaceWith = ReplaceWith("toggleCodeSpan()"),
        level = DeprecationLevel.ERROR,
    )
    public fun toggleCode(): Unit = toggleCodeSpan()

    public fun toggleCodeSpan(): Unit = toggleRichSpan(RichSpanStyle.Code())

    @Deprecated(
        message = "Use addCodeSpan instead",
        replaceWith = ReplaceWith("addCodeSpan()"),
        level = DeprecationLevel.ERROR,
    )
    public fun addCode(): Unit = addCodeSpan()

    public fun addCodeSpan(): Unit = addRichSpan(RichSpanStyle.Code())

    @Deprecated(
        message = "Use removeCodeSpan instead",
        replaceWith = ReplaceWith("removeCodeSpan()"),
        level = DeprecationLevel.ERROR,
    )
    public fun removeCode(): Unit = removeCodeSpan()

    public fun removeCodeSpan(): Unit = removeRichSpan(RichSpanStyle.Code())

    public fun toggleRichSpan(spanStyle: RichSpanStyle) {
        val remove = isRichSpan(spanStyle::class)
        if (!remove && !spanStyle.isAllowedBy(config.features)) return
        recordHistory(
            trigger = CommitTrigger.Formatting,
            enabled = !selection.collapsed,
        ) {
            if (remove)
                removeRichSpan(spanStyle)
            else
                addRichSpan(spanStyle)
        }
    }

    /**
     * Add a new [RichSpanStyle] to the selected text or to the text
     * that is going to be typed if the selection is collapsed.
     *
     * @param spanStyle the rich span style that is going to be added.
     */
    public fun addRichSpan(spanStyle: RichSpanStyle) {
        if (!spanStyle.isAllowedBy(config.features)) return
        addAllowedRichSpan(spanStyle)
    }

    private fun addAllowedRichSpan(spanStyle: RichSpanStyle): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !selection.collapsed,
    ) {
        if (toRemoveRichSpanStyleKClass == spanStyle::class)
            toRemoveRichSpanStyleKClass = RichSpanStyle.Default::class
        toAddRichSpanStyle = spanStyle

        if (!selection.collapsed)
            applyRichSpanStyleToSelectedText()
    }

    /**
     * Add a new [RichSpanStyle] to a specific [TextRange].
     *
     * @param spanStyle the rich span style that is going to be added.
     * @param textRange the text range where the rich span style is going to be applied.
     */
    public fun addRichSpan(
        spanStyle: RichSpanStyle,
        textRange: TextRange,
    ) {
        if (!spanStyle.isAllowedBy(config.features)) return
        addAllowedRichSpan(spanStyle, textRange)
    }

    private fun addAllowedRichSpan(
        spanStyle: RichSpanStyle,
        textRange: TextRange,
    ): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !textRange.collapsed,
    ) {
        if (textRange.collapsed)
            return@recordHistory

        if (toRemoveRichSpanStyleKClass == spanStyle::class)
            toRemoveRichSpanStyleKClass = RichSpanStyle.Default::class
        toAddRichSpanStyle = spanStyle

        applyRichSpanStyleToTextRange(textRange)
    }

    /**
     * Remove an existing [RichSpanStyle] from the selected text or from the text
     * that is going to be typed if the selection is collapsed. Other styles around it, such as a link, stay.
     *
     * @param spanStyle the rich span style that is going to be removed.
     */
    public fun removeRichSpan(spanStyle: RichSpanStyle): Unit = removeRichSpan(spanStyle, clearAll = false)

    private fun removeRichSpan(spanStyle: RichSpanStyle, clearAll: Boolean): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !selection.collapsed,
    ) {
        if (toAddRichSpanStyle::class == spanStyle::class)
            toAddRichSpanStyle = RichSpanStyle.Default
        toRemoveRichSpanStyleKClass = spanStyle::class
        toClearRichSpanStyles = clearAll

        if (!selection.collapsed)
            applyRichSpanStyleToSelectedText()
    }

    /**
     * Remove an existing [RichSpanStyle] from a specific [TextRange]. Other styles around it, such as a link, stay.
     *
     * @param spanStyle the rich span style that is going to be removed.
     * @param textRange the text range where the rich span style is going to be removed.
     */
    public fun removeRichSpan(
        spanStyle: RichSpanStyle,
        textRange: TextRange
    ): Unit = removeRichSpan(spanStyle, textRange, clearAll = false)

    private fun removeRichSpan(
        spanStyle: RichSpanStyle,
        textRange: TextRange,
        clearAll: Boolean,
    ): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !textRange.collapsed,
    ) {
        if (textRange.collapsed)
            return@recordHistory

        if (toAddRichSpanStyle::class == spanStyle::class)
            toAddRichSpanStyle = RichSpanStyle.Default
        toRemoveRichSpanStyleKClass = spanStyle::class
        toClearRichSpanStyles = clearAll

        applyRichSpanStyleToTextRange(textRange)
    }

    /**
     * Clear the [RichSpanStyle] that the whole selection has, such as a link, and the ones around it. The color of a
     * mark stays.
     */
    public fun clearRichSpans(): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !selection.collapsed,
    ) {
        // Inline code that was just switched off for the next text is still around it.
        val style = currentRichSpanStyle.takeUnless { selection.collapsed && it is RichSpanStyle.Default }
        removeRichSpan(style ?: currentAppliedRichSpanStyle, clearAll = true)
    }

    /**
     * Clear [currentRichSpanStyle], which is the one of the selection, and the ones around it from a specific
     * [TextRange]. The color of a mark stays.
     */
    public fun clearRichSpans(textRange: TextRange): Unit = recordHistory(
        trigger = CommitTrigger.Formatting,
        enabled = !textRange.collapsed,
    ) {
        removeRichSpan(currentRichSpanStyle, textRange, clearAll = true)
    }

    /**
     * Toggle the [ParagraphStyle]
     * If the passed paragraph style doesn't exist in the [currentParagraphStyle] it's going to be added.
     * If the passed paragraph style already exists in the [currentParagraphStyle] it's going to be removed.
     *
     * Example: You can toggle TextAlign Center by passing:
     *
     * ```
     * ParagraphStyle(textAlign = TextAlign.Center)
     * ```
     *
     * @param paragraphStyle the paragraph style that is going to be toggled.
     * Only the specified params are going to be toggled, and the non specified ones are going to be ignored.
     * @see [addParagraphStyle]
     * @see [removeParagraphStyle]
     */
    public fun toggleParagraphStyle(paragraphStyle: ParagraphStyle): Unit =
        recordParagraphChange(CommitTrigger.Formatting) {
            if (currentParagraphStyle.isSpecifiedFieldsEquals(paragraphStyle))
                removeParagraphStyle(paragraphStyle)
            else
                addParagraphStyle(paragraphStyle)
        }

    /**
     * Add new [ParagraphStyle] to the [currentParagraphStyle]
     *
     * Example: You can add TextAlign Center by passing:
     *
     * ```
     * ParagraphStyle(textAlign = TextAlign.Center)
     * ```
     *
     * @param paragraphStyle the paragraph style that is going to be added to the [currentParagraphStyle].
     * Only the specified params are going to be applied, and the non specified ones are going to be ignored.
     * @see [removeParagraphStyle]
     * @see [toggleParagraphStyle]
     */
    public fun addParagraphStyle(paragraphStyle: ParagraphStyle) {
        if (RichTextFeature.ParagraphStyle !in config.features) return
        recordParagraphChange(CommitTrigger.Formatting) {
            if (!currentParagraphStyle.isSpecifiedFieldsEquals(paragraphStyle)) {
                // If the selection is collapsed, we add the paragraph style to the paragraph containing the selection
                if (selection.collapsed) {
                    val paragraph =
                        getRichParagraphByTextIndex(selection.min - 1) ?: return@recordParagraphChange
                    if (paragraph.isDivider) return@recordParagraphChange
                    paragraph.paragraphStyle = paragraph.paragraphStyle.merge(paragraphStyle)
                    clearLineBreakContinuations(paragraph)
                }
                // If the selection is not collapsed, we add the paragraph style to all the paragraphs in the selection
                else {
                    val paragraphs = getTextParagraphs(selection)
                    if (paragraphs.all { it.isDivider }) return@recordParagraphChange
                    paragraphs.fastForEach {
                        it.paragraphStyle = it.paragraphStyle.merge(paragraphStyle)
                        clearLineBreakContinuations(it)
                    }
                }
                // We update the annotated string to reflect the changes
                updateAnnotatedString()
                // We update the current paragraph style to reflect the changes
                updateCurrentParagraphStyle()
            }
        }
    }

    /**
     * Remove an existing [ParagraphStyle] from the [currentParagraphStyle]
     *
     * Example: You can remove TextAlign Center by passing:
     *
     * ```
     * ParagraphStyle(textAlign = TextAlign.Center)
     * ```
     *
     * @param paragraphStyle the paragraph style that is going to be removed from the [currentParagraphStyle].
     * Only the specified params are going to be removed, and the non specified ones are going to be ignored.
     * @see [addParagraphStyle]
     * @see [toggleParagraphStyle]
     */
    public fun removeParagraphStyle(paragraphStyle: ParagraphStyle): Unit =
        recordParagraphChange(CommitTrigger.Formatting) {
            if (currentParagraphStyle.isSpecifiedFieldsEquals(paragraphStyle)) {
                // If the selection is collapsed, we remove the paragraph style from the paragraph containing the selection
                if (selection.collapsed) {
                    val paragraph =
                        getRichParagraphByTextIndex(selection.min - 1) ?: return@recordParagraphChange
                    if (paragraph.isDivider) return@recordParagraphChange
                    paragraph.paragraphStyle = paragraph.paragraphStyle.unmerge(paragraphStyle)
                    clearLineBreakContinuations(paragraph)
                }
                // If the selection is not collapsed, we remove the paragraph style from all the paragraphs in the selection
                else {
                    val paragraphs = getTextParagraphs(selection)
                    if (paragraphs.all { it.isDivider }) return@recordParagraphChange
                    paragraphs.fastForEach {
                        it.paragraphStyle = it.paragraphStyle.unmerge(paragraphStyle)
                        clearLineBreakContinuations(it)
                    }
                }
                // We update the annotated string to reflect the changes
                updateAnnotatedString()
                // We update the current paragraph style to reflect the changes
                updateCurrentParagraphStyle()
            }
        }

    /**
     * Turns the selected paragraphs into bullet items, or removes the bullets when the first one
     * is a bullet item. A task is not a bullet item, so it becomes one.
     */
    public fun toggleUnorderedList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        val first = getTextParagraphs(selection).firstOrNull()
        when {
            first == null -> Unit
            first.type.isBullet -> removeUnorderedList()
            RichTextFeature.UnorderedList in config.features -> addUnorderedList()
        }
    }

    /** Turns the selected paragraphs into bullet items, also numbered items and tasks. */
    public fun addUnorderedList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        if (RichTextFeature.UnorderedList !in config.features) return@recordParagraphChange

        changeSelectedListTypes(::toUnorderedList)
    }

    /**
     * Turns the selected bullet items into normal paragraphs. Tasks stay as they are, see
     * [removeTaskList].
     */
    public fun removeUnorderedList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        changeSelectedListTypes { index ->
            if (richParagraphList[index].type.isBullet) DefaultParagraph() else null
        }
    }

    public fun toggleOrderedList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        val first = getTextParagraphs(selection).firstOrNull()
        when {
            first == null -> Unit
            first.type is OrderedList -> removeOrderedList()
            RichTextFeature.OrderedList in config.features -> addOrderedList()
        }
    }

    public fun addOrderedList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        if (RichTextFeature.OrderedList !in config.features) return@recordParagraphChange

        changeSelectedListTypes(::toOrderedList)
    }

    public fun removeOrderedList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        changeSelectedListTypes { index ->
            if (richParagraphList[index].type is OrderedList) DefaultParagraph() else null
        }
    }

    /**
     * Turns the selected paragraphs into unchecked tasks, list items with a checkbox, or back
     * into plain paragraphs when the first of them is a task.
     *
     * The checkbox is a character of the text: `☐`, and `☑` when checked, or `☒` on iOS and macOS.
     *
     * Turning them into tasks needs [RichTextFeature.TaskList] and [RichTextFeature.UnorderedList].
     */
    @ExperimentalRichTextApi
    public fun toggleTaskList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        val first = getTextParagraphs(selection).firstOrNull()
        when {
            first == null -> Unit
            first.type.isTask -> removeTaskList()
            allowsTaskList -> addTaskList()
        }
    }

    /**
     * Turns the selected paragraphs into unchecked tasks. A bullet or a numbered item keeps its
     * nesting level, a numbered item loses its number, and a task does not change.
     *
     * Does nothing without [RichTextFeature.TaskList] and [RichTextFeature.UnorderedList].
     */
    @ExperimentalRichTextApi
    public fun addTaskList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        if (!allowsTaskList) return@recordParagraphChange

        changeSelectedListTypes(::toTaskList)
    }

    /** Turns the selected tasks back into plain paragraphs. Other list items do not change. */
    @ExperimentalRichTextApi
    public fun removeTaskList(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        changeSelectedListTypes { index ->
            if (richParagraphList[index].type.isTask) DefaultParagraph() else null
        }
    }

    /**
     * Checks the selected tasks, or unchecks them when the first of them is checked. Paragraphs
     * that are not tasks do not change.
     */
    @ExperimentalRichTextApi
    public fun toggleTaskListItemChecked() {
        separateWordBesideDivider()
        val isFirstChecked = getTextParagraphs(selection)
            .firstNotNullOfOrNull { (it.type as? ConfigurableListLevel)?.checked }
            ?: return
        setTaskListItemsChecked(!isFirstChecked)
    }

    /** Checks or unchecks the selected tasks. Paragraphs that are not tasks do not change. */
    @ExperimentalRichTextApi
    public fun setTaskListItemsChecked(checked: Boolean) {
        separateWordBesideDivider()
        setTasksChecked(getTextParagraphs(selection), checked)
    }

    /**
     * Puts the selected paragraphs in a quote, or takes them out of it when the first of them is
     * in one. The paragraphs keep their own type, so a quote can hold lists, headings and code.
     *
     * Putting them in a quote needs [RichTextFeature.Quote].
     */
    @ExperimentalRichTextApi
    public fun toggleQuote() {
        separateWordBesideDivider()
        val first = getRichParagraphListByTextRange(selection).firstOrNull() ?: return
        if (first.quote != null) removeQuote() else addQuote()
    }

    /**
     * Puts the selected paragraphs in a quote. Those below a quote join it, and a paragraph that is
     * in a quote already does not change. Does nothing without [RichTextFeature.Quote].
     */
    @ExperimentalRichTextApi
    public fun addQuote() {
        if (RichTextFeature.Quote !in config.features) return
        separateWordBesideDivider()
        val paragraphs = withWholeCodeBlocks(getRichParagraphListByTextRange(selection))
        if (paragraphs.all { it.quote != null }) return
        recordHistory(CommitTrigger.Structural) { addQuote(paragraphs) }
    }

    internal fun addQuote(paragraphs: List<RichParagraph>) {
        changeQuotes(paragraphs) { index ->
            val quote = richParagraphList[index].quote
            quote ?: richParagraphList.getOrNull(index - 1)?.quote?.next() ?: RichTextQuote()
        }
    }

    /** Takes the selected paragraphs out of every quote they are in. */
    @ExperimentalRichTextApi
    public fun removeQuote() {
        separateWordBesideDivider()
        val paragraphs = withWholeCodeBlocks(getRichParagraphListByTextRange(selection))
        if (paragraphs.all { it.quote == null }) return
        recordHistory(CommitTrigger.Structural) { changeQuotes(paragraphs) { null } }
    }

    /** These paragraphs, which follow each other, and the other lines of the code blocks they start and end in. */
    private fun withWholeCodeBlocks(paragraphs: List<RichParagraph>): List<RichParagraph> {
        val first = paragraphs.firstOrNull()?.let(richParagraphList::indexOf) ?: return paragraphs
        if (first == -1) return paragraphs
        fun continuesCodeAbove(index: Int): Boolean =
            (richParagraphList.getOrNull(index)?.type as? CodeBlock)?.isBlockStart == false &&
                    richParagraphList.getOrNull(index - 1)?.type is CodeBlock && !richParagraphList.isQuoteEdge(index)

        var start = first
        while (continuesCodeAbove(start)) start--
        var end = first + paragraphs.lastIndex
        while (continuesCodeAbove(end + 1)) end++
        return richParagraphList.subList(start, end + 1).toList()
    }

    /**
     * Adds a divider, a line across the text, after the selection, and keeps the selected text. It splits
     * the paragraph there, or goes above it at its start, and the caret goes to the line below. The divider
     * stays in the quote of that paragraph, and in its list item unless the paragraph is the first line of
     * the item, where the divider leaves the list. The insert is one undo step.
     *
     * Does nothing in a code block, without [RichTextFeature.Divider], or in an editor with
     * `singleParagraph = true`.
     */
    @ExperimentalRichTextApi
    public fun insertDivider() {
        if (RichTextFeature.Divider !in config.features || singleParagraphMode) return
        separateWordBesideDivider()
        val position = selection.max
        val target = getRichSpanByTextIndex(position - 1, ignoreCustomFiltering = true)?.paragraph
            ?: richParagraphList.firstOrNull()
        if (target?.type is CodeBlock) return

        val contentStart = target?.getFirstNonEmptyChild()?.textRange?.min ?: 0
        val contentEnd = target?.children?.lastOrNull()?.fullTextRange?.max ?: 0
        val isAtStart = target == null || target.isEmpty() || position <= contentStart
        // Text that moves below the divider stays an item or a heading.
        val below =
            if (target == null || target.isEmpty() || target.isDivider || position >= contentEnd)
                RichParagraph()
            else
                RichParagraph(
                    paragraphStyle = target.paragraphStyle,
                    // A list of its own, which counts from 1. A whole list below the divider keeps its start.
                    type = (target.type as? OrderedList)?.takeUnless { isAtStart && it.number == it.startFrom }?.copy(startFrom = 1)
                        ?: target.type.copy(),
                    headingStyle = target.headingStyle,
                ).also {
                    // It joins the items around the quote like all that is put there, and is in them already.
                    (it.type as? ConfigurableListLevel)?.run { level -= target.outerListDepth }
                }
        val newParagraphs = if (isAtStart) listOf(dividerParagraph(), below) else listOf(RichParagraph(), dividerParagraph(), below)
        recordInsert(newParagraphs, position) {
            selection = TextRange(position)
            insertParagraphs(newParagraphs = newParagraphs, position = position)
        }
    }

    /** Gives each of [paragraphs], in the order of the text, the quote [newQuoteAt] returns for its index. */
    private fun changeQuotes(paragraphs: List<RichParagraph>, newQuoteAt: (index: Int) -> RichTextQuote?) {
        val firstIndex = paragraphs.firstOrNull()?.let(richParagraphList::indexOf) ?: return
        if (firstIndex == -1) return
        var index = firstIndex
        var lastChangedIndex = -1
        paragraphs.fastForEach { paragraph ->
            while (index < richParagraphList.size && richParagraphList[index] !== paragraph) index++
            if (index == richParagraphList.size) return@fastForEach
            val quote = newQuoteAt(index)
            if (quote == paragraph.quote) return@fastForEach
            // The lines after its line breaks become paragraphs of their own.
            lastChangedIndex = maxOf(lastChangedIndex, lastLineBreakLineIndex(index))
            clearLineBreakContinuations(paragraph, index)
            paragraph.quote = quote
        }
        if (lastChangedIndex == -1) return

        tempTextFieldValue = textFieldValue
        // Lists start again at the edges of a quote that is not in one of their items.
        checkOrderedListsNumbers(startParagraphIndex = firstIndex - 1, endParagraphIndex = lastChangedIndex + 1)
        updateTextFieldValue()
    }

    private fun setTasksChecked(paragraphs: List<RichParagraph>, checked: Boolean) {
        val tasks = paragraphs.filter { (it.type as? ConfigurableListLevel)?.checked == !checked }
        if (tasks.isEmpty()) return

        recordHistory(CommitTrigger.Formatting) {
            tasks.fastForEach { paragraph ->
                paragraph.type = (paragraph.type as ConfigurableListLevel).withChecked(checked)
            }
            // Both boxes have the same length, so the text keeps its offsets and the selection stays.
            updateTextFieldValue(textFieldValue)
        }
    }

    /** A task is a bullet item with a checkbox, so an editor without bullet items has no tasks either. */
    private val allowsTaskList: Boolean
        get() = RichTextFeature.TaskList in config.features && RichTextFeature.UnorderedList in config.features

    private val ParagraphType.isBullet: Boolean
        get() = this is UnorderedList && !isTask

    /**
     * Sets the style type of the ordered lists at the selection, or returns them to
     * [RichTextConfig.orderedListStyleType] when [styleType] is null.
     *
     * The style applies to every item of each list a selected item belongs to (the items at
     * its level up to the previous and next shallower item, or paragraph outside of its items), the way a
     * `list-style-type` applies to an `<ol>`. It is part of the content: `toHtml` writes it
     * and `setHtml` reads it back when [styleType] is one of the predefined types.
     * Changing the config afterwards does not affect a list with a style type of its own.
     */
    @ExperimentalRichTextApi
    public fun setOrderedListStyleType(styleType: OrderedListStyleType?) {
        if (RichTextFeature.OrderedList !in config.features)
            return

        separateWordBesideDivider()
        setListStyleType(
            paragraphs = getListsAtSelection { it is OrderedList },
            newType = { (it as OrderedList).copy(styleTypeOverride = styleType) },
        )
    }

    /**
     * Sets the style type of the unordered lists at the selection, or returns them to
     * [RichTextConfig.unorderedListStyleType] when [styleType] is null.
     *
     * The style applies to every item of each list a selected item belongs to (the items at
     * its level up to the previous and next shallower item, or paragraph outside of its items), the way a
     * `list-style-type` applies to a `<ul>`. Tasks in the list carry it too, although they show
     * a checkbox instead of the bullet. It is part of the content: `toHtml` writes it
     * and `setHtml` reads it back when [styleType] is one of the predefined types.
     * Changing the config afterwards does not affect a list with a style type of its own.
     */
    @ExperimentalRichTextApi
    public fun setUnorderedListStyleType(styleType: UnorderedListStyleType?) {
        if (RichTextFeature.UnorderedList !in config.features)
            return

        separateWordBesideDivider()
        setListStyleType(
            paragraphs = getListsAtSelection { it is UnorderedList },
            newType = { (it as UnorderedList).copy(styleTypeOverride = styleType) },
        )
    }

    /**
     * Increase the level of the current selected lists.
     *
     * If the current selection is not a list, this method does nothing.
     *
     * If multiple paragraphs are selected, they all must be lists.
     */
    public fun increaseListLevel(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        if (!isList)
            return@recordParagraphChange

        val paragraphs = getTextParagraphs(selection)

        if (paragraphs.isEmpty())
            return@recordParagraphChange

        if (!canIncreaseListLevel(paragraphs))
            return@recordParagraphChange

        moveListLevel(paragraphs, levels = 1)
    }

    /**
     * Decrease the level of the current selected lists.
     *
     * If the current selection is not a list, this method does nothing.
     *
     * If multiple paragraphs are selected, they all must be lists.
     */
    public fun decreaseListLevel(): Unit = recordParagraphChange(CommitTrigger.Structural) {
        if (!isList)
            return@recordParagraphChange

        val paragraphs = getTextParagraphs(selection)

        if (paragraphs.isEmpty())
            return@recordParagraphChange

        if (!canDecreaseListLevel(paragraphs))
            return@recordParagraphChange

        moveListLevel(paragraphs, levels = -1)
    }

    /**
     * Private/Internal methods
     */

    /** Moves the [selected] items, and the items nested under them, [levels] deeper. */
    private fun moveListLevel(selected: List<RichParagraph>, levels: Int) {
        val firstIndex = richParagraphList.indexOf(selected.first())
        val minLevel = selected.minOf { (it.type as? ConfigurableListLevel)?.level ?: Int.MAX_VALUE }
        val quote = selected.last().quote
        var lastIndex = richParagraphList.indexOf(selected.last())
        while (true) {
            val next = richParagraphList.getOrNull(lastIndex + 1) ?: break
            if (!next.isLineBreakLine && next.nesting < minLevel || next.isOutsideOf(quote) || next.isInQuoteOutsideOf(quote, minLevel)) break
            lastIndex++
        }
        val endIndex = lastLineBreakLineIndex(lastIndex)

        // The first item counts on from the list it joins, also when it had a start number of its own.
        // Copied before the level changes, so its marker is still the one in the text.
        val first = richParagraphList[firstIndex]
        (first.type as? OrderedList)?.let { first.type = it.copy(startFrom = 1) }

        for (i in firstIndex..lastIndex) {
            val paragraph = richParagraphList[i]
            val type = paragraph.type
            if (type is ConfigurableListLevel) type.level = (type.level + levels).coerceAtLeast(1)
            else if (paragraph.listDepth > 0) paragraph.listDepth = (paragraph.listDepth + levels).coerceAtLeast(1)
        }

        // A nested item cannot ride inside the item it continued.
        selected.fastForEach { clearLineBreakContinuations(it) }

        tempTextFieldValue = textFieldValue
        checkOrderedListsNumbers(startParagraphIndex = firstIndex - 1, endParagraphIndex = endIndex + 1)
        updateTextFieldValue()
    }

    /**
     * Returns the [ParagraphType] of the text at the specified text range.
     * If the text range is collapsed, the type of the paragraph containing the text range is returned.
     *
     * @param textRange the text range.
     * @return the [ParagraphType] of the text at the specified text range.
     */
    internal fun getParagraphType(textRange: TextRange): ParagraphType =
        if (textRange.collapsed) {
            val richParagraph = getRichParagraphByTextIndex(textIndex = textRange.min - 1)

            richParagraph
                ?.type
                ?: DefaultParagraph()
        } else {
            val richParagraphList = getTextParagraphs(textRange)

            richParagraphList
                .getCommonType()
                ?: DefaultParagraph()
        }

    /**
     * The spans of the link that [selectedLinkUrl] names. There can be several, because a link that
     * is partly bold can be made of spans next to each other. They count as one link, also when only
     * one of them is selected. Links to other addresses in the selection are left out.
     */
    private fun getSelectedLinkRichSpans(): List<RichSpan> {
        val richSpans =
            if (selection.collapsed) listOfNotNull(getRichSpanByTextIndex(selection.min - 1))
            else getRichSpanListByTextRange(selection)

        val url = selectedLinkUrl ?: return emptyList()
        val selected = richSpans.toSet()
        val links = linkedSetOf<RichSpan>()

        val adjacent = mutableListOf<RichSpan>()
        var isSelected = false
        fun endLink() {
            if (isSelected) links += adjacent
            adjacent.clear()
            isSelected = false
        }

        // The outermost link to the address counts: styling a part of a link puts a second link to
        // the same address inside it. A link to another address inside it is not part of it.
        fun visit(span: RichSpan, outer: RichSpan?) {
            val link = when {
                span.richSpanStyle !is RichSpanStyle.Link -> outer
                span.isLinkTo(url) -> outer ?: span
                else -> null
            }
            if (span.text.isNotEmpty()) {
                if (link == null) {
                    endLink()
                } else {
                    adjacent += link
                    if (span in selected) isSelected = true
                }
            }
            span.children.fastForEach { visit(it, link) }
        }
        richSpans.map { it.paragraph }.distinct().fastForEach { paragraph ->
            paragraph.children.fastForEach { visit(it, null) }
            endLink()
        }
        // The span of a link whose text was deleted is empty, and still has the link for what is typed next.
        return links.toList().ifEmpty { richSpans.mapNotNull(::getLinkRichSpan).filter { it.isLinkTo(url) }.distinct() }
    }

    private fun RichSpan.isLinkTo(url: String): Boolean =
        (richSpanStyle as? RichSpanStyle.Link)?.url == url

    /** Gives this link [style]. The links to the same address inside it become part of it. */
    private fun RichSpan.setLinkStyle(style: RichSpanStyle) {
        val url = (richSpanStyle as? RichSpanStyle.Link)?.url ?: return
        fun unlink(span: RichSpan) {
            if (span.isLinkTo(url)) span.richSpanStyle = RichSpanStyle.Default
            else if (span.richSpanStyle is RichSpanStyle.Link) return
            span.children.fastForEach(::unlink)
        }
        children.fastForEach(::unlink)
        richSpanStyle = style
    }

    /** The text of this link, without the links to other addresses inside it. */
    private fun RichSpan.linkText(): String {
        val url = (richSpanStyle as? RichSpanStyle.Link)?.url ?: return text
        fun textOf(span: RichSpan): String =
            if (span.richSpanStyle is RichSpanStyle.Link && !span.isLinkTo(url)) ""
            else span.text + span.children.joinToString("", transform = ::textOf)
        return textOf(this)
    }

    /**
     * The items of every list a selected paragraph of a kind accepted by [isListKind]
     * belongs to, in document order: the items at the paragraph's level, over deeper
     * items, up to the previous and next paragraph that is shallower, not a list, or a
     * list of another kind.
     */
    private fun getListsAtSelection(isListKind: (ParagraphType) -> Boolean): List<RichParagraph> {
        val result = mutableSetOf<RichParagraph>()

        getRichParagraphListByTextRange(selection).fastForEach { paragraph ->
            val type = paragraph.type
            if (type !is ConfigurableListLevel || !isListKind(type) || paragraph in result)
                return@fastForEach
            val index = richParagraphList.indexOf(paragraph)
            if (index == -1)
                return@fastForEach

            result += paragraph
            for (step in intArrayOf(-1, 1)) {
                forEachItemOfList(index, step, type.level) { item ->
                    isListKind(item.type).also { if (it) result += item }
                }
            }
        }

        return richParagraphList.filter { it in result }
    }

    /**
     * Goes from the paragraph at [index] through the items on [level] of the list it is in or would join, up when
     * [step] is -1 and down when it is 1, until [visit] returns false. The blocks, the lines and the quotes in the
     * items of a list do not end it.
     */
    private inline fun forEachItemOfList(index: Int, step: Int, level: Int, visit: (RichParagraph) -> Boolean) {
        val quote = richParagraphList.getOrNull(index)?.quote
        val quoteDepth = quote?.depth ?: 0
        var i = index
        while (true) {
            val isStartOfQuote = richParagraphList[i].quote.let { it != null && it.depth == quoteDepth && it.isQuoteStart }
            if (step < 0 && isStartOfQuote) return
            i += step
            val paragraph = richParagraphList.getOrNull(i) ?: return
            val depth = paragraph.quote?.depth ?: 0
            if (if (step > 0) paragraph.isOutsideOf(quote) else depth < quoteDepth || depth == quoteDepth && paragraph.quote?.alert != quote?.alert)
                return

            val type = paragraph.type
            val itemDepth = maxOf(paragraph.nesting, paragraph.depthInItem)
            when {
                depth > quoteDepth -> if (minOf(itemDepth, paragraph.quoteListDepth) < level) return
                type !is ConfigurableListLevel -> if (itemDepth < level) return
                type.level < level -> return
                type.level == level -> if (!visit(paragraph)) return
            }
        }
    }

    /**
     * Replaces the type of each of [paragraphs] with [newType] as one undo step, keeping the
     * selection on the same characters when the markers change width.
     */
    private fun setListStyleType(
        paragraphs: List<RichParagraph>,
        newType: (ParagraphType) -> ParagraphType,
    ) {
        if (paragraphs.isEmpty())
            return

        recordHistory(CommitTrigger.Structural) {
            val selection = textFieldValue.selection
            var selectionStart = selection.start
            var selectionEnd = selection.end

            paragraphs.fastForEach { paragraph ->
                val oldType = paragraph.type
                val type = newType(oldType)
                val contentStart = oldType.startRichSpan.textRange.min + oldType.startText.length
                val delta = type.startText.length - oldType.startText.length

                selectionStart += markerChangeShift(selection.start, contentStart, delta)
                selectionEnd += markerChangeShift(selection.end, contentStart, delta)
                paragraph.type = type
            }

            updateRichParagraphList(newSelection = TextRange(selectionStart, selectionEnd))
        }
    }

    /**
     * How far [index] moves when the marker ending at [contentStart] grows by [delta]: an
     * index after the marker moves with it, one inside a shrinking marker stays before the content.
     */
    private fun markerChangeShift(index: Int, contentStart: Int, delta: Int): Int =
        if (index >= contentStart) delta
        else minOf(0, contentStart + delta - index)

    /**
     * The list item the paragraph at [paragraphIndex] would join at [level]: the nearest
     * item above it at that level, with no shallower or non-list paragraph in between.
     */
    private fun getListItemAbove(paragraphIndex: Int, level: Int): ParagraphType? {
        forEachItemOfList(paragraphIndex, step = -1, level) { return it.type }
        return null
    }

    /** The type that makes the paragraph at [index] a bullet item, or null when it is one. */
    private fun toUnorderedList(index: Int): ParagraphType? {
        val type = richParagraphList[index].type
        return if (type.isBullet) null else unorderedListAt(index, checked = null)
    }

    /** The type that makes the paragraph at [index] a task, or null when it is one. */
    private fun toTaskList(index: Int): ParagraphType? {
        val type = richParagraphList[index].type
        return if (type.isTask) null else unorderedListAt(index, checked = false)
    }

    private fun unorderedListAt(index: Int, checked: Boolean?): UnorderedList {
        val level = richParagraphList[index].nestingAsItem + 1
        return UnorderedList(
            config = config,
            initialLevel = level,
            // A bullet that becomes a task, or the other way around, keeps the style of its list.
            styleTypeOverride = ((richParagraphList[index].type as? UnorderedList)
                ?: (getListItemAbove(index, level) as? UnorderedList))?.styleTypeOverride,
            checked = checked,
        )
    }

    /** The type that makes the paragraph at [index] a numbered item, or null when it is one. */
    private fun toOrderedList(index: Int): ParagraphType? {
        val type = richParagraphList[index].type
        if (type is OrderedList) return null

        val level = richParagraphList[index].nestingAsItem + 1
        return OrderedList(
            number = 1,
            config = config,
            initialLevel = level,
            styleTypeOverride = (getListItemAbove(index, level) as? OrderedList)?.styleTypeOverride,
        )
    }

    /** Gives each selected paragraph the type that [newTypeAt] returns for its index, or keeps it on null. */
    private fun changeSelectedListTypes(newTypeAt: (index: Int) -> ParagraphType?) {
        tempTextFieldValue = textFieldValue
        // Without a change, a style chosen for the next typed text stays.
        if (changeListTypes(getRichParagraphListByTextRange(selection), newTypeAt)) updateTextFieldValue()
    }

    /**
     * Gives each of [paragraphs], in the order of the text, a type that joins, changes or leaves a list. Numbers
     * them and the items below in one pass more. Returns whether a paragraph changed.
     */
    private fun changeListTypes(
        paragraphs: List<RichParagraph>,
        newTypeAt: (index: Int) -> ParagraphType?,
    ): Boolean {
        val firstIndex = paragraphs.firstOrNull()?.let(richParagraphList::indexOf) ?: return false
        if (firstIndex == -1) return false

        val isTyping = tempTextFieldValue.text != textFieldValue.text
        val lineBreakLines = paragraphs.filterTo(mutableSetOf()) { it.isLineBreakLine && it.listDepth == 0 }

        val edits = MarkerEdits(tempTextFieldValue)
        var index = firstIndex
        var endIndex = -1
        var firstContentStart = tempTextFieldValue.selection.min
        var changesSeveral = false
        paragraphs.fastForEach { paragraph ->
            while (index < richParagraphList.size && richParagraphList[index] !== paragraph) index++
            if (index == richParagraphList.size) return@fastForEach

            if (paragraph.isDivider) return@fastForEach
            // A line below a `<br>` becomes an item next to the one it was a line of.
            val isLineOfItem = paragraph in lineBreakLines
            val listDepth = paragraph.listDepth
            if (isLineOfItem) paragraph.listDepth = paragraph.listItem?.nesting ?: 0
            val newType = newTypeAt(index)
            if (newType == null) {
                paragraph.listDepth = listDepth
                return@fastForEach
            }
            if (endIndex == -1)
                firstContentStart = paragraph.getFirstNonEmptyChild()?.textRange?.min ?: firstContentStart
            else
                changesSeveral = true
            // The lines after its line breaks become paragraphs of their own, so the next item does not find them.
            endIndex = maxOf(endIndex, lastLineBreakLineIndex(index))
            updateParagraphType(paragraph = paragraph, newType = newType, edits = edits)
        }
        if (endIndex == -1) return false

        tempTextFieldValue = edits.result()
        // Before the lines below leave the items that are gone.
        val endParagraphIndex = endOfListFrom(endIndex + 1)
        // Numbering finds the markers by the offsets of the last applied text and one change since then.
        if (changesSeveral && !isTyping && richParagraphList.any { it.type is OrderedList }) {
            updateTextFieldValue()
            tempTextFieldValue = textFieldValue
        }
        checkOrderedListsNumbers(
            startParagraphIndex = firstIndex - 1,
            endParagraphIndex = endParagraphIndex,
            changeStart = if (isTyping) tempTextFieldValue.selection.min else firstContentStart,
        )
        return true
    }

    /**
     * Key events the editor answers before the framework: undo and redo, the trigger popup's
     * navigation, the paragraph keys, and Tab for list levels. Returns true when consumed.
     */
    internal fun onPreviewKeyEvent(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown) {
            // A caret the keyboard moves while a pointer is held down is not the pointer's.
            pressCaretCorrectionArmed = false
            notePhysicalKeyEvent()
        }

        // Undo/redo shortcuts - intercepted before BasicTextField's built-in handler
        // so rich-model snapshots rewind instead of plain-text TextFieldValue state.
        if (!suppressUndoShortcuts && event.type == KeyEventType.KeyDown && !event.isAltPressed) {
            val modifier = event.isMetaPressed || event.isCtrlPressed
            if (modifier) {
                when (event.key) {
                    Key.Z if !event.isShiftPressed -> {
                        history.undo()
                        return true
                    }

                    Key.Z if event.isShiftPressed -> {
                        history.redo()
                        return true
                    }
                }
            }
        }

        // Undo rejects a suggested text that is still arriving. Other keys do not change it, only the selection.
        if (isTextLocked && (event.key == Key.Tab || event.key == Key.Backspace)) return true

        // The paragraph keys (Ctrl or Alt with Up or Down, Shift to extend): the framework
        // answers them from the newlines of the visible text, which has none outside
        // single-paragraph mode.
        if (event.type == KeyEventType.KeyDown && !singleParagraphMode && isParagraphNavigationKey(event)) {
            val up = event.key == Key.DirectionUp || event.key == Key.NumPadDirectionUp
            val target = paragraphNavigationTarget(selection, up = up)
            if (target != null) {
                selection = if (event.isShiftPressed) TextRange(selection.start, target) else TextRange(target)
                return true
            }
        }

        // Give trigger-suggestions popup first refusal on key events while a query is active.
        // Popup handlers return true when they consume the event (↑/↓/Enter/Esc navigation).
        triggerKeyHandler?.invoke(event)?.let { handled ->
            if (handled) return true
        }

        if (event.type != KeyEventType.KeyDown)
            return false

        if (event.key == Key.Backspace) return leaveQuoteAtTextStart()

        if (event.key != Key.Tab)
            return false

        if (
            event.isMetaPressed ||
            event.isCtrlPressed ||
            event.isAltPressed
        )
            return false

        if (!isList)
            return false

        if (event.isShiftPressed && canDecreaseListLevel())
            decreaseListLevel()
        else if (!event.isShiftPressed && canIncreaseListLevel())
            increaseListLevel()
        else
            return false

        return true
    }

    /** Backspace before the first character changes no text, so the quote there is left from the key itself. */
    private fun leaveQuoteAtTextStart(): Boolean {
        if (textFieldValue.selection != TextRange.Zero) return false
        val first = richParagraphList.firstOrNull() ?: return false
        if (first.quote == null || first.type.startText.isNotEmpty()) return false
        recordHistory(CommitTrigger.Structural) { changeQuotes(withWholeCodeBlocks(listOf(first))) { null } }
        return true
    }

    private fun isParagraphNavigationKey(event: KeyEvent): Boolean {
        if (event.isMetaPressed || event.isCtrlPressed == event.isAltPressed) return false
        return when (event.key) {
            Key.DirectionUp, Key.NumPadDirectionUp, Key.DirectionDown, Key.NumPadDirectionDown -> true
            else -> false
        }
    }

    /**
     * Checks weather the list level can be increased or not.
     *
     * @param paragraphs the list of paragraphs to check.
     * @return true if the list level can be increased, false otherwise.
     */
    internal fun canIncreaseListLevel(
        paragraphs: List<RichParagraph> = getTextParagraphs(selection),
    ): Boolean {
        if (paragraphs.isEmpty())
            return false

        val firstParagraph = paragraphs.first()
        val firstParagraphType = firstParagraph.type
        val firstParagraphIndex = richParagraphList.indexOf(firstParagraph)

        if (firstParagraphIndex == -1 || firstParagraphType !is ConfigurableListLevel)
            return false

        val previousParagraph = richParagraphList.getOrNull(firstParagraphIndex - 1)

        // The previous paragraph must be a list, otherwise we can't increase the list level
        if (
            previousParagraph == null ||
            previousParagraph.openListDepth == 0 ||
            firstParagraph.isQuoteEdge(previousParagraph)
        )
            return false

        // The first paragraph must have the same or lower list level than the previous one
        if (firstParagraphType.level > previousParagraph.openListDepth)
            return false

        var paragraphIndex = firstParagraphIndex
        paragraphs.fastForEachIndexed { index, paragraph ->
            val paragraphType = paragraph.type

            // The first item of a quote, or below a divider, has no item above it to be nested in.
            // [paragraphs] can come without the dividers between them.
            if (index > 0) {
                paragraphIndex++
                if (richParagraphList.getOrNull(paragraphIndex) !== paragraph || richParagraphList.isQuoteEdge(paragraphIndex))
                    return false
            }

            // All paragraphs must be ConfigurableListLevel
            if (paragraphType !is ConfigurableListLevel)
                return false

            // TODO: Maybe in the future we can remove this condition
            // The paragraph must have the same or higher list level than the first paragraph
            if (paragraphType.level < firstParagraphType.level)
                return false
        }

        return true
    }

    /**
     * Checks weather the list level can be decreased or not.
     *
     * @param paragraphs the list of paragraphs to check.
     * @return true if the list level can be decreased, false otherwise.
     */
    internal fun canDecreaseListLevel(
        paragraphs: List<RichParagraph> = getTextParagraphs(selection),
    ): Boolean {
        if (paragraphs.isEmpty())
            return false

        paragraphs.fastForEach { paragraph ->
            val paragraphType = paragraph.type

            // All paragraphs must be ConfigurableListLevel
            if (paragraphType !is ConfigurableListLevel)
                return false

            // The paragraph list level must be at least 2
            if (paragraphType.level < 2)
                return false
        }

        // An item in a quote stays in the list items that the quote is in.
        return paragraphs.all { it.nesting > it.outerListDepth }
    }

    private fun updateParagraphType(
        paragraph: RichParagraph,
        newType: ParagraphType,
        textFieldValue: TextFieldValue,
    ): TextFieldValue {
        val edits = MarkerEdits(textFieldValue)
        updateParagraphType(paragraph, newType, edits)
        return edits.result()
    }

    private fun updateParagraphType(
        paragraph: RichParagraph,
        newType: ParagraphType,
        edits: MarkerEdits,
        textLengthBefore: Int = this.textFieldValue.text.length,
    ) {
        val paragraphOldStartTextLength = paragraph.type.startText.length
        val paragraphFirstChildStartIndex =
            (paragraph.getFirstNonEmptyChild()?.textRange?.min
                ?.let { edits.currentOffset(it, textLengthBefore) }
                ?: edits.selectionMin).coerceAtLeast(0)

        // Renumbering an ordered item is not a change of its kind, so its <br> lines stay with it
        val isRenumber = paragraph.type is OrderedList && newType is OrderedList

        if (newType !is ConfigurableListLevel) paragraph.leaveList()
        paragraph.type = newType

        // A paragraph change means this and its trailing <br> continuations are independent now
        if (isRenumber) paragraph.isFromLineBreak = false else clearLineBreakContinuations(paragraph)

        // If the paragraph type start text length didn't change, we don't need to update the text field value
        if (paragraphOldStartTextLength == newType.startText.length)
            return

        edits.replaceMarker(
            contentStart = paragraphFirstChildStartIndex,
            oldLength = paragraphOldStartTextLength,
            newMarker = newType.startText,
        )
    }

    /**
     * Temporarily stores the new text field value, before it is validated.
     */
    private var tempTextFieldValue = textFieldValue

    /**
     * Armed when [checkForParagraphs] inserts a new list paragraph's startText.
     * Some IMEs (Samsung) echo that programmatic insertion back as a removal of
     * exactly those characters; [handleRemovingCharacters] absorbs the echo instead
     * of demoting the paragraph. Not cleared per echo (persistent IMEs re-send it);
     * cleared once the user actually types. Credit: tfkci, PR #722.
     */
    private var justInsertedListParagraph = false

    /**
     * Handles the new text field value.
     *
     * @param newTextFieldValue the new text field value.
     */
    private fun classifyTextChange(newTextFieldValue: TextFieldValue): CommitTrigger? {
        val oldText = textFieldValue.text
        val newText = newTextFieldValue.text
        return when {
            newText.length > oldText.length -> {
                val delta = newText.length - oldText.length
                val caret = newTextFieldValue.selection.min
                val start = (caret - delta).coerceAtLeast(0)
                val added = newText.substring(start, caret.coerceAtMost(newText.length))
                if (added.contains('\n')) CommitTrigger.LineBreak
                else CommitTrigger.Typing(addedText = added, caret = caret)
            }

            newText.length < oldText.length ->
                CommitTrigger.Delete(caret = newTextFieldValue.selection.min)
            // Same-length replacement (autocorrect rewrite): its own undo group.
            newText != oldText ->
                CommitTrigger.Structural

            newTextFieldValue.selection != textFieldValue.selection ->
                CommitTrigger.SelectionJump

            else -> null
        }
    }

    /**
     * Legacy bridge for whole-[TextFieldValue] updates: the public text-mutation API, the
     * platform clipboard managers, and the test suites that predate BTF2. User input no
     * longer arrives here; the editor's `InputTransformation` reports it per change through
     * `applyChangeList`. The value is diffed into one contiguous edit and replayed through
     * the same primitives, so both entry points share one implementation.
     *
     * With rich clipboard disabled, stashed HTML is ignored and the pasted text flows
     * through the normal insertion path, inheriting styles at the caret like typed text.
     */
    internal fun onTextFieldValueChange(newTextFieldValue: TextFieldValue) {
        val pendingHtml = pendingClipboardHtml.takeIf { config.richPasteEnabled }
        if (
            pendingHtml != null &&
            isPasteTextChange(textFieldValue, newTextFieldValue, pendingClipboardPlainText)
        ) {
            recordHistoryForInput(CommitTrigger.Paste) {
                handleRecognizedPaste(pendingHtml)
            }
            return
        }
        // The change wasn't the announced paste (or none was pending): a stale stash must
        // not survive to misclassify a later, unrelated change as a paste.
        pendingClipboardHtml = null
        pendingClipboardPlainText = null

        // Everything derived from the old value has to be read before the tree mutates.
        val replacedStyles = captureReplacedSelectionStyles(textFieldValue, newTextFieldValue)
        val trigger = classifyTextChange(newTextFieldValue)
        val delta = diffTextFieldValues(textFieldValue, newTextFieldValue)
        val changesText = !delta.originalRange.collapsed || delta.newText.isNotEmpty()

        recordHistoryForInput(trigger) {
            if (changesText) {
                applyChange(originalRange = delta.originalRange, newText = delta.newText)
                if (replacedStyles != null) applyReplacedSelectionStyles(replacedStyles)
                // An edit whose caller placed the caret away from the edit's own end (an
                // IME reporting a caret past the text it inserted, a programmatic replace
                // selecting its result) keeps the caller's caret.
                if (
                    textFieldValue.text == newTextFieldValue.text &&
                    textFieldValue.selection != newTextFieldValue.selection
                ) {
                    selection = newTextFieldValue.selection
                }
            } else {
                applyShimSelectionChange(newTextFieldValue.selection)
            }
        }

        if (changesText) {
            applyTypingShortcuts(inserted = delta.newText)
            noteImeEdit(caret = textFieldValue.selection.min)
        }
    }

    /**
     * The difference of two [TextFieldValue]s as one contiguous edit. IME batch edits can change text away
     * from the selection, so the selection alone cannot locate the change (#716). It only decides where an
     * edit went that fits in several places, such as a `-` typed in front of the hidden text of a divider.
     */
    private fun diffTextFieldValues(old: TextFieldValue, new: TextFieldValue): InputDelta =
        differingPart(original = old.text, rewritten = new.text, caret = new.selection.min)
            ?: InputDelta(originalRange = TextRange(new.selection.min.coerceAtMost(old.text.length)), newText = "")

    /**
     * A selection-only value update from the legacy bridge. Platform gesture selections
     * reach BTF2 through the editor's selection observer instead, but the bridge is still
     * the path the pre-BTF2 selection suites drive, so it keeps the same corrections the
     * observer applies.
     */
    private fun applyShimSelectionChange(newSelection: TextRange) {
        selection = adjustGestureSelection(
            selection = newSelection,
            previousSelection = textFieldValue.selection,
        )
    }

    /**
     * Whether the change from [old] to [new] is the paste that follows a clipboard read.
     * With [expectedPlainText] available, a paste is recognized structurally: the old
     * selection replaced by exactly that text (newline-normalized), which also covers
     * pastes shorter than the replaced selection. Without it, the legacy grow-only
     * heuristic applies, which keeps a stale stash from hijacking typing or deletion.
     */
    private fun isPasteTextChange(
        old: TextFieldValue,
        new: TextFieldValue,
        expectedPlainText: String?,
    ): Boolean {
        if (expectedPlainText == null)
            return new.text.length > old.text.length

        val selMin = old.selection.min
        val selMax = old.selection.max
        val insertedLength = new.text.length - (old.text.length - (selMax - selMin))
        if (insertedLength <= 0 || selMin + insertedLength > new.text.length) return false
        if (!new.text.regionMatches(0, old.text, 0, selMin)) return false
        if (!new.text.regionMatches(selMin + insertedLength, old.text, selMax, old.text.length - selMax)) return false

        val inserted = new.text.substring(selMin, selMin + insertedLength)
        return inserted.normalizeNewlinesForPaste() == expectedPlainText.normalizeNewlinesForPaste()
    }

    internal fun String.normalizeNewlinesForPaste(): String =
        replace("\r\n", "\n").replace('\r', '\n')

    /**
     * The styles of the first character an edit is about to replace, captured before the tree
     * mutates so the inserted text can inherit them (the platform typing-attributes convention)
     * instead of the style before the caret.
     */
    internal class ReplacedSelectionStyles(
        val insertedRange: TextRange,
        /**
         * The text length the replacement alone leads to. Another length after the edit means it
         * also rewrote text around it (a list prefix dropped, a list left), so [insertedRange]
         * no longer names the inserted text.
         */
        val expectedTextLength: Int,
        val spanStyle: SpanStyle,
        val richSpanStyle: RichSpanStyle,
        /**
         * Set when the range starts on a paragraph separator, which has no style of its own:
         * the captured style is the next paragraph's and applies only if the inserted text
         * lands in it. When the separator's removal merges that paragraph into the one
         * above, the text keeps the style it was given there instead.
         */
        val separatorParagraph: RichParagraph? = null,
    )

    /**
     * The replaced range is the old selection when it describes the edit (typing or pasting
     * over it), else the changed region of the text: an IME autocorrect or suggestion pick
     * rewrites a word while the caret stays collapsed.
     */
    private fun captureReplacedSelectionStyles(
        old: TextFieldValue,
        new: TextFieldValue,
    ): ReplacedSelectionStyles? {
        if (new.text == old.text) return null
        val replacement = selectionReplacement(old, new)
            ?: diffReplacement(old.text, new.text)
            ?: return null
        return captureReplacedSelectionStyles(
            replacedRange = replacement.replacedRange,
            insertedLength = replacement.insertedLength,
        )
    }

    /** The characters an edit replaced and the length of the text that took their place. */
    private class Replacement(val replacedRange: TextRange, val insertedLength: Int)

    /** [old]'s non-collapsed selection when [new]'s text took its place, or null. */
    private fun selectionReplacement(old: TextFieldValue, new: TextFieldValue): Replacement? {
        val selMin = old.selection.min
        val selMax = old.selection.max
        if (selMin == selMax) return null
        val insertedLength = new.text.length - (old.text.length - (selMax - selMin))
        if (insertedLength <= 0 || selMin + insertedLength > new.text.length) return null
        if (!new.text.regionMatches(0, old.text, 0, selMin)) return null
        if (!new.text.regionMatches(selMin + insertedLength, old.text, selMax, old.text.length - selMax)) return null
        return Replacement(TextRange(selMin, selMax), insertedLength)
    }

    /**
     * The characters of [oldText] that [newText] replaced, from the common prefix and suffix,
     * or null for a pure insertion or removal.
     */
    private fun diffReplacement(oldText: String, newText: String): Replacement? {
        val maxCommon = minOf(oldText.length, newText.length)
        var prefix = 0
        while (prefix < maxCommon && oldText[prefix] == newText[prefix]) prefix++
        var suffix = 0
        while (
            suffix < maxCommon - prefix &&
            oldText[oldText.lastIndex - suffix] == newText[newText.lastIndex - suffix]
        ) suffix++
        val removedLength = oldText.length - prefix - suffix
        val insertedLength = newText.length - prefix - suffix
        if (removedLength <= 0 || insertedLength <= 0) return null
        return Replacement(TextRange(prefix, prefix + removedLength), insertedLength)
    }

    /**
     * Core of [captureReplacedSelectionStyles]: captures the styles at the start of
     * [replacedRange] so text of [insertedLength] replacing it can inherit them. Shared by the
     * shim overload above (which derives the range from the old selection or by prefix/suffix
     * diffing two [TextFieldValue]s) and the ChangeList replay in EditPipeline.kt (which
     * already has the range as a buffer delta).
     */
    @OptIn(ExperimentalRichTextApi::class)
    internal fun captureReplacedSelectionStyles(
        replacedRange: TextRange,
        insertedLength: Int,
    ): ReplacedSelectionStyles? {
        val selMin = replacedRange.min
        val selectionStartSpan = getRichSpanByTextIndex(selMin, true) ?: return null
        return ReplacedSelectionStyles(
            insertedRange = TextRange(selMin, selMin + insertedLength),
            expectedTextLength = textFieldValue.text.length - replacedRange.length + insertedLength,
            spanStyle = selectionStartSpan.fullSpanStyle,
            richSpanStyle = selectionStartSpan.inheritableStyle,
            separatorParagraph =
                selectionStartSpan.paragraph.takeIf { isParagraphSeparatorIndex(selMin) },
        )
    }

    /** The link, code or other style around a span, or its mark when there is none. */
    private val RichSpan.inheritableStyle: RichSpanStyle
        get() = fullStyle.takeUnless { it is RichSpanStyle.Default } ?: storedStyle

    /**
     * Restyles the text that replaced a selection to the captured selection-start styles.
     * Runs inside the surrounding history record, so the edit stays a single undo entry.
     * Rich span styles are only inherited when they accept edge text and are not atomic,
     * so replacing a whole link or image never linkifies or atomizes the typed text.
     */
    @OptIn(ExperimentalRichTextApi::class)
    internal fun applyReplacedSelectionStyles(replaced: ReplacedSelectionStyles) {
        if (textFieldValue.text.length != replaced.expectedTextLength) return
        val range = replaced.insertedRange
        val insertedSpan = getRichSpanByTextIndex(range.min, true) ?: return
        val separatorParagraph = replaced.separatorParagraph
        if (separatorParagraph != null && insertedSpan.paragraph !== separatorParagraph) return
        val currentSpanStyle = insertedSpan.fullSpanStyle
        val currentRichSpanStyle = insertedSpan.inheritableStyle

        val inheritRich = replaced.richSpanStyle.acceptsNewTextAtEdges && !replaced.richSpanStyle.isAtomic
        val spanDiffers = currentSpanStyle != replaced.spanStyle
        val richDiffers = inheritRich && currentRichSpanStyle != replaced.richSpanStyle
        if (!spanDiffers && !richDiffers) return

        val wasSuppressed = suppressHistoryRecording
        suppressHistoryRecording = true
        val oldToAddRichSpanStyle = toAddRichSpanStyle
        val oldToRemoveRichSpanStyleKClass = toRemoveRichSpanStyleKClass
        val oldToClearRichSpanStyles = toClearRichSpanStyles
        try {
            if (spanDiffers) {
                if (currentSpanStyle != SpanStyle()) removeSpanStyle(currentSpanStyle, range)
                if (replaced.spanStyle != SpanStyle()) addSpanStyle(replaced.spanStyle, range)
            }
            if (richDiffers) {
                if (currentRichSpanStyle !is RichSpanStyle.Default)
                    removeRichSpan(currentRichSpanStyle, range, clearAll = true)
                if (replaced.richSpanStyle !is RichSpanStyle.Default) addRichSpan(replaced.richSpanStyle, range)
            }
        } finally {
            toAddRichSpanStyle = oldToAddRichSpanStyle
            toRemoveRichSpanStyleKClass = oldToRemoveRichSpanStyleKClass
            toClearRichSpanStyles = oldToClearRichSpanStyles
            suppressHistoryRecording = wasSuppressed
        }
    }

    /**
     * Applies a recognized paste: replaces the current selection with [pendingHtml],
     * suppressing nested history captures so the remove+insert is a single undo group
     * attributable to the top-level [CommitTrigger.Paste]. Shared by the
     * [onTextFieldValueChange] bridge and the ChangeList replay in EditPipeline.kt.
     *
     * The replayed range is read once from the pending-aware [textFieldValue], not from the
     * public [selection] getter: the ChangeList replay runs under [skipTextFieldStateSync], so
     * the range it announced only reached [pendingSelectionDuringSync] and the buffer still
     * holds the pre-edit selection. The removal uses that read and leaves the caret where the content goes,
     * so a paste that replaces a composition wider than the caret cannot land astray.
     */
    internal fun handleRecognizedPaste(pendingHtml: String) {
        pendingClipboardHtml = null
        pendingClipboardPlainText = null
        val pasteSelection = textFieldValue.selection
        val wasSuppressed = suppressHistoryRecording
        suppressHistoryRecording = true
        try {
            removeTextRange(pasteSelection)
            // Not where the selection began: a break beside a divider can stay, and the marker of an item can go too.
            insertHtml(html = pendingHtml, position = textFieldValue.selection.min)
        } finally {
            suppressHistoryRecording = wasSuppressed
        }
    }

    internal fun insertText(at: Int, text: String) {
        val current = textFieldValue
        tempTextFieldValue = current.copy(
            text = current.text.substring(0, at) + text + current.text.substring(at),
            selection = TextRange(at + text.length),
        )
        handleAddingCharacters(
            startTypeIndex = at,
            typedCharsCount = text.length,
        )
        updateTextFieldValue()
    }

    internal fun deleteRange(range: TextRange) {
        val current = textFieldValue
        tempTextFieldValue = current.copy(
            text = current.text.removeRange(range.min, range.max),
            selection = TextRange(range.min),
        )
        handleRemovingCharacters(
            minRemoveIndex = range.min,
            removedCharsCount = range.max - range.min,
        )
        updateTextFieldValue()
    }

    /**
     * Backspace and Delete at a line break beside a divider remove the divider. Removing the line
     * break alone would put the other line beside the divider, where it cannot be.
     */
    private fun removeDividerBeside(range: TextRange): Boolean {
        val caret = textFieldValue.selection
        if (isRemovedByCode || singleParagraphMode || range.length != 1) return false
        if (styledRichSpanList.none { it.richSpanStyle is DividerSpanStyle }) return false
        val ranges = annotatedString.paragraphStyles
        if (ranges.size != richParagraphList.size) return false
        val belowIndex = ranges.binarySearch { it.start.compareTo(range.max) }
        if (belowIndex <= 0) return false
        val above = richParagraphList[belowIndex - 1]
        val below = richParagraphList[belowIndex]
        // The line break can also be selected, which works like Delete in front of it.
        val isBackspace = caret.collapsed && caret.min == range.max
        val isSelected = caret.min == range.min && caret.max == range.max
        if (!isBackspace && !isSelected && (!caret.collapsed || caret.min != range.min)) return false
        val index = when {
            // An empty line beside a divider goes away instead, but not with Backspace on that line.
            above.isDivider && (isBackspace || !below.isEmpty()) -> belowIndex - 1
            below.isDivider && !above.isEmpty() -> belowIndex
            else -> return false
        }

        val divider = richParagraphList[index]
        val next = richParagraphList.getOrNull(index + 1)
        val unknownBlock = divider.unknownBlock?.takeIf { it.isWithoutText }
        val canMoveBlock = next != null && next.isEmpty() && next.unknownBlock == null &&
            next.quote == divider.quote?.next() && next.nesting == divider.nesting
        val keepsLine = unknownBlock != null && !canMoveBlock
        if (keepsLine) {
            // The divider was put on the line of a block without text, which stays.
            divider.children.clear()
            divider.children += RichSpan(paragraph = divider)
        } else {
            if (unknownBlock != null) next?.unknownBlock = unknownBlock
            richParagraphList.removeAt(index)
            // The first line of a quote says where the quote starts.
            val quote = divider.quote
            if (quote?.isQuoteStart == true && next?.quote == quote.next()) next.quote = quote
        }
        closeListLevelGapsBelow(anchorIndex = index - 1)
        tempTextFieldValue = textFieldValue.copy(
            text = computeTextFromTree(),
            selection = TextRange(
                when {
                    index == belowIndex -> range.min
                    keepsLine -> ranges[index].start + 1
                    else -> ranges[index].start
                }
            ),
        )
        checkOrderedListsNumbers(startParagraphIndex = index - 1, endParagraphIndex = index)
        updateTextFieldValue()
        return true
    }

    /**
     * This range without the line breaks that keep text off the line of a divider. What is left of a line whose
     * start is deleted together with the break above it stays there, with its own heading, marker and alignment.
     */
    private fun TextRange.withoutBreaksBesideDividers(): TextRange {
        if (collapsed || singleParagraphMode) return this
        if (styledRichSpanList.none { it.richSpanStyle is DividerSpanStyle }) return this
        val ranges = annotatedString.paragraphStyles
        if (ranges.size != richParagraphList.size) return this
        fun indexAt(offset: Int): Int =
            ranges.binarySearch { it.start.compareTo(offset) }.let { if (it >= 0) it else -it - 2 }.coerceAtLeast(0)
        fun contentStart(index: Int) = ranges[index].start + richParagraphList[index].type.startText.length
        fun contentEnd(index: Int) = ranges.getOrNull(index + 1)?.let { it.start - 1 } ?: annotatedString.text.length

        var start = min
        var end = max
        val below = indexAt(start + 1)
        if (
            below > 0 && ranges[below].start == start + 1 &&
            richParagraphList[below - 1].isDivider && end < contentEnd(indexAt(end))
        )
            start = contentStart(below).coerceAtMost(end)
        val last = indexAt(end)
        if (
            start < end && last > 0 && ranges[last].start == end &&
            richParagraphList[last].isDivider && start > contentStart(indexAt(start))
        )
            end--
        return TextRange(start, end)
    }

    /**
     * Applies a single edit delta: replaces [originalRange] in the current text with [newText].
     * Shared entry point for the BTF2 InputTransformation (via applyChangeList) and the
     * [onTextFieldValueChange] bridge. Composes deleteRange and insertText; reversed ranges
     * are normalised.
     */
    internal fun applyChange(originalRange: TextRange, newText: String) {
        val textLength = textFieldValue.text.length
        require(originalRange.min in 0..textLength && originalRange.max in 0..textLength) {
            "applyChange: range $originalRange out of bounds for text of length $textLength"
        }
        val snappedRange = snapToAtomicSpans(TextRange(originalRange.min, originalRange.max))
        // The IME startText echo is only absorbed until the user actually types; an edit
        // that inserts something disarms it, before the removal half can read it.
        if (newText.isNotEmpty()) justInsertedListParagraph = false
        if (newText.isEmpty() && leaveQuoteOnBackspace(snappedRange.min, snappedRange.max)) return
        if (newText.isEmpty() && removeDividerBeside(snappedRange)) return
        val normalizedRange = snappedRange.withoutBreaksBesideDividers()
        if (!normalizedRange.collapsed) {
            deleteRange(normalizedRange)
        } else if (!snappedRange.collapsed) {
            updateTextFieldValue(textFieldValue.copy(selection = normalizedRange))
        }
        if (newText.isNotEmpty()) {
            // The removal may have rewritten the text around it (a list prefix dropped, a
            // list renumbered), so the delta's own index can be stale by then; the caret
            // the removal left is where the replacement belongs.
            val insertAt =
                if (normalizedRange.collapsed)
                    normalizedRange.min
                else
                    textFieldValue.selection.min.coerceIn(0, textFieldValue.text.length)
            insertText(at = insertAt, text = newText)
        }
    }

    /**
     * True when a selection change matches the IME "trailing space refresh" a suggestion
     * pick performs at a paragraph end (#779): the caret steps across the paragraph
     * separator while either the picked word's composition, ending exactly at the
     * boundary, was just committed (single-batch pick, or a commit observed on its own
     * moments before the step), or an IME edit that ended exactly at the boundary happened
     * moments before (split pick: the word commit arrives as a buffer change and the space
     * refresh as a bare caret move). Plain caret navigation matches neither signal, a
     * composition that ended longer ago than the follow-up window counts as committed by
     * the user; press and hardware-key driven moves are excluded explicitly.
     */
    private fun isImeBoundarySpaceRefreshBtf2(
        previousSelection: TextRange,
        newSelection: TextRange,
    ): Boolean {
        if (singleParagraphMode) return false
        if (isWithinPressWindow()) return false
        if (pressCorrectedCaret == newSelection.min) return false
        if (!previousSelection.collapsed || !newSelection.collapsed) return false
        val boundary = previousSelection.min
        if (newSelection.min != boundary + 1) return false
        if (textFieldState.composition != null) return false

        if (!imeJustEditedAt(boundary)) return false

        if (isWithinPhysicalKeyWindow())
            return false
        return isParagraphSeparatorIndex(boundary)
    }

    /**
     * True when the IME is in the middle of a word commit ending at [boundary]: the word's
     * composition is the last one observed or ended within the follow-up window, or an IME
     * edit ended there within the window. Shared by the caret-step and the buffer-change
     * forms of the #779 space refresh.
     */
    internal fun imeJustEditedAt(boundary: Int): Boolean {
        val now = currentMonotonicMs()
        val endMs = lastCompositionEndMs
        val commitsCompositionAtBoundary =
            lastObservedComposition?.max == boundary ||
                    (lastEndedComposition?.max == boundary &&
                            endMs != null &&
                            now - endMs <= ImeEditFollowUpWindowMs)
        val lastEditMs = lastImeEditMs
        val followsImeEditAtBoundary =
            lastImeEditCaret == boundary &&
                    lastEditMs != null &&
                    now - lastEditMs <= ImeEditFollowUpWindowMs
        return commitsCompositionAtBoundary || followsImeEditAtBoundary
    }

    /**
     * Materializes the space the IME believes it committed at [boundary], so the caret
     * stays at the end of the current paragraph instead of stepping into the next one.
     */
    private fun materializeBoundarySpace(boundary: Int) {
        recordHistoryForInput(CommitTrigger.Typing(addedText = " ", caret = boundary + 1)) {
            applyChange(originalRange = TextRange(boundary), newText = " ")
        }
        selection = TextRange(boundary + 1)
    }

    /**
     * True when [index] is the position of the separator space that follows a
     * non-last paragraph in the raw text.
     */
    internal fun isParagraphSeparatorIndex(index: Int): Boolean {
        var position = 0
        for (i in 0 until richParagraphList.lastIndex) {
            position += paragraphLength(richParagraphList[i])
            if (position == index) return true
            if (position > index) return false
            position++
        }
        return false
    }

    internal fun paragraphLength(paragraph: RichParagraph): Int {
        fun spanLength(span: RichSpan): Int =
            span.text.length + span.children.sumOf { spanLength(it) }
        return paragraph.type.startRichSpan.text.length +
                paragraph.children.sumOf { spanLength(it) }
    }

    /**
     * Handles updating the text field value and all the related states such as the [annotatedString] to reflect the new text field value.
     *
     * @param newTextFieldValue the new text field value.
     * @param endsComposition whether a divider gets its own line also while a word is composed beside it.
     */
    private fun updateTextFieldValue(
        newTextFieldValue: TextFieldValue = tempTextFieldValue,
        endsComposition: Boolean = false,
    ) {
        tempTextFieldValue = newTextFieldValue

        if (!singleParagraphMode) {
            // Check for paragraphs
            checkForParagraphs()

            val hasDividers = styledRichSpanList.any { it.richSpanStyle is DividerSpanStyle }
            if (hasDividers && (skipTextFieldStateSync || (textFieldState.composition != null && !endsComposition))) {
                // See [separateDividersAfterInput].
                if (richParagraphList.needsSeparateDividers()) inputsBesideDivider++
            } else if (hasDividers) {
                val edits = richParagraphList.separateDividers()
                if (edits.isNotEmpty()) {
                    tempTextFieldValue = tempTextFieldValue.copy(
                        text = computeTextFromTree(),
                        selection = tempTextFieldValue.selection.movedBy(edits),
                    )
                    // The items below a divider counted on while it was part of the item above.
                    checkOrderedListsNumbers(startParagraphIndex = -1, endParagraphIndex = richParagraphList.lastIndex)
                }
            }
        }

        // The span tree is the source of truth for the text: re-derive it before the
        // rebuild so the two can never desync (#716 crash family). Skipped on pure
        // selection changes, the drag-selection hot path (#730).
        if (tempTextFieldValue.text != textFieldValue.text) {
            val treeText = computeTextFromTree()
            if (treeText != tempTextFieldValue.text) {
                tempTextFieldValue = tempTextFieldValue.copy(
                    text = treeText,
                    selection = TextRange(
                        tempTextFieldValue.selection.start.coerceIn(0, treeText.length),
                        tempTextFieldValue.selection.end.coerceIn(0, treeText.length),
                    ),
                )
            }
        }

        // Track the last non-collapsed selection for clipboard operations
        if (!textFieldValue.selection.collapsed) {
            lastNonCollapsedSelection = textFieldValue.selection
        }

        val hasSameDrawing = !drawingChanged
        drawingChanged = false

        if (
            hasSameDrawing &&
            tempTextFieldValue.text == textFieldValue.text &&
            tempTextFieldValue.selection != textFieldValue.selection
        ) {
            // Pure selection change: normally we only reassign textFieldValue and skip
            // rebuilding annotatedString. But the annotatedString carries a
            // selection-dependent mask that drops background colors underneath the live
            // selection (see AnnotatedStringExt.append - prevents an opaque span
            // background from hiding the system selection highlight). If either the
            // previous or the new selection is non-collapsed, the mask set differs and
            // the cached annotatedString is stale - so force a rebuild. See #635.
            // The mask only changes the output when a span has a background color;
            // the OutputTransformation reads the annotatedString, so rebuilding otherwise
            // re-styles the output mid-gesture for an unchanged rendering (#730, #731).
            val maskAffected =
                (!textFieldValue.selection.collapsed || !tempTextFieldValue.selection.collapsed) &&
                        treeHasBackgroundSpans()
            if (maskAffected) {
                updateAnnotatedString(tempTextFieldValue)
            } else {
                setTextFieldStateFromValue(text = tempTextFieldValue.text, selection = tempTextFieldValue.selection)
            }
        } else {
            // Update the annotatedString and the textFieldValue with the new values
            updateAnnotatedString(tempTextFieldValue)
        }

        // Clear un-applied styles
        toAddSpanStyle = SpanStyle()
        toRemoveSpanStyle = SpanStyle()
        toAddRichSpanStyle = RichSpanStyle.Default
        toRemoveRichSpanStyleKClass = RichSpanStyle.Default::class

        // Update current span style
        updateCurrentSpanStyle()

        // Update current paragraph style
        updateCurrentParagraphStyle()

        // Re-detect active trigger query after every edit / selection change
        refreshActiveTriggerQuery()

        // This pass already ran every side effect for the resulting selection, so the
        // observer's echo of the write must be a no-op instead of running them again.
        lastHandledSelection = textFieldValue.selection

        // Clear [tempTextFieldValue]
        tempTextFieldValue = TextFieldValue()
    }

    /**
     * Counts the edits of the user that left text beside a divider. A text field drops the composition when its text
     * is changed while it handles an input, and a keyboard on iOS and in a browser is not told: it goes on with its
     * word, which is then in the text twice. So the text gets its own line when the word is finished.
     */
    internal var inputsBesideDivider: Int by mutableIntStateOf(0)

    internal fun separateDividersAfterInput() {
        // Without such an edit there is nothing to look for in the document.
        if (inputsBesideDivider == 0 || textFieldState.composition != null) return
        separateWordBesideDivider()
    }

    /**
     * Gives a word that is still composed beside a divider its own line, for a change that an app makes to whole
     * paragraphs. Such a change writes to the text field, which ends the composition anyway. Returns where [position] is then.
     */
    private fun separateWordBesideDivider(position: Int = 0): Int = separateWordBesideDivider(TextRange(position)).start

    private fun separateWordBesideDivider(range: TextRange): TextRange {
        // The input that leaves the word there is still being handled.
        if (inputsBesideDivider == 0 || skipTextFieldStateSync) return range
        inputsBesideDivider = 0
        if (!richParagraphList.needsSeparateDividers()) return range
        val movedRange = richParagraphList.withSeparatedDividers(range)
        keepingStagedStyles { updateTextFieldValue(textFieldValue, endsComposition = true) }
        return movedRange
    }

    /**
     * True when any span resolves to a [SpanStyle] with a specified background color,
     * the only case the #635 selection mask changes the rendered output.
     */
    private fun treeHasBackgroundSpans(): Boolean {
        fun spanHasBackground(richSpan: RichSpan): Boolean {
            if (richSpan.spanStyle.background.isSpecified) return true

            val richSpanStyle = richSpan.richSpanStyle
            val resolvedStyle =
                if (richSpanStyle is RichSpanStyle.Token)
                    findTrigger(richSpanStyle.triggerId)?.style(config)
                        ?: richSpanStyle.getSpanStyle(config)
                else
                    richSpanStyle.getSpanStyle(config)
            if (resolvedStyle.background.isSpecified) return true

            return richSpan.children.any { spanHasBackground(it) }
        }

        return richParagraphList.any { paragraph ->
            config.headingSpanStyleFor(paragraph.headingStyle)?.background?.isSpecified == true ||
                    paragraph.children.any { spanHasBackground(it) }
        }
    }

    /**
     * The paragraph style [richParagraph] renders with. A heading restyled by
     * [RichTextConfig.headingTextStyles] takes the paragraph part of that style underneath
     * its own, so an alignment set on the heading itself still wins.
     */
    private fun renderedParagraphStyle(richParagraph: RichParagraph, index: Int): ParagraphStyle {
        // The line of a divider begins where its text does, so centered text around it does not move it.
        if (richParagraph.isDivider)
            return richParagraph.paragraphStyle.copy(textAlign = TextAlign.Start)
                .indentedBy(richParagraph.quoteIndent(config.quoteStyle))
                .indentedBy(richParagraph.listIndent(config))
        val headingTextStyle = config.headingTextStyleFor(richParagraph.headingStyle)
        val paragraphStyle =
            if (headingTextStyle == null)
                richParagraph.paragraphStyle
            else
                headingTextStyle.toParagraphStyle().merge(richParagraph.paragraphStyle)
        return paragraphStyle
            .merge(richParagraph.type.getStyle(config))
            .merge(richParagraphList.codeBlockEdgeStyle(index))
            .indentedBy(richParagraph.quoteIndent(config.quoteStyle))
            .indentedBy(richParagraph.listIndent(config))
    }

    /** The style of the bullet, number or checkbox of [paragraph]. It has the color of a quote like the text does. */
    private fun listMarkerSpanStyle(
        paragraph: RichParagraph,
        headingSpanStyle: SpanStyle? = config.headingSpanStyleFor(paragraph.headingStyle),
    ): SpanStyle {
        val behavior = config.listMarkerStyleBehavior
        val style = paragraph.getListMarkerSpanStyle(behavior, config.listMarkerStyle, headingSpanStyle)
        if (behavior != ListMarkerStyleBehavior.InheritFromText) return style
        return paragraph.quoteSpanStyle(config.quoteStyle)?.merge(style) ?: style
    }

    /** The style every character of [richParagraph] starts from. */
    private fun renderedBaseSpanStyle(richParagraph: RichParagraph, headingSpanStyle: SpanStyle?): SpanStyle {
        val baseStyle = headingSpanStyle ?: richParagraph.baseSpanStyle(config)
        return richParagraph.quoteSpanStyle(config.quoteStyle)?.merge(baseStyle) ?: baseStyle
    }

    private inner class HistoryHostImpl : RichTextHistoryHost {
        private var last: RichTextSnapshot? = null

        override fun captureState(timestampMs: Long): RichTextSnapshot =
            RichTextSnapshot.capture(
                previous = last,
                paragraphs = richParagraphList,
                selection = textFieldValue.selection,
                composition = textFieldValue.composition,
                toAddSpanStyle = toAddSpanStyle,
                toAddRichSpanStyle = toAddRichSpanStyle,
                timestampMs = timestampMs,
            ).also { last = it }

        override fun forgetLastState() {
            last = null
        }

        override fun restoreState(snapshot: RichTextSnapshot) {
            restoreSnapshot(snapshot)
        }
    }

    internal fun restoreSnapshot(snapshot: RichTextSnapshot) {
        suppressHistoryRecording = true
        try {
            val copied = snapshot.paragraphs.mapTo(mutableListOf()) { it.deepCopy() }
            // A snapshot of an edit beside a divider is from before the text got its own line.
            val edits = if (singleParagraphMode) emptyList() else copied.separateDividers()
            val selection = snapshot.selection.movedBy(edits)

            // Delegate to the canonical rebuild path, which recomputes annotatedString
            // and textFieldValue.text honoring each paragraph's startText (list prefix,
            // etc.) and inter-paragraph separators. Hand-rolling this here previously
            // caused text-length mismatches crashing [updateAnnotatedString].
            updateRichParagraphList(copied)

            // updateRichParagraphList resets selection to a single caret; restore the
            // snapshot's selection, clamped to the rebuilt text.
            val textLen = textFieldValue.text.length
            val clampedSelection = TextRange(
                selection.start.coerceIn(0, textLen),
                selection.end.coerceIn(0, textLen),
            )
            setTextFieldStateFromValue(text = textFieldValue.text, selection = clampedSelection)
            tempTextFieldValue = textFieldValue
            if (edits.isNotEmpty()) {
                checkOrderedListsNumbers(startParagraphIndex = -1, endParagraphIndex = richParagraphList.lastIndex)
                updateTextFieldValue(tempTextFieldValue)
            }

            // Re-apply staged styles from the snapshot. updateRichParagraphList clears
            // these to defaults; we want the caret to remember the user's staged formatting.
            toAddSpanStyle = snapshot.toAddSpanStyle
            toAddRichSpanStyle = snapshot.toAddRichSpanStyle

            updateCurrentSpanStyle()
            updateCurrentParagraphStyle()
            refreshActiveTriggerQuery()

            lastHandledSelection = textFieldValue.selection

            tempTextFieldValue = TextFieldValue()
        } finally {
            suppressHistoryRecording = false
        }
    }

    /**
     * Captures the pre-mutation snapshot if the caller is an outer public-API entry.
     * Returns `null` if recording is suppressed or we are already inside a recording
     * call (nested mutation, should be attributed to the outer commit).
     */
    private fun beginHistoryRecord(): RichTextSnapshot? {
        if (suppressHistoryRecording || historyRecordingDepth > 0) return null
        // Whatever changes the document next builds on the suggested text, so that text is kept.
        suggestedEdit?.accept()
        // Without a history to add to, the copy of the document would be thrown away.
        if (history.limit == 0) return null
        historyRecordingDepth++
        return history.captureForCommit(timestampMs = currentMonotonicMs())
    }

    /**
     * Completes a recording started by [beginHistoryRecord]. If [before] is `null`
     * the call was nested / suppressed and nothing is committed.
     */
    private fun finishHistoryRecord(trigger: CommitTrigger, before: RichTextSnapshot?) {
        if (before == null) return
        historyRecordingDepth--
        history.onCommit(trigger, before)
        history.onAfterCommit(trigger)
    }

    /**
     * Records [block] as one history commit attributed to [trigger], or runs it unrecorded
     * when [trigger] is `null` (e.g. a change classified as no-op). Keeps [beginHistoryRecord]
     * and [finishHistoryRecord] private while letting the EditPipeline.kt extension functions
     * record history for the ChangeList replay.
     */
    internal inline fun <T> recordHistoryForInput(trigger: CommitTrigger?, block: () -> T): T {
        val before = if (trigger != null) beginHistoryRecord() else null
        return try {
            block()
        } finally {
            if (trigger != null) finishHistoryRecord(trigger, before)
        }
    }

    /** [recordHistory] for a change to the selected paragraphs, which a divider is never part of. */
    private inline fun recordParagraphChange(trigger: CommitTrigger, block: () -> Unit) {
        separateWordBesideDivider()
        recordHistory(trigger, block = block)
    }

    private inline fun <T> recordHistory(
        trigger: CommitTrigger,
        enabled: Boolean = true,
        block: () -> T,
    ): T {
        // When [enabled] is false the mutation is known a priori to only touch
        // staged state (e.g. span styles bags) without changing the paragraph tree -
        // recording it would produce a phantom undo step that confuses users. We
        // still seal the pending coalesced typing group so the toggle acts as a
        // natural break between typing bursts, matching how most editors behave.
        val before = if (enabled) beginHistoryRecord() else null
        return try {
            block()
        } finally {
            if (before != null) {
                finishHistoryRecord(trigger, before)
            } else if (enabled.not() && !suppressHistoryRecording && historyRecordingDepth == 0) {
                history.sealPendingGroup()
            }
        }
    }

    private fun currentMonotonicMs(): Long =
        RichTextStateHistoryClockStart.elapsedNow().inWholeMilliseconds

    /**
     * Recompute [activeTriggerQuery] from the current text + caret + registered triggers.
     * Called from [updateTextFieldValue] after every edit.
     */
    private fun refreshActiveTriggerQuery() {
        // An `@` in a suggested text was not typed by the user.
        if (_triggers.isEmpty() || suggestedEdit != null) {
            _activeTriggerQuery = null
            suppressedTriggerRange = null
            return
        }

        val selection = textFieldValue.selection
        if (!selection.collapsed) {
            _activeTriggerQuery = null
            return
        }

        // Clear suppression if the caret has left the suppressed range.
        val suppress = suppressedTriggerRange
        if (suppress != null) {
            val caret = selection.min
            val outside = caret < suppress.min || caret > suppress.max
            if (outside) {
                suppressedTriggerRange = null
            }
        }

        val caret = selection.min
        val text = textFieldValue.text

        // Guard against detection inside an existing atomic Token span - tokens
        // are atomic units and can't host a nested active trigger - or a formula, where `@` is LaTeX.
        val spanAtCaret = getRichSpanByTextIndex(caret - 1)
        if (spanAtCaret?.richSpanStyle is RichSpanStyle.Token || spanAtCaret?.formula() != null) {
            _activeTriggerQuery = null
            return
        }

        // `@Composable` in a code block is an annotation, not a mention.
        val paragraphAtCaret = getRichSpanByTextIndex(caret - 1, ignoreCustomFiltering = true)?.paragraph
        if (paragraphAtCaret?.type is CodeBlock) {
            _activeTriggerQuery = null
            return
        }

        _activeTriggerQuery = detectActiveTrigger(
            text = text,
            caretOffset = caret,
            triggers = _triggers,
            textLayoutResult = textLayoutResult,
            suppressedRange = suppressedTriggerRange,
        )
    }

    /**
     * Update the [annotatedString] to reflect the new changes on the [richParagraphList].
     * This method will update the [annotatedString] and the [textFieldValue] to reflect the new changes.
     * If no [newTextFieldValue] is passed, the [textFieldValue] will be used instead.
     *
     * @param newTextFieldValue the new text field value.
     * @see [textFieldValue]
     * @see [annotatedString]
     */
    internal fun updateAnnotatedString(newTextFieldValue: TextFieldValue = textFieldValue) {
        // The span tree is the source of truth: a text of another length would be sliced out of
        // bounds below, or cut the paragraphs behind it off (#861).
        val treeTextLength = richParagraphList.sumOf { paragraphLength(it) } +
            if (singleParagraphMode) 0 else richParagraphList.lastIndex.coerceAtLeast(0)
        val sourceText =
            if (newTextFieldValue.text.length == treeTextLength) newTextFieldValue.text
            else computeTextFromTree()
        val newText =
            if (singleParagraphMode)
                sourceText
            else
                sourceText.replace('\n', ' ')

        val newStyledRichSpanList = mutableListOf<RichSpan>()

        usedInlineContentMapKeys.clear()

        // Pre-fill `startTextWidth` on any freshly-added list paragraphs so the first
        // frame uses the correct `TextIndent`. Without this, every toggle / setMarkdown
        // / paste path renders one frame at `firstLine = base` before the layout pass
        // measures the prefix and corrects it.
        richParagraphList.updateListItemBlocks()
        if (isBuilt) richParagraphList.readSourcesWith(config.features, spanStyleRegistry)
        applyCachedStartTextWidths()

        annotatedString = buildAnnotatedString {
            var index = 0
            richParagraphList.fastForEachIndexed { i, richParagraph ->
                if (index > newText.length) {
                    richParagraphList.removeAt(i)
                    return@fastForEachIndexed
                }

                val headingSpanStyle = config.headingSpanStyleFor(richParagraph.headingStyle)
                withStyle(renderedParagraphStyle(richParagraph, i)) {
                    // Also asked for without a marker, because it tidies the spans of an empty paragraph.
                    val markerStyle = listMarkerSpanStyle(richParagraph, headingSpanStyle)
                    if (richParagraph.type.startText.isNotEmpty())
                        withEffect(markerStyle) { append(richParagraph.type.startText) }
                    val richParagraphStartTextLength = richParagraph.type.startText.length
                    richParagraph.type.startRichSpan.textRange =
                        TextRange(index, index + richParagraphStartTextLength)
                    index += richParagraphStartTextLength
                    withEffect(renderedBaseSpanStyle(richParagraph, headingSpanStyle)) {
                        index = append(
                            state = this@RichTextState,
                            richSpanList = richParagraph.children,
                            startIndex = index,
                            text = newText,
                            selection = newTextFieldValue.selection,
                            onStyledRichSpan = {
                                newStyledRichSpanList.add(it)
                            },
                        )

                        if (!singleParagraphMode) {
                            // One-character separator between paragraphs: MultiParagraph attributes
                            // a boundary offset to the later paragraph, so without it the caret could
                            // never sit after the last character of a non-last paragraph. A space and
                            // not a newline, because a newline between paragraphs inside a
                            // ParagraphStyle range renders an extra blank line (the trailing empty
                            // paragraph gets a character of its own instead, see applyRichTextStyles).
                            if (i != richParagraphList.lastIndex && index < newText.length) {
                                append(' ')
                                index++
                            }
                        }
                    }
                }
            }
        }

        inlineContentMap.keys.forEach { key ->
            if (key !in usedInlineContentMapKeys) {
                inlineContentMap.remove(key)
            }
        }

        styledRichSpanList.clear()
        val newTextLength = annotatedString.text.length
        val clampedSelection = TextRange(
            newTextFieldValue.selection.start.coerceIn(0, newTextLength),
            newTextFieldValue.selection.end.coerceIn(0, newTextLength),
        )
        setTextFieldStateFromValue(text = annotatedString.text, selection = clampedSelection)
        styledRichSpanList.addAll(newStyledRichSpanList)
        updateRenderedBlocks()
    }

    /**
     * Handles adding characters to the text field.
     * This method will update the [richParagraphList] to reflect the new changes.
     * This method will use the [tempTextFieldValue] to get the new characters.
     *
     * @param startTypeIndex the index in [tempTextFieldValue]'s text where the insertion begins.
     * @param typedCharsCount the number of inserted characters.
     */
    private fun handleAddingCharacters(
        startTypeIndex: Int,
        typedCharsCount: Int,
    ) {
        @Suppress("NAME_SHADOWING")
        var startTypeIndex = startTypeIndex
        val typedText = tempTextFieldValue.text.substring(
            startIndex = startTypeIndex,
            endIndex = startTypeIndex + typedCharsCount,
        )
        val previousIndex = startTypeIndex - 1

        val candidateRichSpan = spanOfOpenFormula(previousIndex)
            ?: getOrCreateRichSpanByTextIndex(previousIndex)?.let { spanInFrontOfFormula(it, startTypeIndex) ?: it }

        // Atomic spans (Image, Token, ...) must not absorb adjacent typing;
        // characters next to them go into a new sibling span instead. See #466.
        val activeRichSpan =
            if (candidateRichSpan?.richSpanStyle?.isAtomic == true)
                null
            else
                candidateRichSpan

        val filledLine = activeRichSpan?.paragraph?.takeIf { it.isFromLineBreak && it.isEmpty() }

        if (activeRichSpan != null) {
            if (startTypeIndex < activeRichSpan.textRange.min) {
                val indexDiff = activeRichSpan.textRange.min - startTypeIndex
                val beforeTypedText = tempTextFieldValue.text.substring(
                    startIndex = 0,
                    endIndex = startTypeIndex,
                )
                val paragraphStartText = tempTextFieldValue.text.substring(
                    startIndex = startTypeIndex + typedCharsCount,
                    endIndex = activeRichSpan.textRange.min + typedCharsCount,
                )
                val afterTypedText = tempTextFieldValue.text.substring(
                    startIndex = activeRichSpan.textRange.min + typedCharsCount,
                    endIndex = tempTextFieldValue.text.length,
                )
                val newTypedText = beforeTypedText + paragraphStartText + typedText + afterTypedText
                tempTextFieldValue = tempTextFieldValue.copy(
                    text = newTypedText,
                    selection = TextRange(
                        (tempTextFieldValue.selection.min + indexDiff).coerceAtLeast(0),
                        (tempTextFieldValue.selection.max + indexDiff).coerceAtMost(newTypedText.length),
                    ),
                )
            }

            startTypeIndex = max(startTypeIndex, activeRichSpan.textRange.min)
            val startIndex = max(0, startTypeIndex - activeRichSpan.textRange.min)
            val beforeText =
                if (activeRichSpan.text.isEmpty())
                    ""
                else
                    activeRichSpan.text.substring(0, startIndex)

            val afterText =
                if (activeRichSpan.text.isEmpty())
                    ""
                else
                    activeRichSpan.text.substring(startIndex)

            val activeRichSpanFullSpanStyle = activeRichSpan.fullSpanStyle
            val newSpanStyle =
                activeRichSpanFullSpanStyle.customMerge(toAddSpanStyle).unmerge(toRemoveSpanStyle)
            val newRichSpanStyle =
                when {
                    toAddRichSpanStyle !is RichSpanStyle.Default ->
                        toAddRichSpanStyle

                    toRemoveRichSpanStyleKClass == activeRichSpan.richSpanStyle::class ->
                        RichSpanStyle.Default

                    else ->
                        activeRichSpan.richSpanStyle
                }

            val isToAddRemoveSpanStyleEmpty =
                toAddSpanStyle == SpanStyle() && toRemoveSpanStyle == SpanStyle()

            val isToAddRemoveRichSpanStyleEmpty =
                toAddRichSpanStyle is RichSpanStyle.Default && toRemoveRichSpanStyleKClass == RichSpanStyle.Default::class

            if (
                (isToAddRemoveSpanStyleEmpty && isToAddRemoveRichSpanStyleEmpty) ||
                (
                    newSpanStyle == activeRichSpanFullSpanStyle &&
                        newRichSpanStyle::class == activeRichSpan.richSpanStyle::class &&
                        !activeRichSpan.losesStyleAroundIt()
                )
            ) {
                activeRichSpan.text = beforeText + typedText + afterText

                checkListStart(richSpan = activeRichSpan)
            } else {
                handleUpdatingRichSpan(
                    richSpan = activeRichSpan,
                    beforeText = beforeText,
                    middleText = typedText,
                    afterText = afterText,
                    startIndex = startTypeIndex,
                    richSpanFullSpanStyle = activeRichSpanFullSpanStyle,
                    newSpanStyle = newSpanStyle,
                    isTyped = true,
                )
            }

            // An empty line ends the list of the item above it. With text it is part of the item again.
            if (filledLine != null) {
                val index = richParagraphList.indexOf(filledLine)
                checkOrderedListsNumbers(
                    startParagraphIndex = index - 1,
                    endParagraphIndex = index + 1,
                    changeStart = startTypeIndex,
                )
            }
        } else {
            if (richParagraphList.isEmpty()) {
                richParagraphList.add(RichParagraph())
            }

            val imageSibling =
                candidateRichSpan?.takeIf { it.richSpanStyle.isAtomic }
            val paragraph = imageSibling?.paragraph
                ?: getRichParagraphListByTextRange(TextRange(previousIndex)).firstOrNull()
                ?: richParagraphList.last()
            val newRichSpan = RichSpan(
                paragraph = paragraph,
                text = typedText,
                textRange = TextRange(startTypeIndex, startTypeIndex + typedText.length),
                spanStyle = toAddSpanStyle,
                richSpanStyle = toAddRichSpanStyle,
            )

            if (imageSibling != null) {
                // Insert on the correct side of the image placeholder so span
                // ordering matches the raw-text ordering when the tree is
                // re-serialized by updateAnnotatedString. See #466.
                val isInFront = startTypeIndex <= imageSibling.textRange.min
                // At the edge of a link around the image, the text goes beside the link.
                var sibling: RichSpan = imageSibling
                while (true) {
                    val parent = sibling.parent ?: break
                    if ((if (isInFront) parent.children.firstOrNull() else parent.children.lastOrNull()) !== sibling) break
                    if (isInFront && parent.text.isNotEmpty()) break
                    sibling = parent
                }
                val siblings = sibling.parent?.children ?: paragraph.children
                newRichSpan.parent = sibling.parent
                siblings.add(siblings.indexOf(sibling) + if (isInFront) 0 else 1, newRichSpan)
            } else {
                paragraph.children.add(newRichSpan)
            }
        }
    }

    /**
     * A new span for text typed at [textIndex] when [richSpan] is a formula that starts there, or in one, because the text
     * would be a part of the formula.
     */
    private fun spanInFrontOfFormula(richSpan: RichSpan, textIndex: Int): RichSpan? {
        val formula = richSpan.formulaSpans()?.takeIf { textIndex <= it.start }?.spans?.first() ?: return null
        val newRichSpan = RichSpan(
            paragraph = formula.paragraph,
            parent = formula.parent,
            textRange = TextRange(formula.textRange.min),
            spanStyle = formula.spanStyle,
        )
        val siblings = formula.parent?.children ?: formula.paragraph.children
        siblings.add(siblings.indexOf(formula), newRichSpan)
        return newRichSpan
    }

    /**
     * The span at [textIndex] when it is the end of a formula without its closing dollar sign. Text typed behind it goes on
     * with the formula, so that its end can be corrected.
     */
    private fun spanOfOpenFormula(textIndex: Int): RichSpan? {
        if (textIndex < 0 || styledRichSpanList.none { it.isOpenFormula() }) return null
        val richSpan = getRichSpanByTextIndex(textIndex, ignoreCustomFiltering = true) ?: return null
        val formula = richSpan.formulaSpans() ?: return null
        return richSpan.takeIf { !formula.isClosed && textIndex == formula.start + formula.text.length - 1 }
    }

    /**
     * Backspace at the start of the first paragraph of a quote takes it out of the quote, and the
     * text keeps the line break that the key was about to remove. Returns whether it did.
     */
    private fun leaveQuoteOnBackspace(minRemoveIndex: Int, maxRemoveIndex: Int): Boolean {
        if (renderedQuotes.isEmpty() || isRemovedByCode || singleParagraphMode) return false
        if (maxRemoveIndex - minRemoveIndex != 1 || textFieldValue.selection != TextRange(maxRemoveIndex)) return false
        // An empty line has no text to look it up by, so take the paragraph that is drawn from the caret on.
        val ranges = annotatedString.paragraphStyles
        if (ranges.size != richParagraphList.size) return false
        val index = ranges.binarySearch { it.start.compareTo(maxRemoveIndex) }
        if (index <= 0) return false
        val paragraph = richParagraphList[index]
        if (paragraph.type.startText.isNotEmpty() || !paragraph.startsQuote(previous = richParagraphList[index - 1])) return false

        changeQuotes(withWholeCodeBlocks(listOf(paragraph))) { null }
        return true
    }

    /**
     * Handles removing characters from the text field value.
     * This method will update the [richParagraphList] to reflect the new changes.
     * This method will use the [tempTextFieldValue] to get the removed characters.
     *
     * @param minRemoveIndex the index in the old text where the removed range begins.
     * @param removedCharsCount the number of removed characters.
     */
    private fun handleRemovingCharacters(
        minRemoveIndex: Int,
        removedCharsCount: Int,
    ) {
        @Suppress("NAME_SHADOWING")
        val minRemoveIndex = minRemoveIndex.coerceAtLeast(0)

        val maxRemoveIndex =
            (minRemoveIndex + removedCharsCount)
                .coerceAtMost(textFieldValue.text.length)

        val removeRange = TextRange(minRemoveIndex, maxRemoveIndex)

        val minRichSpan = getRichSpanByTextIndex(textIndex = minRemoveIndex, true) ?: return
        val maxRichSpan = getRichSpanByTextIndex(textIndex = maxRemoveIndex - 1, true) ?: return

        // Check deleted paragraphs
        val minParagraphIndex = richParagraphList.indexOf(minRichSpan.paragraph)
        val maxParagraphIndex = richParagraphList.indexOf(maxRichSpan.paragraph)
        val minParagraph = minRichSpan.paragraph
        val firstQuote = minParagraph.quote
        val isOneCharacter = maxRemoveIndex - minRemoveIndex == 1
        val isOneParagraph = richParagraphList.size == 1

        // Remove paragraphs between the min and max paragraphs
        if (minParagraphIndex < maxParagraphIndex - 1 && !singleParagraphMode) {
            richParagraphList.removeRange(minParagraphIndex + 1, maxParagraphIndex)
        }

        // Get the first non-empty child of the min paragraph
        val minFirstNonEmptyChild = minRichSpan.paragraph.getFirstNonEmptyChild()
        val minParagraphStartText = minRichSpan.paragraph.type.startText
        val minParagraphStartTextLength = minRichSpan.paragraph.type.startRichSpan.text.length
        val minParagraphFirstChildMinIndex =
            minFirstNonEmptyChild?.textRange?.min ?: minParagraphStartTextLength

        // Get the first non-empty child of the max paragraph
        val maxFirstNonEmptyChild = maxRichSpan.paragraph.getFirstNonEmptyChild()
        val maxParagraphStartTextLength = maxRichSpan.paragraph.type.startRichSpan.text.length
        val maxParagraphFirstChildMinIndex =
            maxFirstNonEmptyChild?.textRange?.min ?: maxParagraphStartTextLength

        // TODO:
        //  Check if we can remove this condition since we are already checking below
        //  if the paragraph needs to be removed
        if (minParagraphIndex == maxParagraphIndex && !singleParagraphMode) {
            if (
                (minFirstNonEmptyChild == null || minFirstNonEmptyChild.text.isEmpty()) &&
                minRichSpan.paragraph.type.startText.isEmpty()
            ) {
                // Remove the min paragraph if it's empty (and the max paragraph is the same)
                richParagraphList.removeAt(minParagraphIndex)
            }
        }

        // Handle Remove the min paragraph custom text
        if (minRemoveIndex < minParagraphFirstChildMinIndex) {
            if (minRichSpan.paragraph.type.startText.isEmpty() && minParagraphIndex != maxParagraphIndex) {
                minRichSpan.paragraph.children.clear()
                richParagraphList.remove(minRichSpan.paragraph)
            } else {
                val minParagraphOldType = minRichSpan.paragraph.type

                // IME startText echo (Samsung and others): right after
                // checkForParagraphs inserted this paragraph's prefix, the IME
                // reports a removal of exactly those characters from the still-empty
                // item with a collapsed selection. A real user deletion of the prefix
                // arrives after a range selection, so absorb only the collapsed echo
                // and restore the prefix instead of demoting. See PR #722.
                val isImeStartTextEcho =
                    justInsertedListParagraph &&
                            textFieldValue.selection.collapsed &&
                            minParagraphOldType is ConfigurableListLevel &&
                            minRichSpan.paragraph.isEmpty() &&
                            removedCharsCount == minParagraphStartTextLength &&
                            minRemoveIndex == minParagraphFirstChildMinIndex - minParagraphStartTextLength

                if (isImeStartTextEcho) {
                    val startText = minRichSpan.paragraph.type.startText
                    val insertAt = minRemoveIndex.coerceIn(0, tempTextFieldValue.text.length)
                    tempTextFieldValue = tempTextFieldValue.copy(
                        text = tempTextFieldValue.text.substring(0, insertAt) +
                                startText +
                                tempTextFieldValue.text.substring(insertAt),
                        selection = TextRange(
                            (tempTextFieldValue.selection.start + startText.length)
                                .coerceAtLeast(0),
                        ),
                    )
                } else {
                    handleRemoveMinParagraphStartText(
                        removeIndex = minRemoveIndex,
                        paragraphStartTextLength = minParagraphStartTextLength,
                        paragraphFirstChildMinIndex = minParagraphFirstChildMinIndex,
                        // The marker goes as a whole, so what the removal left of it behind the caret goes too.
                        leftoverLength =
                            if (minParagraphIndex == maxParagraphIndex)
                                (minParagraphFirstChildMinIndex - maxRemoveIndex).coerceAtLeast(0)
                            else
                                0,
                    )

                    // Set the paragraph type to DefaultParagraph
                    minRichSpan.paragraph.leaveList()

                    // Check if it's a list and handle level appropriately
                    if (
                        maxRemoveIndex - minRemoveIndex == 1 &&
                        minParagraphOldType is ConfigurableListLevel &&
                        minParagraphOldType.level > 1 + minRichSpan.paragraph.outerListDepth
                    ) {
                        // Decrease level instead of exiting list
                        minParagraphOldType.level -= 1
                        // The marker can be the same on both levels, and then only the indent shows the change.
                        drawingChanged = true
                        tempTextFieldValue = updateParagraphType(
                            paragraph = minRichSpan.paragraph,
                            // A copy, because the marker is only built when the type is made.
                            newType = (minParagraphOldType as ParagraphType).copy(),
                            textFieldValue = tempTextFieldValue,
                        )
                    }
                }
            }
        }

        // Prefix handling must only run when the removal actually cuts into the max
        // paragraph's prefix; a range ending at its start leaves it untouched.
        val maxPrefixStart = maxParagraphFirstChildMinIndex - maxParagraphStartTextLength
        val removalCutsMaxPrefix =
            maxParagraphStartTextLength > 0 &&
                    maxRemoveIndex > maxPrefixStart &&
                    maxRemoveIndex < maxParagraphFirstChildMinIndex

        // Handle Remove the max paragraph custom text
        if (
            (minParagraphIndex == maxParagraphIndex || minRemoveIndex >= minParagraphFirstChildMinIndex) &&
            removalCutsMaxPrefix
        ) {
            // Within one paragraph the whole marker is gone already, and minRemoveIndex can be behind the end of the text.
            if (minParagraphIndex != maxParagraphIndex) {
                handleRemoveMaxParagraphStartText(
                    minRemoveIndex = minRemoveIndex,
                    maxRemoveIndex = maxRemoveIndex,
                    paragraphStartTextLength = maxParagraphStartTextLength,
                    paragraphFirstChildMinIndex = maxParagraphFirstChildMinIndex,
                )
            }

            checkOrderedListsNumbers(startParagraphIndex = maxParagraphIndex, endParagraphIndex = maxParagraphIndex)
        } else if (
            minParagraphIndex != maxParagraphIndex &&
            minRemoveIndex < minParagraphFirstChildMinIndex &&
            removalCutsMaxPrefix
        ) {
            // Cross-paragraph removal: both min and max paragraph prefixes are partially cut.
            // Leftover max prefix chars remain in tempTextFieldValue.text; preserve them by
            // prepending to the max paragraph's first non-empty child and demoting the
            // paragraph to DefaultParagraph so rendering aligns with the kept chars.
            val leftoverPrefixLength = maxParagraphFirstChildMinIndex - maxRemoveIndex
            if (leftoverPrefixLength > 0) {
                val leftoverChars = maxRichSpan.paragraph.type.startText
                    .takeLast(leftoverPrefixLength)
                val firstChild = maxRichSpan.paragraph.getFirstNonEmptyChild()
                if (firstChild != null) {
                    firstChild.text = leftoverChars + firstChild.text
                }
            }
            maxRichSpan.paragraph.leaveList()

            checkOrderedListsNumbers(startParagraphIndex = maxParagraphIndex, endParagraphIndex = maxParagraphIndex)
        }

        // Remove spans from the max paragraph
        val isMaxParagraphEmpty =
            maxRichSpan.paragraph.removeTextRange(
                removeRange,
                maxParagraphFirstChildMinIndex
            ) == null

        if (!singleParagraphMode) {
            if (maxParagraphIndex != minParagraphIndex) {
                // Remove spans from the min paragraph
                val isMinParagraphEmpty =
                    minRichSpan.paragraph.removeTextRange(
                        removeRange,
                        minParagraphFirstChildMinIndex
                    ) == null

                if (isMinParagraphEmpty && isMaxParagraphEmpty) {
                    // Both paragraphs are empty: as many lines disappear as paragraph
                    // separators the removal consumed, so the min paragraph survives
                    // unless the separator before it is inside the range.
                    val minParagraphPrefixStart =
                        minParagraphFirstChildMinIndex - minParagraphStartTextLength
                    minRichSpan.paragraph.takeUnknownBlockOf(maxRichSpan.paragraph, keepsEmptyLine = isOneCharacter)
                    richParagraphList.remove(maxRichSpan.paragraph)
                    if (minRemoveIndex < minParagraphPrefixStart) {
                        richParagraphList.remove(minRichSpan.paragraph)
                    }
                } else if (isMaxParagraphEmpty) {
                    // Remove the max paragraph if it's empty
                    richParagraphList.remove(maxRichSpan.paragraph)
                } else if (isMinParagraphEmpty) {
                    // Set the min paragraph type to the max paragraph type
                    // Since the max paragraph is going to take the min paragraph's place
//                    maxRichSpan.paragraph.type = minRichSpan.paragraph.type

                    // Remove the min paragraph if it's empty
                    richParagraphList.remove(minRichSpan.paragraph)

                    // Its marker goes with it, and the caret is where the text of the max paragraph starts now.
                    val markerStart = minRemoveIndex - minParagraphStartText.length
                    if (
                        // With less than the marker in front of it, the marker was handled above.
                        minParagraphStartText.isNotEmpty() && markerStart >= 0 && !removalCutsMaxPrefix &&
                        minRemoveIndex >= minParagraphFirstChildMinIndex &&
                        textFieldValue.text.startsWith(minParagraphStartText, markerStart) &&
                        tempTextFieldValue.text.startsWith(minParagraphStartText, markerStart)
                    ) {
                        val maxStartText = maxRichSpan.paragraph.type.startText
                        val isMaxMarkerRemoved = maxRemoveIndex > maxPrefixStart
                        tempTextFieldValue = tempTextFieldValue.copy(
                            text = tempTextFieldValue.text.replaceRange(
                                startIndex = markerStart,
                                endIndex = minRemoveIndex,
                                replacement = if (isMaxMarkerRemoved) maxStartText else "",
                            ),
                            selection = TextRange(markerStart + maxStartText.length),
                        )
                    }
                }

                if (!isMinParagraphEmpty && !isMaxParagraphEmpty) {
                    // Merge the two paragraphs if they are not empty
                    mergeTwoRichParagraphs(
                        firstParagraph = minRichSpan.paragraph,
                        secondParagraph = maxRichSpan.paragraph,
                    )
                }
            }

            if (minRemoveIndex == minParagraphFirstChildMinIndex - minParagraphStartTextLength - 1) {
                if (minParagraphStartTextLength > 0) {
                    val beforeText = tempTextFieldValue.text.substring(
                        startIndex = 0,
                        endIndex = minRemoveIndex
                            .coerceAtMost(tempTextFieldValue.text.length),
                    )
                    val afterText =
                        if (minRemoveIndex + 1 > tempTextFieldValue.text.lastIndex)
                            ""
                        else
                            tempTextFieldValue.text.substring(
                                startIndex = minRemoveIndex + 1,
                            )

                    tempTextFieldValue = tempTextFieldValue.copy(
                        text = beforeText + afterText,
                        selection = TextRange(tempTextFieldValue.selection.min),
                    )
                }

                richParagraphList.getOrNull(minParagraphIndex - 1)?.let { previousParagraph ->
                    previousParagraph.takeUnknownBlockOf(maxRichSpan.paragraph, keepsEmptyLine = isOneCharacter)
                    // Merge the two paragraphs if the line break is removed
                    mergeTwoRichParagraphs(
                        firstParagraph = previousParagraph,
                        secondParagraph = maxRichSpan.paragraph,
                    )
                }
            }
        }

        // With all lines deleted nothing is left of a block that had no text. No key could remove it from the empty line.
        if (!isOneCharacter && !isOneParagraph) richParagraphList.singleOrNull()?.takeIf { it.isEmpty() }?.unknownBlock = null

        // Set current applied style to min rich span if the paragraph is empty
        if (
            config.preserveStyleOnEmptyLine &&
            minRichSpan.paragraph.isEmpty()
        ) {
            val minParagraphFirstRichSpan =
                minRichSpan.paragraph.getFirstNonEmptyChild() ?: run {
                    val richSpan =
                        RichSpan(
                            paragraph = minRichSpan.paragraph,
                            text = "",
                            textRange = TextRange(minRemoveIndex, minRemoveIndex),
                        )

                    minRichSpan.paragraph.children.add(richSpan)

                    richSpan
                }

            minParagraphFirstRichSpan.spanStyle = currentAppliedSpanStyle
            // An atomic span that was removed whole must not come back as an empty one
            val appliedStyle =
                currentAppliedRichSpanStyle.takeUnless { it.isAtomic } ?: RichSpanStyle.Default
            // The applied style never reports a mark, so it is taken from the removed span.
            minParagraphFirstRichSpan.richSpanStyle =
                if (appliedStyle === RichSpanStyle.Default && minRichSpan.storedStyle is MarkRichSpanStyle)
                    MarkRichSpanStyle
                else
                    appliedStyle
        }

        // A code block emptied at the very top has no Backspace left that could leave it.
        val firstParagraph = richParagraphList.firstOrNull()
        if (
            firstParagraph != null &&
            firstParagraph === minRichSpan.paragraph &&
            firstParagraph.type is CodeBlock &&
            firstParagraph.isEmpty() &&
            (richParagraphList.getOrNull(1)?.type as? CodeBlock)?.isBlockStart != false
        ) {
            firstParagraph.type = DefaultParagraph()
        }

        // The quote starts at the line that takes the place of its first one, or it joins a quote above.
        val nextParagraph = richParagraphList.getOrNull(minParagraphIndex)
        val nextQuote = nextParagraph?.quote
        if (
            firstQuote?.isQuoteStart == true && nextQuote != null && nextParagraph !== minParagraph &&
            nextQuote.depth == firstQuote.depth && nextQuote.alert == firstQuote.alert
        ) {
            nextParagraph.quote = firstQuote
        }

        // A removal across a paragraph break or into a marker can strand the items nested below.
        // Before the renumbering, which rebuilds the ordered markers for the new levels.
        if (minParagraphIndex != maxParagraphIndex || minRemoveIndex < minParagraphFirstChildMinIndex) {
            closeListLevelGapsBelow(
                anchorIndex = richParagraphList.indexOf(minRichSpan.paragraph)
                    .takeIf { it != -1 } ?: (minParagraphIndex - 1),
            )
        }

        // The numbers depend on the items that the lines below are in now, up to the end of what was one list before.
        // Text that is only shorter moves none of them.
        val canMoveItems = minParagraphIndex != maxParagraphIndex || minRemoveIndex < minParagraphFirstChildMinIndex || minParagraph.isBlank()
        val endParagraphIndex = if (canMoveItems) endOfListFrom(minParagraphIndex + 1) else minParagraphIndex + 1
        if (canMoveItems) richParagraphList.updateListItemBlocks()
        checkOrderedListsNumbers(
            startParagraphIndex = minParagraphIndex - 1,
            endParagraphIndex = endParagraphIndex,
        )
    }

    /**
     * Serializes the current [richParagraphList] to the plain text exactly as
     * [updateAnnotatedString] will emit it: each paragraph's list prefix followed by
     * its span tree's text, with a single space separating paragraphs.
     */
    private fun computeTextFromTree(): String = buildString {
        fun appendSpanText(richSpan: RichSpan) {
            append(richSpan.text)
            richSpan.children.fastForEach { appendSpanText(it) }
        }

        richParagraphList.fastForEachIndexed { index, paragraph ->
            append(paragraph.type.startRichSpan.text)
            paragraph.children.fastForEach { appendSpanText(it) }
            if (!singleParagraphMode && index != richParagraphList.lastIndex) {
                append(' ')
            }
        }
    }

    private fun handleRemoveMinParagraphStartText(
        removeIndex: Int,
        paragraphStartTextLength: Int,
        paragraphFirstChildMinIndex: Int,
        leftoverLength: Int,
    ) {
        if (removeIndex >= paragraphFirstChildMinIndex || paragraphStartTextLength <= 0)
            return

        val indexDiff = (paragraphStartTextLength - (paragraphFirstChildMinIndex - removeIndex))
            .coerceAtLeast(0)
        val beforeTextEndIndex =
            (paragraphFirstChildMinIndex - paragraphStartTextLength)
                .coerceAtMost(tempTextFieldValue.text.length)

        val beforeText =
            if (beforeTextEndIndex <= 0)
                ""
            else
                tempTextFieldValue.text.substring(
                    startIndex = 0,
                    endIndex = beforeTextEndIndex,
                )
        val afterText =
            if (tempTextFieldValue.text.length <= removeIndex + leftoverLength)
                ""
            else
                tempTextFieldValue.text.substring(
                    startIndex = removeIndex + leftoverLength,
                    endIndex = tempTextFieldValue.text.length,
                )
        val newText = beforeText + afterText
        val newSelection = TextRange(removeIndex - indexDiff)

        tempTextFieldValue = tempTextFieldValue.copy(
            text = newText,
            selection = newSelection,
        )
    }

    private fun handleRemoveMaxParagraphStartText(
        minRemoveIndex: Int,
        maxRemoveIndex: Int,
        paragraphStartTextLength: Int,
        paragraphFirstChildMinIndex: Int,
    ) {
        if (
            maxRemoveIndex < paragraphFirstChildMinIndex &&
//            maxRemoveIndex > paragraphFirstChildMinIndex - paragraphStartTextLength &&
            paragraphStartTextLength > 0
        ) {
            paragraphStartTextLength - (paragraphFirstChildMinIndex - maxRemoveIndex)

            val beforeText =
                if (minRemoveIndex <= 0)
                    ""
                else
                    tempTextFieldValue.text.substring(
                        startIndex = 0,
                        endIndex = minRemoveIndex,
                    )

            val afterTextStartIndex =
                minRemoveIndex + (paragraphFirstChildMinIndex - maxRemoveIndex)

            val afterText =
                if (tempTextFieldValue.text.length <= afterTextStartIndex)
                    ""
                else
                    tempTextFieldValue.text.substring(
                        startIndex = afterTextStartIndex,
                        endIndex = tempTextFieldValue.text.length,
                    )

            val newText = beforeText + afterText

            tempTextFieldValue = tempTextFieldValue.copy(
                text = newText,
            )
        }
    }

    private fun checkListStart(richSpan: RichSpan) {
        if (!config.listTypingShortcutsEnabled)
            return

        if (!richSpan.isFirstInParagraph)
            return

        if (checkTaskListStart(richSpan))
            return

        if (richSpan.paragraph.type !is DefaultParagraph)
            return

        val features = config.features
        val level = richSpan.paragraph.nestingAsItem + 1
        val listItemAbove = getListItemAbove(richParagraphList.indexOf(richSpan.paragraph), level)
        val newType =
            if ((richSpan.text == "- " || richSpan.text == "* ") && RichTextFeature.UnorderedList in features) {
                UnorderedList(
                    config = config,
                    initialLevel = level,
                    styleTypeOverride = (listItemAbove as? UnorderedList)?.styleTypeOverride,
                )
            } else if (RichTextFeature.OrderedList in features) {
                OrderedList(
                    number = orderedListTriggerNumber(richSpan.text) ?: return,
                    config = config,
                    initialLevel = level,
                    styleTypeOverride = (listItemAbove as? OrderedList)?.styleTypeOverride,
                )
            } else {
                return
            }

        richSpan.paragraph.type = newType
        richSpan.text = ""
        // A list item cannot ride inside the paragraph it continued.
        clearLineBreakContinuations(richSpan.paragraph)
    }

    /**
     * Turns a paragraph or a list item whose text is a typed box, "[ ] " or "[x] ", into a task,
     * so typing "- [ ] " the Markdown way ends up as one. The box is longer than the marker that
     * takes its place, so the text after it moves back.
     */
    private fun checkTaskListStart(richSpan: RichSpan): Boolean {
        val checked = when (richSpan.text) {
            "[ ] " -> false
            "[x] ", "[X] " -> true
            else -> return false
        }
        if (RichTextFeature.TaskList !in config.features) return false

        val oldType = richSpan.paragraph.type
        val newType = when {
            oldType is DefaultParagraph && allowsTaskList ->
                unorderedListAt(richParagraphList.indexOf(richSpan.paragraph), checked)
            oldType is ConfigurableListLevel && !oldType.isTask -> oldType.withChecked(checked)
            else -> return false
        }
        val oldStartLength = oldType.startText.length
        val start = (richSpan.textRange.min - oldStartLength).coerceIn(0, tempTextFieldValue.text.length)
        val end = (start + oldStartLength + richSpan.text.length).coerceAtMost(tempTextFieldValue.text.length)
        val removedLength = end - start - newType.startText.length
        val contentStart = start + newType.startText.length
        val selection = tempTextFieldValue.selection

        tempTextFieldValue = tempTextFieldValue.copy(
            text = tempTextFieldValue.text.replaceRange(start, end, newType.startText),
            selection = TextRange(
                if (selection.start >= end) selection.start - removedLength else minOf(selection.start, contentStart),
                if (selection.end >= end) selection.end - removedLength else minOf(selection.end, contentStart),
            ),
        )

        richSpan.paragraph.type = newType
        richSpan.text = ""
        // A numbered item stays one, so the lines after its line breaks stay with it.
        if (oldType is OrderedList) richSpan.paragraph.isFromLineBreak = false
        else clearLineBreakContinuations(richSpan.paragraph)
        return true
    }

    /**
     * The number of an ordered list trigger ("3. "), or null when [text] is not one. Digits of
     * any script count, so "٣. " starts a list at 3 on every platform. A number too large for
     * an Int starts the list at 1.
     */
    private fun orderedListTriggerNumber(text: String): Int? {
        val digits = text.removeSuffix(". ")
        if (digits.length == text.length || digits.isEmpty() || !digits.all { it.isDigit() }) return null
        return digits.map { it.digitToInt() }.joinToString("").toIntOrNull() ?: 1
    }

    /**
     * Numbers the list from the item at [startParagraphIndex], which gets [startNumber], to its end. The offsets of
     * the paragraphs have to be those of the text that [edits] started with. Returns the index below the list.
     */
    private fun adjustOrderedListsNumbers(
        startParagraphIndex: Int,
        startNumber: Int,
        edits: MarkerEdits,
    ): Int {
        // The list number of each list level, level -> number
        val quoteCounters = QuoteCounters()
        val levelNumberMap = quoteCounters.counters
        val quote = richParagraphList[startParagraphIndex].quote

        // Update the paragraph type of the paragraphs after the new paragraph
        for (i in startParagraphIndex..richParagraphList.lastIndex) {
            val currentParagraph = richParagraphList[i]
            val currentParagraphType = currentParagraph.type

            // A quote in an item does not end the list.
            if (i > startParagraphIndex && currentParagraph.isOutsideOf(quote)) break
            quoteCounters.crossEdge(richParagraphList, i, isStart = i == startParagraphIndex)
            quoteCounters.endListsAroundQuotes(currentParagraph)

            if (currentParagraphType !is ConfigurableListLevel) {
                if (currentParagraph.isLineBreakLine) continue
                if (currentParagraph.listDepth == 0) return i
                levelNumberMap.keys.retainAll { it <= currentParagraph.listDepth }
                continue
            }

            levelNumberMap.keys.toList().fastForEach { level ->
                if (level > currentParagraphType.level)
                    levelNumberMap.remove(level)
            }

            if (currentParagraphType is UnorderedList) {
                levelNumberMap[currentParagraphType.level] = 0
                continue
            }

            if (currentParagraphType !is OrderedList)
                return i

            val isFirst = i > startParagraphIndex && currentParagraphType.level !in levelNumberMap
            val restartNumber =
                if (i == startParagraphIndex) null
                else levelNumberMap[currentParagraphType.level]?.let(currentParagraphType::restartNumberAfter)
            val currentNumber =
                if (i == startParagraphIndex)
                    startNumber
                else
                    restartNumber
                        ?: levelNumberMap[currentParagraphType.level]
                        ?.plus(1)
                        ?: run {
                            if (levelNumberMap.containsKey(currentParagraphType.level - 1))
                                currentParagraphType.startFrom
                            else
                                currentParagraphType.number
                        }

            levelNumberMap[currentParagraphType.level] = currentNumber

            updateParagraphType(
                paragraph = currentParagraph,
                newType = OrderedList(
                    number = currentNumber,
                    config = config,
                    startTextWidth = currentParagraphType.startTextWidth,
                    initialLevel = currentParagraphType.level,
                    startFrom = restartNumber ?: currentParagraphType.startFrom.takeIf { isFirst } ?: 1,
                    styleTypeOverride = currentParagraphType.styleTypeOverride,
                    checked = currentParagraphType.checked,
                ),
                edits = edits,
                textLengthBefore = edits.originalLength,
            )
        }

        return richParagraphList.size
    }

    /**
     * Closes the level gaps under the list item, or the block in one, at [anchorIndex]: each item nested below it ends
     * at most one level deeper than the item before it, and items that shared a level still do.
     */
    private fun closeListLevelGapsBelow(anchorIndex: Int) {
        val anchor = richParagraphList.getOrNull(anchorIndex) ?: return
        val anchorLevel = anchor.openListDepth
        if (anchorLevel == 0) return
        // Old level to new level of the items still open, outermost first.
        val open = mutableListOf(anchorLevel to anchorLevel)

        for (i in anchorIndex + 1..richParagraphList.lastIndex) {
            val paragraph = richParagraphList[i]
            val type = paragraph.type
            if (paragraph.isOutsideOf(anchor.quote) || paragraph.isInQuoteOutsideOf(anchor.quote, anchorLevel)) break
            if (type !is ConfigurableListLevel) {
                if (paragraph.isLineBreakLine) continue
                if (paragraph.listDepth < anchorLevel) break
                while (open.last().first > paragraph.listDepth) open.removeAt(open.lastIndex)
                paragraph.listDepth = open.last().second
                continue
            }
            if (type.level <= anchorLevel) break

            while (open.last().first > type.level) open.removeAt(open.lastIndex)
            if (open.last().first < type.level) open.add(type.level to open.last().second + 1)

            type.level = open.last().second
        }
    }

    /** Whether this paragraph is in a quote inside of [quote] that no item of [level] is around. */
    private fun RichParagraph.isInQuoteOutsideOf(quote: RichTextQuote?, level: Int): Boolean =
        (this.quote?.depth ?: 0) > (quote?.depth ?: 0) && quoteListDepth < level

    /** The index of the first paragraph from [index] on that is in no list. */
    private fun endOfListFrom(index: Int): Int {
        var end = index
        while (richParagraphList.getOrNull(end)?.let { it.openListDepth > 0 || it.isLineBreakLine } == true) end++
        return end
    }

    private fun checkOrderedListsNumbers(
        startParagraphIndex: Int,
        endParagraphIndex: Int,
        changeStart: Int = tempTextFieldValue.selection.min,
        textLengthBefore: Int = textFieldValue.text.length,
    ) {
        // The numbers above the window, counted from the last paragraph above it that no list goes on around.
        val quoteCounters = QuoteCounters()
        val levelNumberMap = quoteCounters.counters
        val firstIndex = (startParagraphIndex + 1).coerceAtLeast(0)
        var seedIndex = minOf(firstIndex, richParagraphList.size) - 1
        while (seedIndex > 0) {
            val paragraph = richParagraphList[seedIndex]
            if (paragraph.openListDepth == 0 && !paragraph.isLineBreakLine) break
            seedIndex--
        }
        seedIndex = maxOf(seedIndex, 0)
        for (i in seedIndex until minOf(firstIndex, richParagraphList.size)) {
            val paragraph = richParagraphList[i]
            quoteCounters.crossEdge(richParagraphList, i, isStart = i == seedIndex)
            quoteCounters.endLists(paragraph)
            (paragraph.type as? OrderedList)?.let { levelNumberMap[it.level] = it.number }
        }

        // Update the paragraph type of the paragraphs after the new paragraph;
        // a negative start means "renumber from the beginning".
        val edits = MarkerEdits(tempTextFieldValue, changeStart)
        for (i in firstIndex..richParagraphList.lastIndex) {
            val currentParagraph = richParagraphList[i]
            val currentParagraphType = currentParagraph.type

            quoteCounters.crossEdge(richParagraphList, i)
            quoteCounters.endLists(currentParagraph)

            if (currentParagraphType is OrderedList) {
                // The first item of a run starts at its startFrom; following items count up
                // unless they carry a restart number of their own.
                val previousNumber = levelNumberMap[currentParagraphType.level]
                val restartNumber = previousNumber?.let(currentParagraphType::restartNumberAfter)
                val number = restartNumber ?: previousNumber?.plus(1) ?: currentParagraphType.startFrom

                levelNumberMap[currentParagraphType.level] = number

                updateParagraphType(
                    paragraph = currentParagraph,
                    newType = OrderedList(
                        number = number,
                        config = config,
                        startTextWidth = currentParagraphType.startTextWidth,
                        initialLevel = currentParagraphType.level,
                        startFrom = if (previousNumber == null) currentParagraphType.startFrom else restartNumber ?: 1,
                        styleTypeOverride = currentParagraphType.styleTypeOverride,
                        checked = currentParagraphType.checked,
                    ),
                    edits = edits,
                    textLengthBefore = textLengthBefore,
                )
            }

            if (
                (currentParagraphType !is ConfigurableListLevel && !currentParagraph.isLineBreakLine && currentParagraph.listDepth == 0) ||
                (currentParagraphType is UnorderedList && currentParagraphType.level == 1)
            ) {
                // Break if we reach the end paragraph index
                if (i >= endParagraphIndex)
                    break
            }
        }

        tempTextFieldValue = edits.result()
    }

    private fun checkForParagraphs() {
        var index = tempTextFieldValue.text.lastIndex
        val newOrderedItems = mutableListOf<RichParagraph>()
        // The topmost line below a line break that was split, and how many lines were made there.
        var splitLineIndex = -1
        var linesBelowSplit = 0

        // Every newline still in the text is an unprocessed paragraph break: the model's own
        // text separates paragraphs with a space (updateAnnotatedString builds it with
        // replace('\n', ' ')), so a '\n' here can only be one the platform just inserted.
        // Scanning only from the pre-edit caret instead used to drop any break that landed
        // behind it, which the BTF2 ChangeList replay produces whenever a delta lands before
        // the caret: the newline then survived into the text and rendered as a literal space.
        // The #640 cases (IME dropping a list prefix but keeping the newline, autocorrect
        // shortening the text and adding a newline in one call) are the same shape and were
        // covered by a single-paragraph escape hatch before.
        while (true) {
            // Search for the next paragraph
            index = tempTextFieldValue.text.lastIndexOf('\n', index)

            // If there are no more paragraphs, break
            if (index < 0) break

            // Get the rich span that holds the newline, to split it between two paragraphs. It counts
            // also as the last character of a part of a link, which takes no text typed at its edge.
            var richSpan = getRichSpanByTextIndex(index, ignoreCustomFiltering = true)

            // If the newline is at the end of the text (past all spans) during an IME revert
            // rebuild, use the last span of the last paragraph. See #640.
            if (richSpan == null && index == tempTextFieldValue.text.lastIndex) {
                richSpan = richParagraphList.lastOrNull()?.getLastNonEmptyChild()
            }

            // If there is no rich span style at the index, continue (this should not happen)
            if (richSpan == null) {
                index--
                continue
            }

            // Get the paragraph style index of the rich span style
            val paragraphIndex = richParagraphList.indexOf(richSpan.paragraph)
            // If the paragraph index is -1, continue (this should not happen)
            if (paragraphIndex == -1) {
                index--
                continue
            }

            // Make sure the index is not less than the minimum text range of the rich span style
            // This is to make sure that the index is not in paragraph custom start text
            val sliceIndex = max(index, richSpan.textRange.min)

            // Create a new paragraph style
            val newParagraph = richSpan.paragraph.slice(
                startIndex = sliceIndex,
                richSpan = richSpan,
                removeSliceIndex = true,
            )

            // If the new paragraph is empty apply style depending on the config
            if (tempTextFieldValue.selection.collapsed && newParagraph.isEmpty()) {
                val newParagraphFirstRichSpan = newParagraph.getFirstNonEmptyChild()

                val isSelectionAtNewRichSpan =
                    newParagraphFirstRichSpan?.textRange?.min == tempTextFieldValue.selection.min - 1

                // Check if the cursor is at the new paragraph and if it's an empty list item
                if (
                    config.exitListOnEmptyItem &&
                    isSelectionAtNewRichSpan &&
                    richSpan.paragraph.isEmpty() &&
                    richSpan.paragraph.type is ConfigurableListLevel
                ) {
                    // No paragraph is added, so the newline leaves the text as well: left in, the
                    // scan meets it again behind the dropped prefix and splits the paragraph below.
                    tempTextFieldValue = tempTextFieldValue.copy(
                        text = tempTextFieldValue.text.removeRange(index, index + 1),
                        selection = TextRange(tempTextFieldValue.selection.min - 1),
                    )

                    // Exit list by removing list formatting
                    // The items below start again at 1, also one that had a start number of its own.
                    richParagraphList.getOrNull(lastLineBreakLineIndex(paragraphIndex) + 1)?.let { below ->
                        (below.type as? OrderedList)?.let { below.type = it.copy(startFrom = 1) }
                    }
                    changeListTypes(listOf(richSpan.paragraph)) { DefaultParagraph() }
                    newParagraphFirstRichSpan.spanStyle = SpanStyle()
                    newParagraphFirstRichSpan.richSpanStyle = RichSpanStyle.Default

                    // Ignore adding the new paragraph
                    index--
                    continue
                } else if (
                    isSelectionAtNewRichSpan &&
                    richSpan.paragraph.isEmpty() &&
                    richSpan.paragraph.type is DefaultParagraph &&
                    richSpan.paragraph.itemInSameQuote() != null
                ) {
                    // Enter on an empty line in a list item starts the next item.
                    tempTextFieldValue = tempTextFieldValue.copy(
                        text = tempTextFieldValue.text.removeRange(index, index + 1),
                        selection = TextRange(tempTextFieldValue.selection.min - 1),
                    )
                    val nextType = richSpan.paragraph.itemInSameQuote()?.type?.getNextParagraphType() ?: DefaultParagraph()
                    changeListTypes(listOf(richSpan.paragraph)) { nextType }
                    if (nextType.startText.isNotEmpty()) justInsertedListParagraph = true
                    index--
                    continue
                } else if (
                    isSelectionAtNewRichSpan &&
                    richSpan.paragraph.quote != null &&
                    richSpan.paragraph.isEmpty() &&
                    richSpan.paragraph.type is DefaultParagraph
                ) {
                    // Enter on an empty line of a quote leaves the quote, the way it leaves a list.
                    tempTextFieldValue = tempTextFieldValue.copy(
                        text = tempTextFieldValue.text.removeRange(index, index + 1),
                        selection = TextRange(tempTextFieldValue.selection.min - 1),
                    )
                    richSpan.paragraph.quote = null
                    drawingChanged = true
                    checkOrderedListsNumbers(paragraphIndex - 1, paragraphIndex + 1)
                    index--
                    continue
                } else if (
                    (!config.preserveStyleOnEmptyLine || richSpan.paragraph.isEmpty()) &&
                    isSelectionAtNewRichSpan
                ) {
                    newParagraphFirstRichSpan.spanStyle = SpanStyle()
                    newParagraphFirstRichSpan.richSpanStyle = RichSpanStyle.Default
                } else if (
                    config.preserveStyleOnEmptyLine &&
                    isSelectionAtNewRichSpan
                ) {
                    newParagraphFirstRichSpan.spanStyle = currentSpanStyle
                    newParagraphFirstRichSpan.richSpanStyle =
                        if (currentRichSpanStyle === RichSpanStyle.Default && richSpan.storedStyle is MarkRichSpanStyle)
                            MarkRichSpanStyle
                        else
                            // An image in front of the line break does not go on in the new line.
                            currentRichSpanStyle.takeUnless { it.isAtomic } ?: RichSpanStyle.Default
                }
            }

            // A heading splits the way Docs and Word split one: inside the text both halves stay
            // headings of the same level, at the end of the heading the new paragraph is plain,
            // and at the start the emptied paragraph pushed above it is. slice already baked the
            // level's visuals into the moved spans (it builds them from fullSpanStyle) and copied
            // the paragraph style, so the level is assigned the way the parsers do and
            // applyHeadingStyle strips the visuals off whichever half comes out plain.
            val splitHeadingStyle = richSpan.paragraph.headingStyle
            if (splitHeadingStyle != HeadingStyle.Normal) {
                newParagraph.headingStyle = splitHeadingStyle

                // applyHeadingStyle(Normal) unmerges the level's SpanStyle field by field without
                // asking where each field came from, so it clears any fontSize and fontWeight the
                // spans carry, not only the ones the heading contributed. That is safe here only
                // because the half it is called on is always the empty one: the sole style it can
                // eat is the caret style on the new blank line. Extending this to a half that holds
                // text would eat bold the user applied independently of the heading.
                if (newParagraph.isEmpty())
                    newParagraph.applyHeadingStyle(HeadingStyle.Normal)
                else if (richSpan.paragraph.isEmpty())
                    richSpan.paragraph.applyHeadingStyle(HeadingStyle.Normal)
            }

            // Enter at the start of a checked task adds an item above it, and the check stays with the text.
            val upperType = richSpan.paragraph.type
            val lowerType = newParagraph.type
            if (
                upperType is ConfigurableListLevel && upperType.checked == true &&
                lowerType is ConfigurableListLevel && lowerType.isTask &&
                richSpan.paragraph.children.all { it.hasOnlyNewLines() } && !newParagraph.isEmpty()
            ) {
                richSpan.paragraph.type = upperType.withChecked(false)
                newParagraph.type = lowerType.withChecked(true)
            }

            // Get the text before and after the slice index
            val beforeText = tempTextFieldValue.text.substring(0, sliceIndex + 1)
            val afterText = tempTextFieldValue.text.substring(sliceIndex + 1)

            // Update the text field value to include the new paragraph custom start text
            tempTextFieldValue = tempTextFieldValue.copy(
                text = beforeText + newParagraph.type.startText + afterText,
                selection = TextRange(
                    start = tempTextFieldValue.selection.start + newParagraph.type.startText.length,
                    end = tempTextFieldValue.selection.end + newParagraph.type.startText.length,
                ),
            )

            // Add the new paragraph
            if (newParagraph.type.startText.isNotEmpty()) {
                justInsertedListParagraph = true
            }

            richParagraphList.add(paragraphIndex + 1, newParagraph)

            // Update the paragraph type of the paragraphs after the new paragraph
            val newParagraphType = newParagraph.type

            if (newParagraphType is OrderedList) {
                newOrderedItems.add(newParagraph)
            } else if (richSpan.paragraph.isFromLineBreak) {
                splitLineIndex = paragraphIndex
            }
            if (splitLineIndex != -1) linesBelowSplit++

            // Remove one from the index to continue searching for paragraphs
            index--
        }

        numberNewOrderedItems(newOrderedItems)
        if (splitLineIndex != -1) {
            // The new lines can end the list that went on below the line break. Once for all of them, and with the
            // offsets of the text as it is now.
            getRichSpanByTextIndex(Int.MAX_VALUE)
            checkOrderedListsNumbers(
                startParagraphIndex = splitLineIndex,
                endParagraphIndex = splitLineIndex + linesBelowSplit,
                textLengthBefore = tempTextFieldValue.text.length,
            )
        }
    }

    /** The new lines above the one that is split are still in the text. */
    private fun RichSpan.hasOnlyNewLines(): Boolean =
        text.all { it == '\n' } && children.all { it.hasOnlyNewLines() }

    /** Numbers [items], which are in the reverse order of the text, and the items below them. */
    private fun numberNewOrderedItems(items: List<RichParagraph>) {
        if (items.isEmpty()) return

        // Gives all spans their offsets in the text as it is now, with every new line and its marker.
        getRichSpanByTextIndex(Int.MAX_VALUE)
        val edits = MarkerEdits(tempTextFieldValue)
        var index = 0
        var firstUnnumbered = 0
        items.asReversed().fastForEach { item ->
            while (index < richParagraphList.size && richParagraphList[index] !== item) index++
            val type = item.type
            if (index == richParagraphList.size || index < firstUnnumbered || type !is OrderedList) return@fastForEach

            firstUnnumbered = adjustOrderedListsNumbers(
                startParagraphIndex = index,
                startNumber = type.number,
                edits = edits,
            )
        }
        tempTextFieldValue = edits.result()
    }

    /**
     * Handles adding or removing the style in [toAddSpanStyle] and [toRemoveSpanStyle] from the selected text.
     */
    private fun applyRichSpanStyleToSelectedText() {
        applyRichSpanStyleToTextRange(selection)
    }

    /**
     * Handles adding or removing the style in [toAddSpanStyle] and [toRemoveSpanStyle] from a given [TextRange].
     *
     * @param textRange The [TextRange] to apply the styles to.
     */
    private fun applyRichSpanStyleToTextRange(
        textRange: TextRange
    ) {
        // Get the rich span list of the selected text
        val link = toAddRichSpanStyle as? RichSpanStyle.Link
        val selectedRichSpanList = getRichSpanListByTextRange(textRange)
            .let { if (link == null) it else linkFormulas(it, link) }

        val startSelectionIndex = textRange.min
        val endSelectionIndex = textRange.max

        // Loop through the rich span list
        for (i in selectedRichSpanList.lastIndex downTo 0) {
            val richSpan = selectedRichSpanList[i]

            // Get the text before, during, and after the selected text
            val beforeText =
                if (startSelectionIndex in richSpan.textRange)
                    richSpan.text.substring(0, startSelectionIndex - richSpan.textRange.start)
                else
                    ""

            val middleText =
                richSpan.text.substring(
                    maxOf(startSelectionIndex - richSpan.textRange.start, 0),
                    minOf(endSelectionIndex - richSpan.textRange.start, richSpan.text.length)
                )

            val afterText =
                if (endSelectionIndex - 1 in richSpan.textRange)
                    richSpan.text.substring(endSelectionIndex - richSpan.textRange.start)
                else
                    ""

            val richSpanFullSpanStyle = richSpan.fullSpanStyle
            val newSpanStyle =
                richSpanFullSpanStyle.customMerge(toAddSpanStyle).unmerge(toRemoveSpanStyle)

            val startApplyStyleIndex = maxOf(startSelectionIndex, richSpan.textRange.start)

            handleUpdatingRichSpan(
                richSpan = richSpan,
                startIndex = startApplyStyleIndex,
                beforeText = beforeText,
                middleText = middleText,
                afterText = afterText,
                newSpanStyle = newSpanStyle,
            )
        }

        updateTextFieldValue(textFieldValue)
    }

    /**
     * Puts each formula that has one of [richSpans] into a span with [link], because the style of a formula is what makes
     * it one. The whole formula gets the link. Returns the spans that are in no formula.
     */
    private fun linkFormulas(richSpans: List<RichSpan>, link: RichSpanStyle.Link): List<RichSpan> {
        val (inFormulas, others) = richSpans.partition { it.formula() != null }
        val formulas = inFormulas.mapNotNullTo(hashSetOf<RichSpanStyle>()) { it.formula()?.richSpanStyle }
        fun visit(spans: MutableList<RichSpan>) {
            for (index in spans.indices) {
                val span = spans[index]
                if (span.richSpanStyle !is FormulaSource) {
                    visit(span.children)
                } else if (span.richSpanStyle in formulas) {
                    val linkSpan = RichSpan(
                        paragraph = span.paragraph,
                        parent = span.parent,
                        textRange = TextRange(span.textRange.min),
                        richSpanStyle = link,
                    )
                    spans[index] = linkSpan
                    linkSpan.children += span
                    span.parent = linkSpan
                }
            }
        }
        inFormulas.mapTo(linkedSetOf()) { it.paragraph }.forEach { visit(it.children) }
        return others
    }

    /**
     * Apply [toAddSpanStyle] and [toRemoveSpanStyle] to a [RichSpan].
     *
     * @param richSpan The [RichSpan] to apply the styles to.
     * @param beforeText The text before applying the styles.
     * @param middleText The text to apply the styles to.
     * @param afterText The text after applying the styles.
     * @param startIndex The start index of the text to apply the styles to.
     * @param richSpanFullSpanStyle The [SpanStyle] of the [RichSpan].
     * @param newSpanStyle The new [SpanStyle] to apply to the [RichSpan].
     * @param isTyped Whether [middleText] is typed now, not text that was there.
     */
    private fun handleUpdatingRichSpan(
        richSpan: RichSpan,
        beforeText: String,
        middleText: String,
        afterText: String,
        startIndex: Int,
        richSpanFullSpanStyle: SpanStyle = richSpan.fullSpanStyle,
        newSpanStyle: SpanStyle = richSpanFullSpanStyle.customMerge(toAddSpanStyle)
            .unmerge(toRemoveSpanStyle),
        newRichSpanStyle: RichSpanStyle =
            when {
                toAddRichSpanStyle !is RichSpanStyle.Default ->
                    toAddRichSpanStyle

                toRemoveRichSpanStyleKClass == richSpan.richSpanStyle::class ->
                    RichSpanStyle.Default

                else ->
                    richSpan.richSpanStyle
            },
        isTyped: Boolean = false,
    ) {
        val losesStyleAroundIt = richSpan.losesStyleAroundIt()

        // Reference comparison: a same-class rich span style with a different value (or a
        // re-applied equal instance carrying a new payload) must still replace the stored one.
        if (
            richSpanFullSpanStyle == newSpanStyle &&
            newRichSpanStyle === richSpan.richSpanStyle &&
            !losesStyleAroundIt
        ) return

        if (
            !losesStyleAroundIt &&
            (toRemoveSpanStyle == SpanStyle() || !richSpanFullSpanStyle.isSpecifiedFieldsEquals(
                toRemoveSpanStyle
            )) &&
            (toRemoveRichSpanStyleKClass == RichSpanStyle.Default::class || newRichSpanStyle::class == richSpan.richSpanStyle::class)
        ) {
            applyStyleToRichSpan(
                richSpan = richSpan,
                beforeText = beforeText,
                middleText = middleText,
                afterText = afterText,
                startIndex = startIndex,
            )
        } else {
            handleRemovingStyleFromRichSpan(
                richSpan = richSpan,
                beforeText = beforeText,
                middleText = middleText,
                afterText = afterText,
                startIndex = startIndex,
                newSpanStyle = newSpanStyle,
                newRichSpanStyle = newRichSpanStyle,
                isTyped = isTyped,
            )
        }
    }

    /** Whether the style to remove, such as inline code, is not on this span but around it. The mark of the span stays. */
    private fun RichSpan.losesStyleAroundIt(): Boolean =
        (richSpanStyle is RichSpanStyle.Default || richSpanStyle is MarkRichSpanStyle) &&
            toAddRichSpanStyle is RichSpanStyle.Default &&
            toRemoveRichSpanStyleKClass != RichSpanStyle.Default::class &&
            toRemoveRichSpanStyleKClass == fullStyle::class

    /**
     * Handles applying a new [SpanStyle] and a new [RichSpanStyle] to a [RichSpan].
     *
     * @param richSpan The [RichSpan] to apply the new [SpanStyle] to.
     * @param beforeText The text before applying the styles.
     * @param middleText The text to apply the styles to.
     * @param afterText The text after applying the styles.
     * @param startIndex The start index of the text to apply the styles to.
     */
    private fun applyStyleToRichSpan(
        richSpan: RichSpan,
        beforeText: String,
        middleText: String,
        afterText: String,
        startIndex: Int,
    ) {
        val fullSpanStyle = richSpan.fullSpanStyle

        // A link or inline code goes inside the mark instead of replacing it.
        val staysAround = richSpan.richSpanStyle is MarkRichSpanStyle &&
            toAddRichSpanStyle !is RichSpanStyle.Default &&
            middleText.isNotEmpty()

        // Simplify the richSpan tree if possible, by avoiding creating a new RichSpan.
        if (
            !staysAround &&
            beforeText.isEmpty() &&
            afterText.isEmpty() &&
            richSpan.children.isEmpty()
        ) {
            richSpan.text = middleText
            richSpan.spanStyle = richSpan.spanStyle
                .copy(textDecoration = fullSpanStyle.textDecoration)
                .customMerge(toAddSpanStyle)
            richSpan.richSpanStyle =
                if (toAddRichSpanStyle !is RichSpanStyle.Default)
                    toAddRichSpanStyle
                else
                    richSpan.richSpanStyle

            return
        }

        richSpan.text = beforeText
        val newRichSpan =
            RichSpan(
                paragraph = richSpan.paragraph,
                parent = richSpan,
                text = middleText,
                textRange = TextRange(
                    startIndex,
                    startIndex + middleText.length
                ),
                spanStyle = SpanStyle(textDecoration = fullSpanStyle.textDecoration).customMerge(
                    toAddSpanStyle
                ),
                richSpanStyle =
                    if (toAddRichSpanStyle !is RichSpanStyle.Default)
                        toAddRichSpanStyle
                    else
                        richSpan.richSpanStyle,
            )

        val parent = richSpan.parent
        val index =
            parent?.children?.indexOf(richSpan) ?: richSpan.paragraph.children.indexOf(richSpan)
        var isRemoved = false

        val isRichSpanStylingEmpty =
            richSpan.spanStyle == SpanStyle() && richSpan.richSpanStyle is RichSpanStyle.Default

        if (middleText.isNotEmpty()) {
            if (
                !staysAround &&
                (isRichSpanStylingEmpty || richSpan.text.isEmpty()) &&
                index != -1 &&
                richSpan.children.isEmpty()
            ) {
                newRichSpan.parent = richSpan.parent

                if (!isRichSpanStylingEmpty) {
                    newRichSpan.spanStyle = richSpan.spanStyle.customMerge(newRichSpan.spanStyle)
                    if (richSpan.richSpanStyle !is RichSpanStyle.Default && newRichSpan.richSpanStyle is RichSpanStyle.Default)
                        newRichSpan.richSpanStyle = richSpan.richSpanStyle
                }

                if (parent != null) {
                    parent.children.add(index + 1, newRichSpan)

                    if (richSpan.text.isEmpty()) {
                        parent.children.removeAt(index)
                        isRemoved = true
                    }
                } else {
                    richSpan.paragraph.children.add(index + 1, newRichSpan)

                    if (richSpan.text.isEmpty()) {
                        richSpan.paragraph.children.removeAt(index)
                        isRemoved = true
                    }
                }
            } else {
                richSpan.children.add(0, newRichSpan)
                newRichSpan.parent = richSpan
            }
        }

        if (afterText.isNotEmpty()) {
            val afterRichSpan =
                RichSpan(
                    paragraph = richSpan.paragraph,
                    parent = richSpan,
                    text = afterText,
                    textRange = TextRange(
                        startIndex + middleText.length,
                        startIndex + middleText.length + afterText.length
                    ),
                )

            if (
                (isRichSpanStylingEmpty || richSpan.text.isEmpty()) &&
                index != -1 &&
                richSpan.children.isEmpty()
            ) {
                afterRichSpan.parent = richSpan.parent

                if (!isRichSpanStylingEmpty) {
                    afterRichSpan.spanStyle =
                        richSpan.spanStyle.customMerge(afterRichSpan.spanStyle)
                    if (richSpan.richSpanStyle !is RichSpanStyle.Default && afterRichSpan.richSpanStyle is RichSpanStyle.Default)
                        afterRichSpan.richSpanStyle = richSpan.richSpanStyle
                }

                val addIndex =
                    if (isRemoved || middleText.isEmpty())
                        index + 1
                    else
                        index + 2

                if (parent != null) {
                    parent.children.add(addIndex, afterRichSpan)

                    if (richSpan.text.isEmpty() && !isRemoved)
                        parent.children.removeAt(index)
                } else {
                    richSpan.paragraph.children.add(addIndex, afterRichSpan)

                    if (richSpan.text.isEmpty() && !isRemoved)
                        richSpan.paragraph.children.removeAt(index)
                }
            } else {
                richSpan.children.add(1, afterRichSpan)
                afterRichSpan.parent = richSpan
            }
        } else {
            val firstRichSpan = richSpan.children.firstOrNull()
            val secondRichSpan = richSpan.children.getOrNull(1)

            if (
                firstRichSpan != null &&
                secondRichSpan != null &&
                firstRichSpan.spanStyle == secondRichSpan.spanStyle &&
                firstRichSpan.richSpanStyle == secondRichSpan.richSpanStyle
            ) {
                firstRichSpan.text += secondRichSpan.text
                firstRichSpan.adoptChildrenOf(secondRichSpan)
                richSpan.children.removeAt(1)
            }

            if (
                firstRichSpan != null &&
                richSpan.text.isEmpty() &&
                richSpan.children.size == 1 &&
                // A span has one of these styles, so a link around code stays a span of its own.
                (richSpan.richSpanStyle is RichSpanStyle.Default ||
                    firstRichSpan.richSpanStyle is RichSpanStyle.Default ||
                    richSpan.richSpanStyle == firstRichSpan.richSpanStyle)
            ) {
                richSpan.text = firstRichSpan.text
                richSpan.spanStyle = richSpan.spanStyle.customMerge(firstRichSpan.spanStyle)
                if (firstRichSpan.richSpanStyle !is RichSpanStyle.Default) richSpan.richSpanStyle = firstRichSpan.richSpanStyle
                richSpan.children.clear()
                richSpan.adoptChildrenOf(firstRichSpan)
            }
        }
    }

    /**
     * Handles removing a [SpanStyle] from a [RichSpan].
     *
     * @param richSpan The [RichSpan] to remove the [SpanStyle] from.
     * @param beforeText The text before removing the styles.
     * @param middleText The text to remove the styles from.
     * @param afterText The text after removing the styles.
     * @param startIndex The start index of the text to remove the styles from.
     * @param newSpanStyle The new [SpanStyle] to apply to the [RichSpan].
     * @param newRichSpanStyle The new [RichSpanStyle] to apply to the [RichSpan].
     * @param isTyped Whether [middleText] is typed now, not text that was there.
     */
    private fun handleRemovingStyleFromRichSpan(
        richSpan: RichSpan,
        beforeText: String,
        middleText: String,
        afterText: String,
        startIndex: Int,
        newSpanStyle: SpanStyle,
        newRichSpanStyle: RichSpanStyle,
        isTyped: Boolean,
    ) {
        // A span that only holds others has no text to change. They are handled on their own, and
        // it may already have left the tree with them. The span of a blank line has the style for
        // what is typed there, so it is changed.
        if (middleText.isEmpty() && richSpan.paragraph.isNotEmpty()) return

        // A list marker is in the selection too, but it is not one of the paragraph's spans.
        if (richSpan === richSpan.paragraph.type.startRichSpan) return

        // Typed text stays inside its link. In a link of its own, nothing typed after it would join it.
        val spansAround = generateSequence(richSpan.parent) { it.parent }
        val styleAroundTypedText = when {
            !isTyped -> null
            toRemoveRichSpanStyleKClass == RichSpanStyle.Default::class ->
                richSpan.fullStyle.takeIf { newRichSpanStyle === richSpan.richSpanStyle }
            toClearRichSpanStyles || toAddRichSpanStyle !is RichSpanStyle.Default -> null
            else -> spansAround.map { it.fullStyle }
                .firstOrNull { it::class != toRemoveRichSpanStyleKClass && !it.acceptsNewTextAtEdges }
        }?.takeUnless { it.acceptsNewTextAtEdges }
        val linkAroundTypedText = spansAround.firstOrNull {
            styleAroundTypedText != null &&
                !it.richSpanStyle.isAtomic &&
                it.fullStyle == styleAroundTypedText &&
                newSpanStyle.isSpecifiedFieldsEquals(it.fullSpanStyle, strict = true)
        }

        // Everything of the paragraph that follows the removed style and sits inside a span that has
        // it moves out next to the new span, in the order of the text. Every span keeps only its own
        // style: a relative font size that an outer span has too would multiply.
        val parentRichSpan =
            linkAroundTypedText ?: spansAround.firstOrNull {
                newRichSpanStyle::class == it.richSpanStyle::class &&
                    // Bold text inside inline code is still code.
                    (toRemoveRichSpanStyleKClass == RichSpanStyle.Default::class ||
                        it.fullStyle::class != toRemoveRichSpanStyleKClass &&
                        (!toClearRichSpanStyles || it.fullStyle is RichSpanStyle.Default)) &&
                    newSpanStyle.isSpecifiedFieldsEquals(it.fullSpanStyle, strict = true)
            }
        val afterIndex = startIndex + middleText.length

        // A span that its parent or paragraph does not hold has no place to move out to.
        val movedOutOf = generateSequence(richSpan) { it.parent }.takeWhile { it !== parentRichSpan }
        if (movedOutOf.any { span -> (span.parent?.children ?: span.paragraph.children).none { it === span } }) return

        var middle = RichSpan(
            paragraph = richSpan.paragraph,
            text = middleText,
            textRange = TextRange(startIndex, afterIndex),
            spanStyle = parentRichSpan?.let { newSpanStyle.diff(it.fullSpanStyle) } ?: newSpanStyle,
            richSpanStyle = newRichSpanStyle.takeIf { linkAroundTypedText == null || it is MarkRichSpanStyle }
                ?: RichSpanStyle.Default,
        )
        var after = listOf(
            RichSpan(
                paragraph = richSpan.paragraph,
                text = afterText,
                textRange = TextRange(afterIndex, afterIndex + afterText.length),
                spanStyle = richSpan.spanStyle,
                richSpanStyle = richSpan.richSpanStyle.takeUnless { it.isAtomic && afterText.isEmpty() }
                    ?: RichSpanStyle.Default,
            ).also { it.adoptChildrenOf(richSpan) }
        ).withoutPlainWrapper()

        richSpan.text = beforeText
        richSpan.children.clear()

        var topRichSpan = richSpan
        while (true) {
            val container = topRichSpan.parent
            if (container == null || container === parentRichSpan) break

            val index = container.children.indexOf(topRichSpan)
            val following = container.children.drop(index + 1)
            container.children.subList(index + 1, container.children.size).clear()
            if (topRichSpan.hasNoText()) container.children.removeAt(index)

            // The text keeps the other styles around it, such as its link when it loses bold or inline code.
            // Clearing takes all of them but a mark. An image or a token that holds other text is not repeated.
            val style = container.richSpanStyle.takeUnless { it.isAtomic } ?: RichSpanStyle.Default
            if (
                style !is RichSpanStyle.Default &&
                style::class != toRemoveRichSpanStyleKClass &&
                style != linkAroundTypedText?.fullStyle &&
                (style is MarkRichSpanStyle || !toClearRichSpanStyles || toRemoveRichSpanStyleKClass == RichSpanStyle.Default::class)
            )
                middle = middle.wrappedIn(style)

            val wrapper = RichSpan(
                paragraph = richSpan.paragraph,
                textRange = TextRange(afterIndex),
                spanStyle = container.spanStyle,
                richSpanStyle = style,
            )
            (after + following).fastForEach {
                it.parent = wrapper
                wrapper.children += it
            }
            after = listOf(wrapper).withoutPlainWrapper()

            topRichSpan = container
        }

        val siblings = parentRichSpan?.children ?: richSpan.paragraph.children
        val index = siblings.indexOf(topRichSpan)
        val isTopLeftEmpty = topRichSpan.hasNoText()
        if (isTopLeftEmpty) siblings.removeAt(index)

        val moved = mutableListOf(middle)
        after.fastForEach { span ->
            val last = moved.last()
            if (
                last.children.isEmpty() &&
                last.spanStyle == span.spanStyle &&
                last.richSpanStyle is RichSpanStyle.Default &&
                span.richSpanStyle is RichSpanStyle.Default
            ) {
                last.text += span.text
                last.adoptChildrenOf(span)
            } else {
                moved += span
            }
        }
        moved.fastForEach { it.parent = parentRichSpan }
        siblings.addAll(if (isTopLeftEmpty) index else index + 1, moved)
    }

    /** Unlike [RichSpan.isEmpty], also true for what is left of an image or a token once its text moved out. */
    private fun RichSpan.hasNoText(): Boolean = text.isEmpty() && children.all { it.isEmpty() }

    /**
     * Replaces a single span without text or a [RichSpanStyle] of its own by its children, which
     * take over its style. A span with one keeps its children together, and an empty one is dropped.
     */
    private fun List<RichSpan>.withoutPlainWrapper(): List<RichSpan> {
        val wrapper = single()
        return when {
            wrapper.isEmpty() -> emptyList()
            wrapper.text.isNotEmpty() || wrapper.richSpanStyle !is RichSpanStyle.Default -> this
            else -> wrapper.children.filterNot { it.isEmpty() }.onEach {
                it.parent = null
                it.spanStyle = wrapper.spanStyle.customMerge(it.spanStyle)
            }
        }
    }

    /** The [RichSpanStyle]s of the spans around this one, from the inside out. An image or a token does not go with its text. */
    private fun RichSpan.stylesAround(): List<RichSpanStyle> =
        generateSequence(parent) { it.parent }
            .map { it.richSpanStyle }
            .filter { it !is RichSpanStyle.Default && !it.isAtomic }
            .toList()

    private fun RichSpan.wrappedInAll(styles: List<RichSpanStyle>): RichSpan =
        styles.fold(this) { span, style -> span.wrappedIn(style) }

    private fun RichSpan.wrappedIn(style: RichSpanStyle): RichSpan {
        if (richSpanStyle == style) return this
        if (richSpanStyle is RichSpanStyle.Default) {
            richSpanStyle = style
            return this
        }
        // The background of a mark is its color, so it stays on the mark.
        val markColor =
            if (richSpanStyle is MarkRichSpanStyle) spanStyle.background else Color.Unspecified
        val wrapper = RichSpan(
            paragraph = paragraph,
            textRange = TextRange(textRange.min),
            spanStyle = if (richSpanStyle is MarkRichSpanStyle) spanStyle.copy(background = Color.Unspecified) else spanStyle,
            richSpanStyle = style,
        )
        spanStyle = SpanStyle(background = markColor)
        parent = wrapper
        wrapper.children += this
        return wrapper
    }

    private fun addRichSpanAtPosition(
        vararg richSpan: RichSpan,
        index: Int,
    ) {
        val previousIndex = index - 1

        val activeRichSpan = getRichSpanByTextIndex(previousIndex)?.let { spanInFrontOfFormula(it, index) ?: it }

        // A divider takes nothing in, so the spans go beside it. They get a line of their own later.
        val divider = (activeRichSpan ?: getRichSpanByTextIndex(previousIndex, ignoreCustomFiltering = true))
            ?.takeIf { it.richSpanStyle is DividerSpanStyle }
        if (divider != null) {
            val siblings = divider.paragraph.children
            richSpan.forEach { it.paragraph = divider.paragraph }
            siblings.addAll(siblings.indexOf(divider) + if (index > divider.textRange.min) 1 else 0, richSpan.toList())
            return
        }

        // At the start of an empty text, or right behind a span that takes no text at the end of its paragraph.
        if (activeRichSpan == null) {
            val paragraph =
                if (previousIndex < 0) richParagraphList.first()
                else getRichParagraphListByTextRange(TextRange(previousIndex)).firstOrNull() ?: richParagraphList.last()
            richSpan.forEach { it.paragraph = paragraph }
            paragraph.children.addAll(richSpan)
            return
        }

        val startIndex = max(0, index - activeRichSpan.textRange.min)
        val beforeText = activeRichSpan.text.substring(0, startIndex)
        val afterText = activeRichSpan.text.substring(startIndex)

        // Simplify the richSpan tree if possible, by avoiding creating a new RichSpan.
        if (
            beforeText.isEmpty() &&
            afterText.isEmpty() &&
            activeRichSpan.children.isEmpty() &&
            richSpan.size == 1
        ) {
            activeRichSpan.text = richSpan.first().text
            activeRichSpan.richSpanStyle = richSpan.first().richSpanStyle
            return
        }

        activeRichSpan.text = beforeText

        var addedTextLength = 0
        for (i in richSpan.lastIndex downTo 0) {
            val newRichSpan = richSpan[i]
            newRichSpan.paragraph = activeRichSpan.paragraph
            newRichSpan.parent = activeRichSpan
            activeRichSpan.children.add(
                0,
                newRichSpan
            )
            addedTextLength += newRichSpan.text.length
        }
        if (afterText.isNotEmpty()) {
            activeRichSpan.children.add(
                1,
                RichSpan(
                    paragraph = activeRichSpan.paragraph,
                    parent = activeRichSpan,
                    text = afterText,
                    textRange = TextRange(
                        index + addedTextLength,
                        index + addedTextLength + afterText.length
                    ),
                )
            )
        } else {
            val firstRichSpan = activeRichSpan.children.firstOrNull()
            val secondRichSpan = activeRichSpan.children.getOrNull(1)

            if (
                firstRichSpan != null &&
                secondRichSpan != null &&
                firstRichSpan.spanStyle == secondRichSpan.spanStyle &&
                firstRichSpan.richSpanStyle == secondRichSpan.richSpanStyle
            ) {
                firstRichSpan.text += secondRichSpan.text
                firstRichSpan.adoptChildrenOf(secondRichSpan)
                activeRichSpan.children.removeAt(1)
            }

            if (
                firstRichSpan != null &&
                activeRichSpan.text.isEmpty() &&
                activeRichSpan.children.size == 1 &&
                activeRichSpan.richSpanStyle is RichSpanStyle.Default
            ) {
                activeRichSpan.text = firstRichSpan.text
                activeRichSpan.spanStyle = activeRichSpan.spanStyle.customMerge(firstRichSpan.spanStyle)
                activeRichSpan.richSpanStyle = firstRichSpan.richSpanStyle
                activeRichSpan.children.clear()
                activeRichSpan.adoptChildrenOf(firstRichSpan)
            }
        }
    }

    private fun getToShiftRichSpanList(
        startRichSpan: RichSpan,
        endRichSpan: RichSpan?,
    ): List<RichSpan> {
        val toShiftRichSpanList: MutableList<RichSpan> = mutableListOf()
        var previousRichSpan: RichSpan?
        var currentRichSpan: RichSpan? = startRichSpan

        while (true) {
            previousRichSpan = currentRichSpan
            currentRichSpan = currentRichSpan?.parent

            if (currentRichSpan == null || currentRichSpan == endRichSpan) {
                break
            } else {
                val index = currentRichSpan.children.indexOf(previousRichSpan)
                if (index in 0 until currentRichSpan.children.lastIndex) {
                    ((index + 1)..currentRichSpan.children.lastIndex).forEach {
                        val richSpan = currentRichSpan.children[it]
                        richSpan.spanStyle = richSpan.fullSpanStyle
                        richSpan.parent = endRichSpan
                        toShiftRichSpanList.add(richSpan)
                    }
                    currentRichSpan.children.removeRange(index + 1, currentRichSpan.children.size)
                }
            }
        }

        return toShiftRichSpanList
    }

    /**
     * Slice [RichParagraph] by [startIndex] and [richSpan] that contains [startIndex].
     * The passed [RichParagraph] will be modified, containing only the text before [startIndex].
     * And the new [RichParagraph] will be returned, containing the text after [startIndex].
     *
     * @param startIndex The start index of the slice.
     * @param richSpan The [RichSpan] that contains [startIndex].
     * @return The new [RichParagraph].
     */
    private fun RichParagraph.slice(
        startIndex: Int,
        richSpan: RichSpan,
        removeSliceIndex: Boolean,
    ): RichParagraph {
        val depthInItem = depthInItem
        val newRichParagraph = RichParagraph(
            paragraphStyle = paragraphStyle,
            type = type.getNextParagraphType(),
            quote = quote?.next(),
            listDepth = depthInItem,
        )

        var previousRichSpan: RichSpan
        var currentRichSpan: RichSpan = richSpan

        val textStartIndex =
            if (startIndex == type.startRichSpan.textRange.min)
                startIndex - richSpan.textRange.min + type.startRichSpan.text.length
            else
                startIndex - richSpan.textRange.min

        newRichParagraph.type.startRichSpan.paragraph = newRichParagraph
        newRichParagraph.type.startRichSpan.textRange = TextRange(
            0,
            newRichParagraph.type.startRichSpan.text.length
        )

        val beforeText =
            richSpan.text.substring(
                startIndex = 0,
                endIndex = textStartIndex
                    .coerceIn(0, richSpan.text.length)
            )
        val afterTextStartIndex =
            if (removeSliceIndex)
                textStartIndex + 1
            else
                textStartIndex
        val afterText =
            richSpan.text.substring(
                startIndex = afterTextStartIndex
                    .coerceIn(0, richSpan.text.length)
            )

        richSpan.text = beforeText
        richSpan.textRange = TextRange(
            richSpan.textRange.min,
            richSpan.textRange.min + beforeText.length
        )

        // A mid-span split keeps the rich span style on both halves, also when only styled
        // parts inside the span follow. Empty tails start
        // clean (the empty-paragraph case is styled by preserveStyleOnEmptyLine), and an
        // atomic span's style is only carried along when the whole span moves.
        val richSpanStoredStyle = richSpan.storedStyle
        val newRichSpanStyle =
            if ((afterText.isEmpty() && richSpan.children.all { it.isEmpty() }) || (richSpanStoredStyle.isAtomic && beforeText.isNotEmpty()))
                RichSpanStyle.Default
            else
                richSpanStoredStyle
        val newRichSpan = RichSpan(
            paragraph = newRichParagraph,
            parent = null,
            text = afterText,
            textRange = TextRange(
                startIndex,
                startIndex + afterText.length
            ),
            spanStyle = richSpan.fullSpanStyle,
            richSpanStyle = newRichSpanStyle,
        )

        // An atomic span that moved as a whole leaves nothing behind. An image without text would still be drawn.
        if (richSpanStoredStyle.isAtomic && beforeText.isEmpty()) richSpan.richSpanStyle = RichSpanStyle.Default

        // Only the innermost style is in the new span.
        newRichParagraph.children.add(
            if (newRichSpanStyle is RichSpanStyle.Default) newRichSpan else newRichSpan.wrappedInAll(richSpan.stylesAround())
        )

        // Walked backwards so removeAt stays valid, and inserted at the front for the same
        // reason: appending would hand the tail span its children in reverse, which reorders
        // the text of every paragraph split inside a run that has styled runs nested under it.
        for (i in richSpan.children.lastIndex downTo 0) {
            val childRichSpan = richSpan.children[i]
            richSpan.children.removeAt(i)
            childRichSpan.parent = newRichSpan
            childRichSpan.paragraph = newRichParagraph
            childRichSpan.updateChildrenParagraph(newRichParagraph)
            newRichSpan.children.add(0, childRichSpan)
        }

        while (true) {
            previousRichSpan = currentRichSpan
            currentRichSpan = currentRichSpan.parent ?: break

            val index = currentRichSpan.children.indexOf(previousRichSpan)
            if (index in 0 until currentRichSpan.children.lastIndex) {
                ((index + 1)..currentRichSpan.children.lastIndex).forEach {
                    val childRichSpan = currentRichSpan.children[it]
                    val stylesAround = childRichSpan.stylesAround()
                    childRichSpan.spanStyle = childRichSpan.fullSpanStyle
                    childRichSpan.parent = null
                    childRichSpan.paragraph = newRichParagraph
                    childRichSpan.updateChildrenParagraph(newRichParagraph)
                    newRichParagraph.children.add(childRichSpan.wrappedInAll(stylesAround))
                }
                currentRichSpan.children.removeRange(index + 1, currentRichSpan.children.size)
            }
        }

        val index = richSpan.paragraph.children.indexOf(previousRichSpan)
        if (index in 0 until richSpan.paragraph.children.lastIndex) {
            ((index + 1)..richSpan.paragraph.children.lastIndex).forEach {
                val childRichSpan = richSpan.paragraph.children[it]
                childRichSpan.spanStyle = childRichSpan.fullSpanStyle
                childRichSpan.parent = null
                childRichSpan.paragraph = newRichParagraph
                childRichSpan.updateChildrenParagraph(newRichParagraph)
                newRichParagraph.children.add(childRichSpan)
            }
            richSpan.paragraph.children.removeRange(index + 1, richSpan.paragraph.children.size)
        }

        // An empty line is not one below a `<br>` any more.
        if (!isLineBreakLine && type !is ConfigurableListLevel) listDepth = depthInItem

        passUnknownBlockTo(newRichParagraph)
        return newRichParagraph
    }

    /**
     * Slice [RichSpan] by [startIndex] and [richSpan] that contains [startIndex].
     * The passed [RichSpan] will be modified, containing only the text before [startIndex].
     * And the new [RichSpan] will be returned, containing the text after [startIndex].
     *
     * @param startIndex The start index of the slice.
     * @param richSpan The [RichSpan] that contains [startIndex].
     * @return The new [RichSpan].
     */
    private fun RichSpan.slice(
        startIndex: Int,
        richSpan: RichSpan,
    ): RichSpan {
        val newRichSpan = RichSpan(
            paragraph = richSpan.paragraph,
        )

        var previousRichSpan: RichSpan
        var currentRichSpan: RichSpan = richSpan

        val textStartIndex = startIndex - richSpan.textRange.min
        val beforeText =
            if (textStartIndex > 0) richSpan.text.substring(0, textStartIndex) else "" // + ' '
        val afterText = richSpan.text.substring(textStartIndex + 1)

        richSpan.text = beforeText
        richSpan.textRange = TextRange(
            richSpan.textRange.min,
            richSpan.textRange.min + beforeText.length
        )

        val afterRichSpan = RichSpan(
            paragraph = richSpan.paragraph,
            parent = newRichSpan,
            text = afterText,
            textRange = TextRange(
                startIndex,
                startIndex + afterText.length
            ),
            spanStyle = richSpan.fullSpanStyle,
        )

        newRichSpan.children.add(afterRichSpan)

        for (i in richSpan.children.lastIndex downTo 0) {
            val childRichSpan = richSpan.children[i]
            richSpan.children.removeAt(i)
            childRichSpan.parent = afterRichSpan
            afterRichSpan.children.add(childRichSpan)
        }

        while (true) {
            previousRichSpan = currentRichSpan
            currentRichSpan = currentRichSpan.parent ?: break

            val index = currentRichSpan.children.indexOf(previousRichSpan)
            if (index in 0 until currentRichSpan.children.lastIndex) {
                ((index + 1)..currentRichSpan.children.lastIndex).forEach {
                    val childRichSpan = currentRichSpan.children[it]
                    childRichSpan.spanStyle = childRichSpan.fullSpanStyle
                    childRichSpan.parent = null
                    newRichSpan.children.add(childRichSpan)
                }
                currentRichSpan.children.removeRange(index + 1, currentRichSpan.children.size)
            }
        }

        val index = richSpan.paragraph.children.indexOf(previousRichSpan)
        if (index in 0 until richSpan.paragraph.children.lastIndex) {
            ((index + 1)..richSpan.paragraph.children.lastIndex).forEach {
                val childRichSpan = richSpan.paragraph.children[it]
                childRichSpan.spanStyle = childRichSpan.fullSpanStyle
                childRichSpan.parent = null
                newRichSpan.children.add(childRichSpan)
            }
            richSpan.paragraph.children.removeRange(index + 1, richSpan.paragraph.children.size)
        }

        return newRichSpan
    }

    /**
     * Merges two [RichParagraph]s into one.
     * The [firstParagraph] will be modified, containing the text of both [firstParagraph] and [secondParagraph].
     * And the [secondParagraph] will be removed.
     *
     * @param firstParagraph The first [RichParagraph].
     * @param secondParagraph The second [RichParagraph].
     */
    private fun mergeTwoRichParagraphs(
        firstParagraph: RichParagraph,
        secondParagraph: RichParagraph,
    ) {
        // Update the children paragraph of the second paragraph to the first paragraph.
        secondParagraph.updateChildrenParagraph(firstParagraph)

        // A heading keeps its visuals on its spans, so spans joining one have to take them too.
        // Without this, backspacing a paragraph into a heading left the heading half styled, and
        // reloading the document (toHtml writes the whole paragraph as a heading) rendered it
        // differently from what the user was looking at.
        val headingStyle = firstParagraph.headingStyle
        if (headingStyle != HeadingStyle.Normal) {
            secondParagraph.children.fastForEach { richSpan ->
                richSpan.spanStyle = richSpan.spanStyle.customMerge(headingStyle.defaultSpanStyle)
            }
        }

        // Add the children of the second paragraph to the first paragraph.
        firstParagraph.children.addAll(secondParagraph.children)

        // Remove the second paragraph from the rich paragraph list.
        richParagraphList.remove(secondParagraph)
    }

    /**
     * Updates the [currentAppliedSpanStyle] to the [SpanStyle] that should be applied to the current selection.
     */
    private fun updateCurrentSpanStyle() {
        // Not the public `selection` getter: during an InputTransformation replay the BTF2
        // buffer has not committed yet, so textFieldState.selection is still the pre-edit
        // value. The computed view prefers pendingSelectionDuringSync, which is correct both
        // mid-replay and at rest.
        val selection = textFieldValue.selection
        if (selection.collapsed) {
            val richSpan = getRichSpanByTextIndex(textIndex = selection.min - 1)

            currentAppliedRichSpanStyle = richSpan
                ?.appliedStyle
                ?: RichSpanStyle.Default
            currentAppliedSpanStyle = richSpan
                ?.fullSpanStyle
                ?: RichSpanStyle.DefaultSpanStyle

//            if (
//                config.preserveStyleOnEmptyLine &&
//                (richSpan == null || (richSpan.isFirstInParagraph && richSpan.paragraph.isEmpty()))
//            ) {
//                val paragraphBefore =
//                    if (selection.min - 2 < 0)
//                        null
//                    else
//                        getRichParagraphByTextIndex(selection.min - 2)
//
//                if (paragraphBefore == null || paragraphBefore.isNotEmpty()) {
//                    toAddRichSpanStyle = currentRichSpanStyle
//                    toAddSpanStyle = currentSpanStyle
//                }
//            }
        } else {
            val richSpanList = getRichSpanListByTextRange(selection)

            currentAppliedRichSpanStyle = richSpanList
                .getCommonRichStyle()
                ?: RichSpanStyle.Default
            currentAppliedSpanStyle = richSpanList
                .getCommonStyle()
                ?: RichSpanStyle.DefaultSpanStyle
        }
    }

    /**
     * Gets the common [RichSpanStyle] of the [RichSpan]s in the [textRange].
     *
     * @param textRange The [TextRange] to get the common [RichSpanStyle] from.
     * @return The common [RichSpanStyle] of the [RichSpan]s in the [textRange].
     */
    private fun getCommonRichSpanStyleByTextRange(
        textRange: TextRange,
    ): RichSpanStyle {
        val richSpanList = getRichSpanListByTextRange(textRange)

        return richSpanList.getCommonRichStyle() ?: RichSpanStyle.Default
    }

    /**
     * Gets the common [SpanStyle] of the [RichSpan]s in the [textRange].
     *
     * @param textRange The [TextRange] to get the common [SpanStyle] from.
     * @return The common [SpanStyle] of the [RichSpan]s in the [textRange].
     */
    private fun getCommonSpanStyleByTextRange(
        textRange: TextRange,
    ): SpanStyle {
        val richSpanList = getRichSpanListByTextRange(textRange)

        return richSpanList.getCommonStyle() ?: RichSpanStyle.DefaultSpanStyle
    }

    /**
     * A `<br>` continuation is written inside the tag of the line it continues, so the two
     * must share a heading level. Cuts the links of [paragraph] to the line above and to the
     * line below where the levels differ. Links further along the block are not its concern.
     */
    private fun cutLineBreakLinksAcrossHeadingLevels(paragraph: RichParagraph) {
        val index = richParagraphList.indexOf(paragraph)
        if (index < 0) return

        val previous = richParagraphList.getOrNull(index - 1)
        if (previous == null || previous.headingStyle != paragraph.headingStyle)
            paragraph.isFromLineBreak = false

        val next = richParagraphList.getOrNull(index + 1)
        if (next != null && next.headingStyle != paragraph.headingStyle)
            next.isFromLineBreak = false
    }

    /** The index of the last `<br>` line of the paragraph at [index], or [index] when it has none. */
    private fun lastLineBreakLineIndex(index: Int): Int {
        var last = index
        while (richParagraphList.getOrNull(last + 1)?.isFromLineBreak == true) last++
        return last
    }

    /**
     * Clears [RichParagraph.isFromLineBreak] on the given paragraph and all
     * consecutive trailing paragraphs that have `isFromLineBreak = true`.
     *
     * This ensures that when a paragraph's style or type changes, its `<br>`
     * continuations become independent paragraphs in the HTML output.
     */
    private fun clearLineBreakContinuations(
        paragraph: RichParagraph,
        index: Int = richParagraphList.indexOf(paragraph),
    ) {
        paragraph.listDepth = paragraph.depthInItem
        paragraph.isFromLineBreak = false
        if (index < 0) return
        for (i in (index + 1)..richParagraphList.lastIndex) {
            if (!richParagraphList[i].isFromLineBreak) break
            richParagraphList[i].listDepth = richParagraphList[i].depthInItem
            richParagraphList[i].isFromLineBreak = false
        }
    }

    /**
     * Updates the [currentAppliedParagraphStyle] to the [ParagraphStyle] that should be applied to the current selection.
     */
    private fun updateCurrentParagraphStyle() {
        // See [updateCurrentSpanStyle]: the pending-aware view, not the public getter.
        val selection = textFieldValue.selection
        if (selection.collapsed) {
            // The first lookup has no answer right behind a divider or a token.
            val richParagraph = getRichParagraphByTextIndex(selection.min - 1)
                ?: getRichSpanByTextIndex(selection.min - 1, ignoreCustomFiltering = true)?.paragraph

            currentRichParagraphType = richParagraph?.type
                ?: richParagraphList.firstOrNull()?.type
                        ?: DefaultParagraph()
            currentAppliedParagraphStyle = richParagraph?.paragraphStyle
                ?: richParagraphList.firstOrNull()?.paragraphStyle
                        ?: RichParagraph.DefaultParagraphStyle
            isUnorderedList = richParagraph?.type?.isBullet == true
            isOrderedList = richParagraph?.type is OrderedList
            isTaskList = richParagraph?.type?.isTask == true
            isTaskListItemChecked = (richParagraph?.type as? ConfigurableListLevel)?.checked == true
            isList = richParagraph?.type is ConfigurableListLevel
            isQuote = richParagraph?.quote != null
            canIncreaseListLevel = richParagraph?.let { canIncreaseListLevel(listOf(it)) } == true
            canDecreaseListLevel = richParagraph?.let { canDecreaseListLevel(listOf(it)) } == true
            currentOrderedListStyleType = (richParagraph?.type as? OrderedList)?.styleTypeOverride
            currentUnorderedListStyleType = (richParagraph?.type as? UnorderedList)?.styleTypeOverride
        } else {
            val selectedParagraphs = getRichParagraphListByTextRange(selection)
            val richParagraphList = selectedParagraphs.withoutDividers()

            currentRichParagraphType = richParagraphList
                .getCommonType()
                ?: DefaultParagraph()
            currentAppliedParagraphStyle = richParagraphList
                .getCommonStyle()
                ?: ParagraphStyle()

            isUnorderedList = richParagraphList.all { it.type.isBullet }
            isOrderedList = richParagraphList.all { it.type is OrderedList }
            isTaskList = richParagraphList.all { it.type.isTask }
            isTaskListItemChecked = richParagraphList.all { (it.type as? ConfigurableListLevel)?.checked == true }
            isList = richParagraphList.all { it.type is ConfigurableListLevel }
            isQuote = selectedParagraphs.all { it.quote != null }
            canIncreaseListLevel = canIncreaseListLevel(richParagraphList)
            canDecreaseListLevel = canDecreaseListLevel(richParagraphList)
            currentOrderedListStyleType =
                if (isOrderedList) richParagraphList.map { (it.type as OrderedList).styleTypeOverride }.distinct().singleOrNull()
                else null
            currentUnorderedListStyleType =
                if (richParagraphList.all { it.type is UnorderedList })
                    richParagraphList.map { (it.type as UnorderedList).styleTypeOverride }.distinct().singleOrNull()
                else null
        }
    }

    /** The composables that show this state, in the order they first laid it out. */
    private val textLayoutSources = mutableListOf<TextLayoutSource>()

    /** See [TextLayoutSource.measuredCodeLines]. */
    internal var lastMeasuredCodeLines: List<Pair<String, Boolean>> = emptyList()
        private set

    /** The one [textLayoutResult] comes from. */
    internal var textLayoutOwner: TextLayoutSource? = null
        private set

    /**
     * Takes the layout of a composable that shows this state. A [source] must be passed to
     * [onTextLayoutSourceDisposed] when it leaves the composition.
     */
    internal fun onTextLayout(
        textLayoutResult: TextLayoutResult,
        density: Density,
        source: TextLayoutSource? = null,
    ) {
        // Text fields call this while they measure, and lay out again when something read here
        // changes. Every composable on this state writes its own layout to it, so observed reads
        // would make them invalidate each other forever (#887).
        Snapshot.withoutReadObservation {
            if (source == null) {
                this.textLayoutResult = textLayoutResult
            } else {
                source.layoutResult = textLayoutResult
                if (source !in textLayoutSources) textLayoutSources += source
                if (source.takesOverFrom(textLayoutOwner)) textLayoutOwner = source
                if (source === textLayoutOwner) this.textLayoutResult = textLayoutResult
            }
            adjustRichParagraphLayout(
                textLayoutResult = textLayoutResult,
                density = density,
                source = source,
            )
            // When the user adds characters, refreshActiveTriggerQuery runs against the
            // OLD text layout (the new caret position is past the old layout's valid range),
            // so caretRect ends up stale. Re-resolve it now that we have the fresh layout.
            refreshActiveTriggerCaretRect()
        }
    }

    /**
     * Remembers which code lines wrap in the layout [source] draws. A parent that asks an editor for its
     * size gets layouts of other widths before that one, so [onTextLayout] is too early.
     */
    internal fun onTextLayoutDrawn(source: TextLayoutSource) {
        Snapshot.withoutReadObservation {
            val layout = source.layoutResult ?: return
            if (layout === source.codeLinesLayout || !layout.isForModelText(annotatedString.length)) return
            source.codeLinesLayout = layout
            val codeLines = renderedCodeBlocks.flatMap { it.edgeLines }
            source.onCodeLinesLaidOut(annotatedString.text, codeLines, layout.wrapsOf(codeLines))
        }
    }

    /** The editor in use is [source] now: its layout is the one presses and popups refer to. */
    internal fun onTextLayoutSourceFocusChanged(source: TextLayoutSource, focused: Boolean) {
        source.isFocused = focused
        if (focused && source in textLayoutSources) showLayoutOf(source)
    }

    /** Hands what [source] set over to the composables that stay. */
    internal fun onTextLayoutSourceDisposed(source: TextLayoutSource) {
        if (!textLayoutSources.remove(source)) return
        lastMeasuredCodeLines = source.measuredCodeLines
        if (textLayoutOwner === source) {
            textLayoutOwner = null
            (textLayoutSources.firstOrNull { it.isEditor } ?: textLayoutSources.firstOrNull())?.let(::showLayoutOf)
        }
        if (textLayoutSources.any { it.markerWidths.isNotEmpty() } && applySharedMarkerWidths())
            invalidateStyles()
    }

    private fun showLayoutOf(source: TextLayoutSource) {
        textLayoutOwner = source
        textLayoutResult = source.layoutResult
        refreshActiveTriggerCaretRect()
    }

    /**
     * The width of a list marker is part of the shared text, so composables with different text
     * sizes would keep correcting each other. Each marker takes the width of the first composable
     * that measured it: the ones before it may cut the text off above the marker, or draw a code
     * block in a way that leaves their layout unusable here.
     */
    private fun applySharedMarkerWidths(): Boolean {
        var isParagraphUpdated = false
        richParagraphList.fastForEach { paragraph ->
            val type = paragraph.type
            if (type !is ConfigurableStartTextWidth || type.startText.isEmpty()) return@fastForEach
            val marker = markerOf(paragraph)
            val width = textLayoutSources.firstNotNullOfOrNull { it.markerWidths[marker] } ?: return@fastForEach
            startTextWidthCache[type.startText] = width
            if (type.startTextWidth != width) {
                type.startTextWidth = width
                isParagraphUpdated = true
            }
        }
        return isParagraphUpdated
    }

    private fun markerOf(paragraph: RichParagraph): Pair<String, SpanStyle> =
        paragraph.type.startText to listMarkerSpanStyle(paragraph)

    /**
     * Update the active query's [TriggerQuery.caretRect] using the current [textLayoutResult].
     * No-op when there is no active query or no layout yet.
     */
    private fun refreshActiveTriggerCaretRect() {
        val query = _activeTriggerQuery ?: return
        val layout = textLayoutResult ?: return
        val caret = textFieldValue.selection.min
        val fresh = runCatching { layout.getCursorRect(caret) }.getOrNull()
        if (fresh != query.caretRect) {
            _activeTriggerQuery = query.copy(caretRect = fresh)
        }
    }

    /** The end of the text that has a line. `maxLines` and `singleLine` leave out the text below it. */
    private fun TextLayoutResult.laidOutTextLength(textLength: Int): Int =
        if (
            multiParagraph.didExceedMaxLines &&
            multiParagraph.maxLines > 0 &&
            multiParagraph.maxLines != Int.MAX_VALUE &&
            multiParagraph.lineCount > 0
        )
            getLineEnd(minOf(multiParagraph.maxLines, multiParagraph.lineCount) - 1)
        else
            textLength

    private fun adjustRichParagraphLayout(
        textLayoutResult: TextLayoutResult,
        density: Density,
        source: TextLayoutSource? = null,
    ) {
        var isParagraphUpdated = false
        // Alone, a composable settles each marker by itself and needs no record of the widths.
        val sharingSource = source?.takeIf { textLayoutSources.size > 1 }

        val layoutTextLength = annotatedString.text.length

        // Skip if the layout result is stale (text changed since layout was computed)
        if (!textLayoutResult.isForModelText(layoutTextLength)) return

        val offsetLimit = textLayoutResult.laidOutTextLength(layoutTextLength)

        if (sharingSource != null) {
            val measuredFor = textLayoutResult.layoutInput.style to density
            if (sharingSource.measuredFor != measuredFor) sharingSource.markerWidths.clear()
            sharingSource.measuredFor = measuredFor
        }

        // Snapshot the list to avoid ConcurrentModificationException on SnapshotStateList
        val paragraphs = richParagraphList.toList()

        paragraphs.forEachIndexed { index, richParagraph ->
            val paragraphType = richParagraph.type

            if (
                paragraphType is ConfigurableStartTextWidth &&
                paragraphType.startText.isNotEmpty() &&
                paragraphType.startRichSpan.textRange.min >= 0 &&
                paragraphType.startRichSpan.textRange.max <= offsetLimit &&
                // A prefix whose end wrapped to the next line has no width to read here,
                // and feeding the bogus distance back into the indent never settles.
                textLayoutResult.getLineForOffset(paragraphType.startRichSpan.textRange.min) ==
                textLayoutResult.getLineForOffset(paragraphType.startRichSpan.textRange.max)
            ) {
                val distanceSp = with(density) {
                    textLayoutResult.markerWidth(paragraphType.startRichSpan.textRange).toSp()
                }

                if (sharingSource != null) {
                    val marker = markerOf(richParagraph)
                    val known = sharingSource.markerWidths[marker]
                    // Equal markers can measure a rounding error apart, which must not
                    // pass for a new width on every layout.
                    if (known == null || (known.value - distanceSp.value).absoluteValue > MarkerWidthTolerance)
                        sharingSource.markerWidths[marker] = distanceSp
                    return@forEachIndexed
                }

                if (paragraphType.startTextWidth != distanceSp) {
                    paragraphType.startTextWidth = distanceSp
                    isParagraphUpdated = true
                }
                // Remember the measured width for this prefix string so future
                // paragraphs with the same prefix can render correctly on the first
                // frame instead of relying on this self-correction pass.
                startTextWidthCache[paragraphType.startText] = distanceSp
            }
        }

        if (sharingSource != null) isParagraphUpdated = applySharedMarkerWidths()

        if (isParagraphUpdated)
            updateTextFieldValue(textFieldValue)
    }

    /**
     * Pre-populates `startTextWidth` on any list-style paragraphs that were just
     * created with `0.sp` (the default) using widths previously measured for the
     * same prefix string. Called immediately before each render path rebuilds the
     * annotated string so the first paint of a fresh list paragraph picks up the
     * correct `TextIndent` instead of one frame at the indent origin.
     */
    private fun applyCachedStartTextWidths() {
        if (startTextWidthCache.isEmpty()) return
        richParagraphList.fastForEach { paragraph ->
            val type = paragraph.type
            if (type is ConfigurableStartTextWidth && type.startTextWidth == 0.sp) {
                startTextWidthCache[type.startText]?.let { cached ->
                    type.startTextWidth = cached
                }
            }
        }
    }

    /**
     * Measures the prefix of every list paragraph that has no width yet, so a state that has
     * never been laid out renders its first frame with the final `TextIndent`. The layout pass
     * in [adjustRichParagraphLayout] still has the last word on the width.
     */
    internal fun measureStartTextWidths(
        textMeasurer: TextMeasurer,
        style: TextStyle,
        density: Density,
    ) {
        val widths = mutableMapOf<Pair<String, SpanStyle>, TextUnit>()
        var isParagraphUpdated = false

        richParagraphList.fastForEach { paragraph ->
            val type = paragraph.type
            if (type !is ConfigurableStartTextWidth || type.startText.isEmpty() || type.startTextWidth != 0.sp)
                return@fastForEach

            val markerStyle = listMarkerSpanStyle(paragraph)
            type.startTextWidth = widths.getOrPut(type.startText to markerStyle) {
                // The prefix ends with a space, which a line does not count when it is last:
                // measure up to a character placed after it instead.
                val layout = textMeasurer.measure(
                    text = AnnotatedString(type.startText + StartTextWidthSentinel, markerStyle),
                    style = style,
                    softWrap = false,
                )
                with(density) {
                    layout.getHorizontalPosition(type.startText.length, usePrimaryDirection = true)
                        .absoluteValue
                        .toSp()
                }
            }
            isParagraphUpdated = true
        }

        if (isParagraphUpdated)
            updateTextFieldValue(textFieldValue)
    }

    /**
     * Test-only: simulates an `adjustRichParagraphLayout` pass having recorded a
     * measured prefix width for [startText]. Used to verify the cache → render
     * pipeline without spinning up a real Compose layout in unit tests.
     */
    internal fun recordMeasuredPrefixWidthForTest(startText: String, width: TextUnit) {
        startTextWidthCache[startText] = width
    }

    internal fun getLinkByOffset(offset: Offset, layout: TextLayoutResult?): String? {
        val richSpan = getRichSpanByOffset(offset, layout)
        val linkRichSpan = getLinkRichSpan(richSpan)

        return (linkRichSpan?.richSpanStyle as? RichSpanStyle.Link)?.url
    }

    private fun getLinkRichSpan(initialRichSpan: RichSpan?): RichSpan? {
        var richSpan = initialRichSpan

        while (richSpan != null && richSpan.richSpanStyle !is RichSpanStyle.Link) {
            richSpan = richSpan.parent
        }

        return richSpan
    }

    internal fun getTokenByOffset(offset: Offset, layout: TextLayoutResult?): RichSpanStyle.Token? {
        val richSpan = getRichSpanByOffset(offset, layout)
        return getTokenRichSpan(richSpan)?.richSpanStyle as? RichSpanStyle.Token
    }

    internal fun isToken(offset: Offset, layout: TextLayoutResult?): Boolean {
        val richSpan = getRichSpanByOffset(offset, layout)
        return getTokenRichSpan(richSpan) != null
    }

    @InternalRichTextApi
    public fun getTokenByTextIndex(textIndex: Int): RichSpanStyle.Token? {
        val richSpan = getRichSpanByTextIndex(textIndex, true) ?: return null
        return getTokenRichSpan(richSpan)?.richSpanStyle as? RichSpanStyle.Token
    }

    private fun getTokenRichSpan(initialRichSpan: RichSpan?): RichSpan? {
        var richSpan = initialRichSpan
        while (richSpan != null && richSpan.richSpanStyle !is RichSpanStyle.Token) {
            richSpan = richSpan.parent
        }
        return richSpan
    }

    private fun getRichSpanByOffset(offset: Offset, layout: TextLayoutResult?): RichSpan? {
        if (layout == null) return null
        val position = layout.getOffsetForPosition(offset)
            .coerceAtMost(textFieldState.text.length)
        return getRichSpanByTextIndex(position, true)
    }

    private fun isSelectionGestureLive(): Boolean =
        treatSelectionChangesAsGesture ||
                selectionGesturePressed ||
                selectionGestureLastActivity?.let { it.elapsedNow() < SelectionGestureGrace } == true

    /** The atomic span [offset] is strictly inside of, as a text range. */
    private fun atomicRangeAround(offset: Int): TextRange? =
        styledRichSpanList.firstNotNullOfOrNull { span ->
            span.fullTextRange.takeIf { span.richSpanStyle.isAtomic && it.min < offset && offset < it.max }
        }

    /**
     * Moves each edge of [range] out of the atomic span it is strictly inside of. A range grows to
     * cover the span and a caret takes the nearer edge. An edge that stepped in from [previous]
     * (a key press, a move of one character) goes on to the far edge instead, so the caret can
     * cross the span and a selection can shrink across it.
     */
    internal fun snapToAtomicSpans(range: TextRange, previous: TextRange? = null): TextRange {
        fun snap(offset: Int, from: Int?, outwardToStart: Boolean): Int {
            val atomic = atomicRangeAround(offset) ?: return offset
            val toStart = when {
                from != null && from != offset && (isWithinPhysicalKeyWindow() || (offset - from).absoluteValue == 1) ->
                    offset < from
                range.collapsed -> offset - atomic.min < atomic.max - offset
                else -> outwardToStart
            }
            return if (toStart) atomic.min else atomic.max
        }

        val start = snap(range.start, previous?.start, outwardToStart = range.start <= range.end)
        if (range.collapsed) return TextRange(start)
        return TextRange(start, snap(range.end, previous?.end, outwardToStart = range.end < range.start))
    }

    /**
     * Corrects the moving edge of a drag selection: it may not extend below the
     * pointer's line, a selection handle resting on a paragraph's end may not run onto the
     * next paragraph's first word, and it may not land exactly on a paragraph's start offset
     * (which would select the virtual separator and highlight the next line). Select-all,
     * collapsed carets, selections without a live gesture, and selections right after a
     * physical key press with no pointer pressed (a hardware keyboard on a touch platform,
     * where every change counts as a gesture) pass through untouched.
     */
    private fun adjustGestureSelection(
        selection: TextRange,
        previousSelection: TextRange,
    ): TextRange {
        if (selection.collapsed || !isSelectionGestureLive())
            return selection

        // A held Shift auto-repeats its key down on some desktops, so the key window alone
        // would exempt a shift+drag with the mouse; a pressed pointer owns the change.
        if (!selectionGesturePressed && isWithinPhysicalKeyWindow())
            return selection

        selectionGestureLastActivity = kotlin.time.TimeSource.Monotonic.markNow()

        // Only the moving edge may be corrected: the other edge is the anchor, and on
        // a backward drag the anchor is the max, legitimately below the pointer's
        // line. When both edges changed (first event of a gesture) the moving edge is
        // unknown and nothing is corrected.
        val oldSelection = previousSelection
        val movingEdgeIsMax = when {
            selection.start == oldSelection.start && selection.end != oldSelection.end ->
                selection.end > selection.start

            selection.end == oldSelection.end && selection.start != oldSelection.start ->
                selection.start > selection.end

            else -> false
        }
        if (!movingEdgeIsMax)
            return selection

        val max = selection.max
        if (max <= 0 || max >= textFieldValue.text.length)
            return selection

        // Dragging into the empty area after a short line maps to the next
        // paragraph's start, and the platform's word acceleration then swallows the
        // next line's first word; the pointer's line is the user's intent.
        val pointer = selectionGesturePointer
        val pointerFresh =
            selectionGesturePointerMark?.let { it.elapsedNow() < SelectionGesturePointerFreshness } == true
        val layout = textLayoutResult
        if (
            pointer != null &&
            pointerFresh &&
            layout != null &&
            layout.isForModelText(textFieldValue.text.length)
        ) {
            val pointerLine = layout.getLineForVerticalPosition(
                pointer.y.coerceIn(0f, layout.size.height.toFloat())
            )
            val maxLine = layout.getLineForOffset(max)
            if (maxLine > pointerLine) {
                val clampedMax = layout.getLineEnd(pointerLine, visibleEnd = true)
                if (clampedMax > selection.min && clampedMax < max) {
                    return if (selection.start > selection.end)
                        TextRange(clampedMax, selection.end)
                    else
                        TextRange(selection.start, clampedMax)
                }
            }
        }

        // Selection handles exist on the touch platforms only, and their drags never deliver a
        // pointer, so the rule for them works from offsets alone (see
        // [firstWordEndAfterParagraphEnd]). The press check keeps a desktop keyboard extension
        // inside the gesture grace out of it.
        val handleDragPossible = treatSelectionChangesAsGesture || selectionGesturePressed
        if (handleDragPossible && (pointer == null || !pointerFresh)) {
            val firstWordEnd = firstWordEndAfterParagraphEnd(oldSelection.max)
            if (firstWordEnd != null && max > oldSelection.max + 1 && max <= firstWordEnd)
                return selection.withMax(oldSelection.max)
        }

        val isParagraphStart = laterParagraphStarts().any { it == max }
        if (!isParagraphStart)
            return selection

        return selection.withMax(max - 1)
    }

    private fun TextRange.withMax(newMax: Int): TextRange =
        if (start > end) TextRange(newMax, end) else TextRange(start, newMax)

    /** The start offset of every paragraph but the first, list prefix included. */
    private fun laterParagraphStarts(): Sequence<Int> =
        richParagraphList
            .asSequence()
            .drop(1)
            .map { paragraph ->
                val firstChild = paragraph.getFirstNonEmptyChild() ?: paragraph.type.startRichSpan
                firstChild.textRange.min - paragraph.type.startText.length
            }

    /**
     * When [offset] is the end of a paragraph (the position of its separator), the end of the
     * first word of the paragraph after it, prefix excluded; null otherwise.
     *
     * An end handle dragged into the empty space right of a paragraph's last line hits the
     * next paragraph's start, and the platform's word acceleration then runs the selection
     * over that paragraph's first word. From offsets alone that is indistinguishable from a
     * handle placed on the first word itself, so the clamp is narrow: it only holds a handle
     * that was resting exactly on the paragraph end, and only up to the end of the first word.
     */
    private fun firstWordEndAfterParagraphEnd(offset: Int): Int? {
        val text = textFieldValue.text
        richParagraphList.asSequence().drop(1).forEach { paragraph ->
            val firstChild = paragraph.getFirstNonEmptyChild() ?: paragraph.type.startRichSpan
            val textStart = firstChild.textRange.min
            if (textStart - paragraph.type.startText.length - 1 != offset) return@forEach
            var end = textStart
            while (end < text.length && !text[end].isWhitespace()) end++
            return end
        }
        return null
    }

    /**
     * Returns the [RichParagraph] that contains the given [textIndex].
     * If no [RichParagraph] contains the given [textIndex], null is returned.
     *
     * @param textIndex The text index to search for.
     * @return The [RichParagraph] that contains the given [textIndex], or null if no such [RichParagraph] exists.
     */
    private fun getRichParagraphByTextIndex(
        textIndex: Int,
    ): RichParagraph? {
        if (singleParagraphMode || textIndex < 0)
            return richParagraphList.firstOrNull()

        var index = 0
        var paragraphIndex = -1
        return richParagraphList.fastFirstOrNull { richParagraphStyle ->
            paragraphIndex++
            val result = richParagraphStyle.getRichSpanByTextIndex(
                paragraphIndex = paragraphIndex,
                textIndex = textIndex,
                offset = index,
            )
            index = result.first
            result.second != null
        }
    }

    /**
     * Returns a list of [RichParagraph]s that contains at least a part of the given [searchTextRange].
     * If no [RichParagraph] contains at least a part of the given [searchTextRange], an empty list is returned.
     *
     * @param searchTextRange The [TextRange] to search for.
     * @return A list of [RichParagraph]s that contains a part of the given [searchTextRange],
     * or an empty list if no such [RichParagraph] exists.
     */
    internal fun getRichParagraphListByTextRange(searchTextRange: TextRange): List<RichParagraph> {
        if (singleParagraphMode)
            return richParagraphList.toList()

        var index = 0
        val richParagraphList = mutableListOf<RichParagraph>()
        this.richParagraphList.fastForEachIndexed { paragraphIndex, richParagraphStyle ->
            val result = richParagraphStyle.getRichSpanListByTextRange(
                paragraphIndex = paragraphIndex,
                searchTextRange = searchTextRange,
                offset = index,
            )

            val paragraphStartIndex =
                if (paragraphIndex == 0)
                    0
                else if (searchTextRange.collapsed)
                    index + 1
                // If the search text range is not collapsed, we need to ignore the first index of the paragraph.
                // Because the first index of the paragraph is the last index of the previous paragraph.
                else
                    index + 2

            val isCursorInParagraph =
                searchTextRange.min in paragraphStartIndex..result.first ||
                        searchTextRange.max in paragraphStartIndex..result.first

            if (result.second.isNotEmpty() || isCursorInParagraph)
                richParagraphList.add(richParagraphStyle)

            index = result.first
        }
        return richParagraphList
    }

    private fun getOrCreateRichSpanByTextIndex(
        textIndex: Int,
        ignoreCustomFiltering: Boolean = false,
    ): RichSpan? {
        val richSpan =
            getRichSpanByTextIndex(
                textIndex = textIndex,
                ignoreCustomFiltering = ignoreCustomFiltering,
            )

        if (richSpan == null && textIndex < 0) {
            val firstParagraph = richParagraphList.firstOrNull() ?: return null
            val newRichSpan = RichSpan(
                paragraph = firstParagraph,
                text = "",
            )
            firstParagraph.children.add(0, newRichSpan)
            return newRichSpan
        }

        return richSpan
    }

    /**
     * Returns the [RichSpan] that contains the given [textIndex].
     * If no [RichSpan] contains the given [textIndex], null is returned.
     *
     * @param textIndex The text index to search for.
     * @return The [RichSpan] that contains the given [textIndex], or null if no such [RichSpan] exists.
     */
    internal fun getRichSpanByTextIndex(
        textIndex: Int,
        ignoreCustomFiltering: Boolean = false,
    ): RichSpan? {
        // If the text index is equal or less than 0, we can return the first non-empty child of the first paragraph.
        if (textIndex < 0) {
            val firstParagraph = richParagraphList.firstOrNull() ?: return null
            return firstParagraph.getFirstNonEmptyChild(firstParagraph.type.startText.length)
        }

        var index = 0
        richParagraphList.fastForEachIndexed { paragraphIndex, richParagraph ->
            val result = richParagraph.getRichSpanByTextIndex(
                paragraphIndex = paragraphIndex,
                textIndex = textIndex,
                offset = index,
                ignoreCustomFiltering = ignoreCustomFiltering,
            )
            if (result.second != null)
                return result.second
            else
                index = result.first
        }
        return null
    }

    /**
     * Returns a list of [RichSpan]s that contains at least a part of the given [searchTextRange].
     * If no [RichSpan] contains at least a part of the given [searchTextRange], an empty list is returned.
     *
     * @param searchTextRange The [TextRange] to search for.
     * @return A list of [RichSpan]s that contains a part of the given [searchTextRange], or an empty list if no such [RichSpan] exists.
     */
    private fun getRichSpanListByTextRange(searchTextRange: TextRange): List<RichSpan> {
        var index = 0
        val richSpanList = mutableListOf<RichSpan>()
        richParagraphList.fastForEachIndexed { paragraphIndex, richParagraphStyle ->
            val result = richParagraphStyle.getRichSpanListByTextRange(
                paragraphIndex = paragraphIndex,
                searchTextRange = searchTextRange,
                offset = index,
            )
            richSpanList.addAll(result.second)
            index = result.first
        }
        // A divider takes no style, so it does not count for the style that the selected text shares.
        richSpanList.removeAll { it.richSpanStyle is DividerSpanStyle }
        return richSpanList
    }

    /** The paragraphs in [textRange] that can be an item or a heading, or the dividers when it has only those. */
    private fun getTextParagraphs(textRange: TextRange): List<RichParagraph> =
        getRichParagraphListByTextRange(textRange).withoutDividers()

    private fun List<RichParagraph>.withoutDividers(): List<RichParagraph> =
        filterNot { it.isDivider }.ifEmpty { this }

    /**
     * Internal helper for testing
     */
    internal fun printParagraphs() {
        richParagraphList.fastForEachIndexed { i, richParagraph ->
            println("Paragraph $i: $richParagraph")
        }
    }

    /**
     * Returns a copy of this [RichTextState].
     * It can be used to create a snapshot of the current state.
     *
     * @return A copy of this [RichTextState].
     */
    public fun copy(): RichTextState {
        val richParagraphList = richParagraphList.map { paragraph ->
            paragraph.copy().also { copy ->
                // The item above is in the copy too, so a line below a `<br>` stays a line of it.
                if (paragraph.isFromLineBreak && paragraph.listItem != null) {
                    copy.isFromLineBreak = true
                    copy.listDepth = paragraph.listDepth
                }
            }
        }
        val richTextState = RichTextState(richParagraphList)
        richTextState.config.features = config.features
        // The copy has the text beside a divider on its own line already.
        val selection = if (singleParagraphMode) selection else this.richParagraphList.withSeparatedDividers(selection)
        richTextState.updateTextFieldValue(TextFieldValue(richTextState.annotatedString.text, selection))
        richTextState.config.linkColor = config.linkColor
        richTextState.config.linkTextDecoration = config.linkTextDecoration
        richTextState.config.codeSpanColor = config.codeSpanColor
        richTextState.config.codeSpanBackgroundColor = config.codeSpanBackgroundColor
        richTextState.config.codeSpanStrokeColor = config.codeSpanStrokeColor
        richTextState.config.listIndent = config.listIndent
        richTextState.config.orderedListIndent = config.orderedListIndent
        richTextState.config.unorderedListIndent = config.unorderedListIndent
        richTextState.config.unorderedListStyleType = config.unorderedListStyleType
        richTextState.config.orderedListStyleType = config.orderedListStyleType
        richTextState.config.preserveStyleOnEmptyLine = config.preserveStyleOnEmptyLine
        richTextState.config.exitListOnEmptyItem = config.exitListOnEmptyItem
        richTextState.config.listTypingShortcutsEnabled = config.listTypingShortcutsEnabled
        richTextState.config.autoLinkEnabled = config.autoLinkEnabled
        richTextState.config.headingTypingShortcutsEnabled = config.headingTypingShortcutsEnabled
        richTextState.config.quoteTypingShortcutsEnabled = config.quoteTypingShortcutsEnabled
        richTextState.config.quoteStyle = config.quoteStyle
        richTextState.config.dividerColor = config.dividerColor
        richTextState.config.inlineTypingShortcutsEnabled = config.inlineTypingShortcutsEnabled
        richTextState.config.listMarkerStyle = config.listMarkerStyle
        richTextState.config.headingTextStyles = config.headingTextStyles
        richTextState.config.preserveSelectionOnFocusLoss = config.preserveSelectionOnFocusLoss
        richTextState.config.codeBlockBackgroundColor = config.codeBlockBackgroundColor
        richTextState.config.codeBlockShape = config.codeBlockShape
        richTextState.config.codeBlockTextStyle = config.codeBlockTextStyle
        richTextState.config.codeBlockColors = config.codeBlockColors
        richTextState.config.codeBlockTokenizer = config.codeBlockTokenizer
        richTextState.config.suggestedEditStyle = config.suggestedEditStyle

        return richTextState
    }

    /**
     * Updates the [RichTextState] with the given [text].
     *
     * Like [setHtml] and [setMarkdown], this is a programmatic replace: it clears the
     * undo/redo history.
     *
     * @param text The text to update the [RichTextState] with.
     */
    public fun setText(
        text: String,
        selection: TextRange = TextRange(text.length),
    ): RichTextState {
        // A programmatic load is not a typing event: clear history (like setHtml /
        // setMarkdown) and suppress recording for the load itself.
        history.onProgrammaticReplace()

        val textFieldValue =
            TextFieldValue(
                text = text,
                selection = selection,
            )

        val wasSuppressed = suppressHistoryRecording
        suppressHistoryRecording = true
        try {
            // The new text takes the place of the first paragraph, and is in no quote.
            if (renderedQuotes.isNotEmpty()) changeQuotes(richParagraphList.toList()) { null }
            richParagraphList.fastForEach { it.unknownBlock = null }
            onTextFieldValueChange(
                newTextFieldValue = textFieldValue
            )
        } finally {
            suppressHistoryRecording = wasSuppressed
        }
        return this
    }

    /**
     * Updates the [RichTextState] with the given [html].
     *
     * @param html The html to update the [RichTextState] with.
     */
    public fun setHtml(html: String): RichTextState {
        history.onProgrammaticReplace()
        val richParagraphList = admit(paragraphsOfHtml(html))
        updateRichParagraphList(richParagraphList)
        return this
    }

    /** Without quotes the title is all that is left of an alert, so it stays as text. */
    private fun paragraphsOfHtml(html: String): List<RichParagraph> =
        RichTextStateHtmlParser
            .encode(
                input = html,
                registry = spanStyleRegistry,
                keepAlertTitles = RichTextFeature.Quote !in config.features,
                readTables = RichTextFeature.Table in config.features,
            )
            .richParagraphList

    internal fun paragraphsOfMarkdown(markdown: String): List<RichParagraph> =
        RichTextStateMarkdownParser
            .encode(markdown, spanStyleRegistry, config.features)
            .richParagraphList

    /**
     * Inserts the given [html] content after selection in the [RichTextState].
     *
     * The insertion is one undo step.
     *
     * @param html The html content to insert.
     */
    public fun insertHtmlAfterSelection(html: String) {
        val newParagraphs = admit(paragraphsOfHtml(html))
        separateWordBesideDivider()

        recordInsert(newParagraphs, position = selection.max) {
            val position = selection.max

            selection = TextRange(selection.max)

            insertParagraphs(
                newParagraphs = newParagraphs,
                position = position,
            )
        }
    }

    /**
     * Inserts the given [html] content at the specified [position] in the [RichTextState].
     *
     * The insertion behavior depends on the HTML content and the insertion position:
     * 1. If the HTML contains a single paragraph:
     *    - The content is inserted at the exact position within the existing paragraph
     *    - All styles (both span and rich span styles) are preserved
     * 2. If the HTML contains multiple paragraphs:
     *    - The current paragraph is split at the insertion point
     *    - The new paragraphs are inserted between the split parts
     *    - All styles from the original paragraph are preserved in both split parts
     *
     * Special cases:
     * - If position is 0, the content is inserted at the start
     * - If position equals text length, the content is appended at the end
     * - If the HTML is empty, no changes are made
     *
     * The insertion is one undo step.
     *
     * @param html The html content to insert.
     * @param position The position at which to insert the html content.
     */
    public fun insertHtml(html: String, position: Int) {
        val newParagraphs = admit(paragraphsOfHtml(html))
        val movedPosition = separateWordBesideDivider(position)

        recordInsert(newParagraphs, movedPosition) {
            insertParagraphs(
                newParagraphs = newParagraphs,
                position = movedPosition,
            )
        }
    }

    /**
     * Updates the [RichTextState] with the given [markdown].
     *
     * @param markdown The markdown to update the [RichTextState] with.
     */
    public fun setMarkdown(markdown: String): RichTextState {
        history.onProgrammaticReplace()
        val richParagraphList = admit(paragraphsOfMarkdown(markdown))
        updateRichParagraphList(richParagraphList)
        return this
    }

    /**
     * Inserts the given [markdown] content after selection in the [RichTextState].
     *
     * The insertion is one undo step.
     *
     * @param markdown The markdown content to insert.
     */
    public fun insertMarkdownAfterSelection(markdown: String) {
        val newParagraphs = admit(paragraphsOfMarkdown(markdown))
        separateWordBesideDivider()

        recordInsert(newParagraphs, position = selection.max) {
            val position = selection.max

            selection = TextRange(selection.max)

            insertParagraphs(
                newParagraphs = newParagraphs,
                position = position,
            )
        }
    }

    /**
     * Inserts the given [markdown] content at the specified [position] in the [RichTextState].
     *
     * The insertion behavior depends on the Markdown content and the insertion position:
     * 1. If the Markdown contains a single paragraph:
     *    - The content is inserted at the exact position within the existing paragraph
     *    - All styles (both span and rich span styles) are preserved
     * 2. If the Markdown contains multiple paragraphs:
     *    - The current paragraph is split at the insertion point
     *    - The new paragraphs are inserted between the split parts
     *    - All styles from the original paragraph are preserved in both split parts
     *
     * Special cases:
     * - If position is 0, the content is inserted at the start
     * - If position equals text length, the content is appended at the end
     * - If the Markdown is empty, no changes are made
     *
     * The insertion is one undo step.
     *
     * @param markdown The markdown content to insert.
     * @param position The position at which to insert the markdown content.
     */
    public fun insertMarkdown(markdown: String, position: Int) {
        val newParagraphs = admit(paragraphsOfMarkdown(markdown))
        val movedPosition = separateWordBesideDivider(position)

        recordInsert(newParagraphs, movedPosition) {
            insertParagraphs(
                newParagraphs = newParagraphs,
                position = movedPosition,
            )
        }
    }

    /**
     * The new text that waits for the user to accept or reject it, or null when there is none. It is backed by snapshot
     * state, so an app can show its buttons while this is not null:
     *
     * ```kotlin
     * state.suggestedEdit?.let { edit ->
     *     Button(onClick = edit::reject) { Text("Reject") }
     *     Button(onClick = edit::accept) { Text("Accept") }
     * }
     * ```
     */
    @ExperimentalRichTextApi
    public var suggestedEdit: RichTextSuggestedEdit? by mutableStateOf(null)
        private set

    /**
     * Replaces [textRange] with [markdown] and marks the new text until the user accepts or rejects it, see
     * [suggestedEdit]. With a collapsed range the text is only added.
     *
     * - The new text is a part of the document right away, so [toMarkdown] and the other exports have it. To save the
     *   document while the user types, skip saving while [suggestedEdit] is not null, and save when it is null again,
     *   because accepting does not change [annotatedString]. The [Saver] keeps the original.
     * - [RichTextSuggestedEdit.accept] makes the edit one undo step. [RichTextSuggestedEdit.reject] and an undo bring
     *   back the original content and selection. Without a history, only reject does.
     * - When the user or the app changes the document in another way, or suggests another text, the new text is accepted
     *   first, also by a function that then finds nothing to change. Functions that load content, such as
     *   [setMarkdown], end the edit.
     * - The mark is [RichTextConfig.suggestedEditStyle]. It is not a part of the document.
     * - Without any text in [markdown], nothing changes.
     *
     * Spaces and line breaks at the edges of [textRange] stay, except the indentation of code, which the new text brings
     * itself. Offsets outside of the text are moved into it.
     */
    @ExperimentalRichTextApi
    public fun suggestMarkdown(markdown: String, textRange: TextRange = selection) {
        val edit = startSuggestedEdit(textRange, isStreaming = false)
        edit.append(markdown)
        edit.finish(isWhole = true)
    }

    /**
     * Replaces [textRange] with a Markdown text that arrives in pieces, such as the answer of an AI model, and marks
     * the new text until the user accepts or rejects it. It returns when the flow has ended, and then the edit still waits
     * for the user:
     *
     * ```kotlin
     * val paragraph = state.toMarkdown(state.selection)
     * job = scope.launch { state.suggestMarkdown(api.stream("Improve this text: $paragraph")) }
     * ```
     *
     * Everything that the overload for a whole text says is true here too, and:
     *
     * - The original text stays until the first new text can be shown. Unfinished formatting is shown the way it will
     *   most likely look.
     * - The user can't change the text while it arrives, but can scroll, select and copy. An undo rejects the edit.
     *   Turn off toolbar buttons while [RichTextSuggestedEdit.isStreaming] is true, because a change by the app
     *   keeps what has arrived and stops the rest.
     * - To stop it, cancel the job. What has arrived stays and waits for the user, also when the flow fails, and
     *   the exception of the flow is thrown to the caller.
     * - Accepting or rejecting stops the flow, and this function then returns as usual.
     *
     * Call it on the main thread, like the other functions that change the text.
     */
    @ExperimentalRichTextApi
    public suspend fun suggestMarkdown(markdown: Flow<String>, textRange: TextRange = selection) {
        startSuggestedEdit(textRange, isStreaming = true).showAll(markdown)
    }

    internal fun startSuggestedEdit(textRange: TextRange, isStreaming: Boolean): RichTextSuggestedEdit {
        suggestedEdit?.accept()
        val range = separateWordBesideDivider(textRange)
        history.sealPendingGroup()
        val edit = RichTextSuggestedEdit(this, withoutOuterSpaces(snapToAtomicSpans(range.coerceIn(0, annotatedString.text.length))), isStreaming)
        suggestedEdit = edit
        history.pendingEdit = edit.pendingEdit
        cancelActiveTrigger()
        return edit
    }

    /**
     * Sets the paragraphs without building anything from them, for a change that follows right away and builds it all.
     * [annotatedString] is what was built from the same paragraphs before.
     */
    internal fun showParagraphsUnbuilt(paragraphs: List<RichParagraph>, annotatedString: AnnotatedString) {
        richParagraphList.clear()
        richParagraphList.addAll(paragraphs)
        richParagraphList.updateListItemBlocks()
        this.annotatedString = annotatedString
        styledRichSpanList.clear()
        fun addStyled(spans: List<RichSpan>): Unit = spans.fastForEach {
            if (it.richSpanStyle !is RichSpanStyle.Default) styledRichSpanList.add(it)
            addStyled(it.children)
        }
        paragraphs.fastForEach { addStyled(it.children) }
    }

    internal fun endSuggestedEdit() {
        suggestedEdit = null
        history.pendingEdit = null
    }

    /** Whether the editor refuses changes by the user, because a suggested text is still arriving. */
    internal val isTextLocked: Boolean get() = suggestedEdit?.isStreaming == true

    /** Runs [change] without an undo step, and gives the text field one new text at its end instead of each one between. */
    internal inline fun <T> changeForSuggestedEdit(change: () -> T): T {
        val wasSuppressed = suppressHistoryRecording
        val wasSkipping = skipTextFieldStateSync
        suppressHistoryRecording = true
        skipTextFieldStateSync = true
        try {
            return change()
        } finally {
            suppressHistoryRecording = wasSuppressed
            skipTextFieldStateSync = wasSkipping
            setTextFieldStateFromValue(text = textFieldValue.text, selection = textFieldValue.selection)
            // Nobody typed this, so no input method follows it with a space.
            clearImeEditWindow()
        }
    }

    /** Records [insert] at [position] as one undo step, unless [newParagraphs] add nothing there. */
    private inline fun recordInsert(newParagraphs: List<RichParagraph>, position: Int, insert: () -> Unit) {
        val addsContent = newParagraphs.size > 1 || newParagraphs.any { it.isNotEmpty() } ||
            newParagraphs.any { it.type is CodeBlock } && isEmptyTextAt(position)
        recordHistory(CommitTrigger.Structural, enabled = addsContent, block = insert)
    }

    /** Where an empty code block is content: it turns the empty paragraph it lands in into code. */
    private fun isEmptyTextAt(position: Int): Boolean {
        val textIndex = position.coerceIn(0, annotatedString.text.length) - 1
        val paragraph = getRichSpanByTextIndex(textIndex, ignoreCustomFiltering = true)?.paragraph
            ?: richParagraphList.firstOrNull()
        return paragraph == null || (paragraph.isEmpty() && paragraph.type !is CodeBlock)
    }

    /** There is no text to join on the line of a divider, so the new paragraphs go above or below it as they are. */
    private fun insertParagraphsBesideDivider(newParagraphs: List<RichParagraph>, position: Int, dividerIndex: Int) {
        val divider = richParagraphList[dividerIndex]
        val quote = divider.quote
        if (quote != null) newParagraphs.joinQuote(quote)
        newParagraphs.joinListItemsOf(divider)

        val isAbove = position <= (divider.getFirstNonEmptyChild()?.textRange?.min ?: 0)
        val isPlainEmpty = { paragraph: RichParagraph -> paragraph.type is DefaultParagraph && paragraph.isEmpty() }
        // An empty paragraph on the side of the divider stands for the text next to the insertion, which is the divider.
        val isJoinedEmpty = isPlainEmpty(if (isAbove) newParagraphs.last() else newParagraphs.first())
        val paragraphs = when {
            !isJoinedEmpty -> newParagraphs
            isAbove -> newParagraphs.dropLast(1)
            else -> newParagraphs.drop(1)
        }
        if (paragraphs.isEmpty()) return

        paragraphs.first().isFromLineBreak = false
        if (isAbove && quote?.isQuoteStart == true) {
            paragraphs.first().quote = quote
            divider.quote = quote.next()
        }
        richParagraphList.addAll(if (isAbove) dividerIndex else dividerIndex + 1, paragraphs)

        // Above the divider the caret stays behind the new text, in front of the line break to the divider.
        val isCaretAbove = isAbove && !isJoinedEmpty && !paragraphs.last().isDivider && textFieldValue.selection.min == position
        updateRichParagraphList(
            newSelection =
                if (isCaretAbove) TextRange(position + computeTextFromTree().length - annotatedString.text.length - 1)
                else null,
        )
    }

    /**
     * Inserts the given [newParagraphs] at the specified [position] in the [RichTextState].
     *
     * The insertion behavior depends on the paragraphs and the insertion position:
     * 1. If the list contains a single paragraph:
     *    - The content is inserted at the exact position within the existing paragraph
     *    - All styles (both span and rich span styles) are preserved
     * 2. If the list contains multiple paragraphs:
     *    - The current paragraph is split at the insertion point
     *    - The new paragraphs are inserted between the split parts
     *    - All styles from the original paragraph are preserved in both split parts
     *
     * Special cases:
     * - If position is 0, the content is inserted at the start
     * - If position equals text length, the content is appended at the end
     * - If the list is empty, no changes are made
     *
     * @param newParagraphs The new paragraphs to insert.
     * @param position The position at which to insert the new paragraphs.
     */
    internal fun insertParagraphs(
        newParagraphs: List<RichParagraph>,
        position: Int
    ) {
        // A divider or a token stays whole.
        val position = snapToAtomicSpans(TextRange(position.coerceIn(0, annotatedString.text.length))).min

        if (newParagraphs.isEmpty())
            return

        if (richParagraphList.isEmpty())
            richParagraphList.add(RichParagraph())

        richParagraphList.first().let { p ->
            if (p.children.isEmpty())
                p.children.add(RichSpan(paragraph = p))
        }

        val richSpan = getRichSpanByTextIndex(
            textIndex = position - 1,
            ignoreCustomFiltering = true,
        )
            ?: return

        val targetParagraph = richSpan.paragraph
        val paragraphIndex = richParagraphList.indexOf(targetParagraph)

        if (targetParagraph.isDivider && !singleParagraphMode) {
            insertParagraphsBesideDivider(newParagraphs, position, paragraphIndex)
            return
        }

        // Whatever lands inside a code block becomes plain lines of that block.
        val targetCodeBlock = targetParagraph.type as? CodeBlock
        val newParagraphs = if (targetCodeBlock == null) newParagraphs else newParagraphs.asCodeLinesOf(targetCodeBlock)
        val firstNewParagraph = newParagraphs.first()

        // One paragraph inside a formula becomes a part of its source, as typed text does. An image or a divider can't.
        val formula = if (newParagraphs.size == 1 && !firstNewParagraph.isDivider) richSpan.formulaSpans() else null
        val text = if (formula != null) firstNewParagraph.plainText() else ""
        if (formula != null && InlineContentPlaceholder !in text) {
            val start = formula.start
            if (position > start && position < start + formula.text.length && text.isNotEmpty()) {
                val offset = position - richSpan.textRange.min
                richSpan.text = richSpan.text.substring(0, offset) + text + richSpan.text.substring(offset)
                updateRichParagraphList()
                return
            }
        }

        // Whatever lands inside a quote stays in it.
        targetParagraph.quote?.let { newParagraphs.joinQuote(it) }
        newParagraphs.joinListItemsOf(targetParagraph)

        val sliceIndex = max(position, richSpan.textRange.min)

        val targetParagraphFirstHalf = targetParagraph
        val targetParagraphSecondHalf = targetParagraph.slice(
            richSpan = richSpan,
            startIndex = sliceIndex,
            removeSliceIndex = false,
        )

        // One line of code pasted in front of text joins it, as it does in the middle of text.
        val joinsFollowingText = newParagraphs.size == 1 &&
            firstNewParagraph.type is CodeBlock && targetParagraphSecondHalf.isNotEmpty()

        val takesFirstType = targetCodeBlock == null &&
            !joinsFollowingText &&
            targetParagraphFirstHalf.isEmpty() &&
            // A divider in front of text gets a line of its own and leaves that text as it is.
            !(newParagraphs.size == 1 && firstNewParagraph.isDivider && targetParagraphSecondHalf.isNotEmpty()) &&
            (firstNewParagraph.isNotEmpty() || firstNewParagraph.type is CodeBlock)
        // One heading in front of text joins that text and does not turn it into a heading.
        val takesHeading = takesFirstType &&
            firstNewParagraph.headingStyle != HeadingStyle.Normal &&
            (newParagraphs.size > 1 || targetParagraphSecondHalf.isEmpty())

        if (takesFirstType) {
            targetParagraphFirstHalf.paragraphStyle = firstNewParagraph.paragraphStyle
            targetParagraphFirstHalf.type = firstNewParagraph.type
            if (firstNewParagraph.type !is ConfigurableListLevel) targetParagraphFirstHalf.listDepth = firstNewParagraph.listDepth
            // An item or code is no line of the paragraph above.
            if (firstNewParagraph.type !is DefaultParagraph) targetParagraphFirstHalf.isFromLineBreak = false
            // Like a heading, one quoted paragraph in front of text joins that text.
            if (targetParagraphFirstHalf.quote == null && (newParagraphs.size > 1 || targetParagraphSecondHalf.isEmpty()))
                targetParagraphFirstHalf.quote = firstNewParagraph.quote
            if (takesHeading) targetParagraphFirstHalf.headingStyle = firstNewParagraph.headingStyle
        }

        if (newParagraphs.size == 1) {
            // Before position + Pasted Content + After Position

            firstNewParagraph.updateChildrenParagraph(targetParagraphFirstHalf)
            targetParagraphSecondHalf.updateChildrenParagraph(targetParagraphFirstHalf)
            targetParagraphFirstHalf.children.addAll(firstNewParagraph.children)
            targetParagraphSecondHalf.unknownBlock?.let { targetParagraphFirstHalf.unknownBlock = it }
            targetParagraphFirstHalf.children.addAll(targetParagraphSecondHalf.children)
            targetParagraphFirstHalf.removeEmptyChildren()
        } else {
            // Before position + First pasted paragraph
            // Pasted paragraphs between first and last
            // Last pasted paragraph + After position

            val lastNewParagraph = newParagraphs.last()

            // A code block pasted into ordinary text stays whole: the text is split around it
            // and never joins its first or last line.
            val keepsFirstWhole = targetCodeBlock == null &&
                firstNewParagraph.type is CodeBlock && firstNewParagraph.type != targetParagraphFirstHalf.type
            val keepsLastWhole = targetCodeBlock == null &&
                lastNewParagraph.type is CodeBlock && targetParagraphSecondHalf.isNotEmpty()
            val firstIndex = if (keepsFirstWhole) paragraphIndex + 1 else paragraphIndex

            // Before position + First pasted paragraph
            if (keepsFirstWhole) {
                richParagraphList.add(firstIndex, firstNewParagraph)
            } else {
                firstNewParagraph.updateChildrenParagraph(targetParagraphFirstHalf)
                targetParagraphFirstHalf.children.addAll(firstNewParagraph.children)
                targetParagraphFirstHalf.removeEmptyChildren()
            }

            // Pasted paragraphs between first and last
            if (newParagraphs.size >= 3) {
                val middleParagraphs = newParagraphs.subList(1, newParagraphs.size - 1)
                richParagraphList.addAll(firstIndex + 1, middleParagraphs)
            }

            // Last pasted paragraph + After position
            val lastIndex = firstIndex + newParagraphs.size - 1
            if (keepsLastWhole) {
                richParagraphList.add(lastIndex, lastNewParagraph)
                richParagraphList.add(lastIndex + 1, targetParagraphSecondHalf)
            } else {
                targetParagraphSecondHalf.updateChildrenParagraph(lastNewParagraph)
                targetParagraphSecondHalf.unknownBlock?.let { lastNewParagraph.unknownBlock = it }
                lastNewParagraph.children.addAll(targetParagraphSecondHalf.children)
                lastNewParagraph.removeEmptyChildren()
                richParagraphList.add(lastIndex, lastNewParagraph)
            }
        }

        if (takesHeading) cutLineBreakLinksAcrossHeadingLevels(targetParagraphFirstHalf)
        // The line below the insertion can continue the last inserted paragraph.
        if (newParagraphs.size > 1) cutLineBreakLinksAcrossHeadingLevels(newParagraphs.last())

        // Update the state
        updateRichParagraphList()
    }

    /**
     * Updates the [RichTextState] with the given [newRichParagraphList].
     * The [RichTextState] will be updated with the given [newRichParagraphList] and the [annotatedString] will be updated.
     *
     * @param newRichParagraphList The [RichParagraph]s to update the [RichTextState] with.
     */
    internal fun updateRichParagraphList(
        newRichParagraphList: List<RichParagraph>,
        newSelection: TextRange? = null,
    ) {
        richParagraphList.clear()
        richParagraphList.addAll(newRichParagraphList)
        updateRichParagraphList(newSelection = newSelection)
    }

    /**
     * Rebuilds the annotated string and text field value from the paragraph tree.
     *
     * @param newSelection Selection to apply, coerced into the new text bounds; null keeps
     * the previous selection adjusted by the length delta.
     * @param newComposition Currently inert: [textFieldState]'s own composition is never
     * written from here, so this value is computed and discarded. Left for a later cleanup.
     * @param keepsWordBesideDivider True for a rebuild that changes no text, which must not end a
     * composition beside a divider, see [inputsBesideDivider].
     */
    internal fun updateRichParagraphList(
        newSelection: TextRange? = null,
        newComposition: TextRange? = null,
        keepsWordBesideDivider: Boolean = false,
    ) {
        if (richParagraphList.isEmpty())
            richParagraphList.add(RichParagraph())
        if (singleParagraphMode) richParagraphList.removeDividers()
        else if (!keepsWordBesideDivider) richParagraphList.separateDividers()
        richParagraphList.updateListItemBlocks()
        if (isBuilt) richParagraphList.readSourcesWith(config.features, spanStyleRegistry)

        val beforeTextLength = annotatedString.text.length
        // Read before the rebuild below replaces `annotatedString`: after it, the computed
        // `textFieldValue` would pair the NEW text with the OLD (not yet synced)
        // `textFieldState.selection`, and TextFieldValue's constructor silently clamps that
        // stale selection into the new (possibly shorter) text's bounds, corrupting the read
        // this delta computation depends on.
        val beforeSelectionMin = textFieldValue.selection.min

        val newStyledRichSpanList = mutableListOf<RichSpan>()

        usedInlineContentMapKeys.clear()

        // See [updateAnnotatedString] for why this runs before the rebuild - same
        // reason: ensures freshly-parsed list paragraphs from setMarkdown / setHtml
        // get the cached prefix width before their first frame.
        applyCachedStartTextWidths()

        annotatedString = buildAnnotatedString {
            var index = 0
            richParagraphList.fastForEachIndexed { i, richParagraph ->
                val headingSpanStyle = config.headingSpanStyleFor(richParagraph.headingStyle)
                withStyle(renderedParagraphStyle(richParagraph, i)) {
                    // Also asked for without a marker, because it tidies the spans of an empty paragraph.
                    val markerStyle = listMarkerSpanStyle(richParagraph, headingSpanStyle)
                    if (richParagraph.type.startText.isNotEmpty())
                        withEffect(markerStyle) { append(richParagraph.type.startText) }

                    val richParagraphStartTextLength = richParagraph.type.startText.length
                    richParagraph.type.startRichSpan.textRange =
                        TextRange(index, index + richParagraphStartTextLength)
                    index += richParagraphStartTextLength
                    withEffect(renderedBaseSpanStyle(richParagraph, headingSpanStyle)) {
                        index = append(
                            state = this@RichTextState,
                            richSpanList = richParagraph.children,
                            startIndex = index,
                            onStyledRichSpan = {
                                newStyledRichSpanList.add(it)
                            },
                        )

                        if (!singleParagraphMode) {
                            if (i != richParagraphList.lastIndex) {
                                append(' ')
                                index++
                            }
                        }
                    }
                }
            }
        }

        inlineContentMap.keys.forEach { key ->
            if (key !in usedInlineContentMapKeys) {
                inlineContentMap.remove(key)
            }
        }

        val textLength = annotatedString.text.length
        val selection =
            if (newSelection != null)
                TextRange(
                    newSelection.start.coerceIn(0, textLength),
                    newSelection.end.coerceIn(0, textLength),
                )
            else
                TextRange(
                    (beforeSelectionMin + (textLength - beforeTextLength))
                        .coerceIn(0, textLength)
                )

        styledRichSpanList.clear()
        setTextFieldStateFromValue(text = annotatedString.text, selection = selection)
        styledRichSpanList.addAll(newStyledRichSpanList)
        updateRenderedBlocks()

        // Clear un-applied styles
        toAddSpanStyle = SpanStyle()
        toRemoveSpanStyle = SpanStyle()
        toAddRichSpanStyle = RichSpanStyle.Default
        toRemoveRichSpanStyleKClass = RichSpanStyle.Default::class

        // Update current span style
        updateCurrentSpanStyle()

        // Update current paragraph style
        updateCurrentParagraphStyle()

        // This load already ran the side effects for the selection it just wrote into the
        // buffer, so the selection handler must not dedupe a later caret move against a marker
        // that still holds its initial value.
        lastHandledSelection = textFieldValue.selection

        // Check paragraphs type
        checkParagraphsType()
    }

    private fun checkParagraphsType() {
        tempTextFieldValue = textFieldValue

        // Todo: It's not the best way to set start text span style, try to set it from parser
        var orderedListStartTextSpanStyle = SpanStyle()

        val quoteCounters = QuoteCounters()
        val levelNumberMap = quoteCounters.counters

        richParagraphList.fastForEachIndexed { index, richParagraph ->
            val type = richParagraph.type

            quoteCounters.crossEdge(richParagraphList, index)
            quoteCounters.endLists(richParagraph)

            if (type is OrderedList) {
                // The first item starts at its startFrom (from <ol start="N">, default 1);
                // a later item counts up unless it restarts (<li value="N">).
                val previousNumber = levelNumberMap[type.level]
                val restartNumber = previousNumber?.let(type::restartNumberAfter)
                val orderedListNumber = restartNumber ?: previousNumber?.plus(1) ?: type.startFrom

                levelNumberMap[type.level] = orderedListNumber

                if (orderedListNumber == 1)
                    orderedListStartTextSpanStyle =
                        richParagraph.getFirstNonEmptyChild()?.spanStyle ?: SpanStyle()

                // Preserve the start and restart numbers so they survive re-runs
                val preservedStartFrom = if (previousNumber == null) type.startFrom else restartNumber ?: 1

                tempTextFieldValue = updateParagraphType(
                    paragraph = richParagraph,
                    newType = OrderedList(
                        number = orderedListNumber,
                        config = config,
                        startTextWidth = type.startTextWidth,
                        initialLevel = type.level,
                        startFrom = preservedStartFrom,
                        styleTypeOverride = type.styleTypeOverride,
                        checked = type.checked,
                    ),
                    textFieldValue = tempTextFieldValue,
                )

                type.number = orderedListNumber
            } else {
                orderedListStartTextSpanStyle = SpanStyle()
            }
        }

        updateTextFieldValue()
    }

    /**
     * Extracts a new [RichTextState] containing only the content within the given [range].
     * This method directly copies and trims paragraphs without going through the editing
     * pipeline, preserving paragraph types (lists, etc.) and avoiding side effects like
     * list-exit behavior that [removeTextRange] would trigger.
     *
     * @param range The [TextRange] to extract.
     * @return A new [RichTextState] with only the content in the range.
     */
    internal fun extractRangeState(
        range: TextRange,
        isForDocument: Boolean = false,
    ): RichTextState {
        val textLength = annotatedString.text.length
        val rangeStart = range.min.coerceIn(0, textLength)
        val rangeEnd = range.max.coerceIn(0, textLength)

        if (rangeStart >= rangeEnd) {
            return RichTextState(listOf(RichParagraph()))
                .also { it.spanStyleRegistry.copyFrom(spanStyleRegistry) }
        }

        val resultParagraphs = mutableListOf<RichParagraph>()

        richParagraphList.fastForEachIndexed { i, paragraph ->
            val startTextLen = paragraph.type.startText.length
            val paragraphStart = paragraph.type.startRichSpan.textRange.min
            val contentStart = paragraphStart + startTextLen

            // Compute paragraph content end from children
            val contentEnd = paragraph.children.lastOrNull()?.fullTextRange?.max ?: contentStart

            // Each paragraph (except the last) has a trailing separator character
            val hasSeparator = i < richParagraphList.lastIndex
            val paragraphEndWithSep = contentEnd + if (hasSeparator) 1 else 0

            // Skip paragraphs that are entirely outside the range (including separator)
            // An unknown block without text is an empty line, which a document has when the range reaches the end of the text.
            val isUnknownBlock = contentStart == contentEnd && paragraph.unknownBlock != null && contentStart >= rangeStart
            val isLastUnknownBlock = isForDocument && isUnknownBlock && contentStart == rangeEnd && rangeEnd == textLength
            if (!isLastUnknownBlock && (paragraphEndWithSep <= rangeStart || contentStart >= rangeEnd)) {
                return@fastForEachIndexed
            }

            // If only the trailing separator is in range (content itself is before range),
            // include an empty paragraph to represent the line break
            if (!isUnknownBlock && rangeStart in contentEnd..<paragraphEndWithSep) {
                resultParagraphs.add(RichParagraph(quote = paragraph.quote, listDepth = paragraph.listDepth))
                return@fastForEachIndexed
            }

            // This paragraph has content within the range, copy and trim
            val newParagraph = paragraph.copy()
            // A block without text is in front of the text on its line.
            if (rangeStart > contentStart && newParagraph.unknownBlock?.isWithoutText == true) newParagraph.unknownBlock = null

            // Document snapshots pin the visible number as the copy's start value, since
            // the extracted state renumbers first-at-level items from startFrom. Clipboard
            // copies keep the default and deliberately restart at 1.
            if (isForDocument) {
                (paragraph.type as? OrderedList)?.let { orderedList ->
                    newParagraph.type = orderedList.copy(startFrom = orderedList.number)
                }
            }

            // Trim children spans to only include text within [rangeStart, rangeEnd)
            trimSpanList(newParagraph.children, rangeStart, rangeEnd)
            newParagraph.removeEmptyChildren()

            resultParagraphs.add(newParagraph)
        }

        if (resultParagraphs.isEmpty()) {
            resultParagraphs.add(RichParagraph())
        }

        // The extracted state serializes through its own registry (e.g. toHtml(range) on
        // every clipboard copy), so it must carry the source state's registrations.
        return RichTextState(resultParagraphs)
            .also { it.spanStyleRegistry.copyFrom(spanStyleRegistry) }
    }

    /**
     * Recursively trims a list of [RichSpan]s so that only text within
     * [rangeStart, rangeEnd) (in terms of the original annotated string positions) is kept.
     * Spans completely outside the range are emptied; partially overlapping spans are substring-trimmed.
     */
    @OptIn(ExperimentalRichTextApi::class)
    private fun trimSpanList(
        spans: MutableList<RichSpan>,
        rangeStart: Int,
        rangeEnd: Int,
    ) {
        val toRemove = mutableListOf<Int>()

        spans.fastForEachIndexed { i, span ->
            val spanTextStart = span.textRange.min
            val spanTextEnd = span.textRange.max

            // Trim this span's own text
            if (spanTextEnd <= rangeStart || spanTextStart >= rangeEnd) {
                // Completely outside, clear text
                span.text = ""
            } else if (spanTextStart < rangeStart || spanTextEnd > rangeEnd) {
                // Partially overlapping, trim
                val trimStart = (rangeStart - spanTextStart).coerceAtLeast(0)
                val trimEnd = (rangeEnd - spanTextStart).coerceAtMost(span.text.length)
                span.text = span.text.substring(trimStart, trimEnd)
            }
            // else: fully inside, keep as-is

            // Recursively trim children
            trimSpanList(span.children, rangeStart, rangeEnd)

            // Mark empty spans for removal (atomic spans like Image/Token keep their placeholder)
            if (span.text.isEmpty() && span.children.isEmpty() && !span.richSpanStyle.isAtomic) {
                toRemove.add(i)
            }
        }

        toRemove.fastForEachReversed { i ->
            spans.removeAt(i)
        }
    }

    /**
     * Returns the [RichTextState] as a text string.
     *
     * @return The text string.
     */
    public fun toText(): String =
        toText(richParagraphList = richParagraphList.withSeparatedDividers())

    /**
     * Returns a specific range of the [RichTextState] as a text string.
     *
     * @param range The [TextRange] to convert to text.
     * @return The text string for the specified range.
     */
    public fun toText(range: TextRange): String {
        val state = extractRangeState(range)
        return state.toText()
    }

    /**
     * Decodes the [RichTextState] to a html string.
     *
     * @return The html string.
     */
    public fun toHtml(): String {
        return RichTextStateHtmlParser.decode(this)
    }

    /**
     * Decodes a specific range of the [RichTextState] to a html string.
     *
     * @param range The [TextRange] to convert to HTML.
     * @return The html string for the specified range.
     */
    public fun toHtml(range: TextRange): String {
        val state = extractRangeState(range)
        return RichTextStateHtmlParser.decode(state)
    }

    /**
     * Decodes the [RichTextState] to a markdown string.
     *
     * Text that Markdown would read as formatting is escaped: `**a**` typed as text is written as
     * `\*\*a\*\*`. When the content is only typed Markdown, pass its [toText] to [setMarkdown] to turn it
     * into formatting. That replaces the content. Turn off [RichTextConfig.listTypingShortcutsEnabled]
     * there, because [toText] writes the items of an unordered list with `•`.
     *
     * @return The markdown string.
     */
    public fun toMarkdown(): String {
        return RichTextStateMarkdownParser.decode(this)
    }

    /**
     * Decodes a specific range of the [RichTextState] to a markdown string. Text that Markdown would
     * read as formatting is escaped, see [toMarkdown].
     *
     * @param range The [TextRange] to convert to markdown.
     * @return The markdown string for the specified range.
     */
    public fun toMarkdown(range: TextRange): String {
        val state = extractRangeState(range)
        return RichTextStateMarkdownParser.decode(state)
    }

    /**
     * Returns an immutable, structural snapshot of the editor content.
     *
     * Two states with the same visible content and styling return equal documents, which makes
     * this the right value for test assertions and change detection. A block of an unknown type is only equal to one
     * with the same content, also when that is not shown. Like [toHtml], this is a
     * plain conversion; to observe content changes, observe [annotatedString] and convert:
     * `snapshotFlow { state.annotatedString }.map { state.toRichTextDocument() }`. That does not emit for a load that
     * only changes what is not shown of an unknown block.
     */
    @ExperimentalRichTextApi
    public fun toRichTextDocument(): RichTextDocument {
        return RichTextDocumentEncoder.encode(this)
    }

    /**
     * Returns a [RichTextDocument] containing only the content inside [range].
     *
     * @param range The [TextRange] to snapshot.
     */
    @ExperimentalRichTextApi
    public fun toRichTextDocument(range: TextRange): RichTextDocument {
        return RichTextDocumentEncoder.encode(
            extractRangeState(range, isForDocument = true),
        )
    }

    /**
     * Replaces the editor content with [document]. Undo history is cleared, matching [setHtml].
     *
     * A table and a formula are shown as their source, and an unknown block as a paragraph with its text.
     * [toRichTextDocument] gives an unknown block back as long as its text and formatting did not change. Unknown marks
     * are not kept.
     *
     * @param document The [RichTextDocument] to load.
     * @param selection The selection to apply after the load, coerced into the new text bounds.
     * When null, the selection moves to the end.
     */
    @ExperimentalRichTextApi
    public fun setRichTextDocument(
        document: RichTextDocument,
        selection: TextRange? = null,
    ): RichTextState {
        history.onProgrammaticReplace()
        // The rebuild coerces the selection into the new text bounds, so MAX_VALUE lands
        // the caret at the end of the loaded content.
        updateRichParagraphList(
            RichTextDocumentDecoder.decode(document.restrictedTo(config.features)),
            newSelection = selection ?: TextRange(Int.MAX_VALUE),
        )
        return this
    }

    /**
     * Replaces the editor content with [annotatedString]. Undo history is cleared and the
     * selection moves to the end, matching [setText].
     *
     * A line break (`\n`, `\r\n` or `\r`) starts a new paragraph, as in [setText]. A
     * `ParagraphStyle` range also starts and ends a paragraph, as it does when Compose lays the
     * string out. The string is read as follows:
     * - `SpanStyle` ranges become span styles. Where ranges overlap, a later range wins over an
     *   earlier one property by property, and text decorations combine.
     * - `ParagraphStyle` ranges become the paragraph style of the paragraphs they cover.
     * - A `Bullet` (`withBulletList`, `addBullet`) makes the paragraph that starts where its
     *   range starts an unordered list item, the paragraph Compose draws the bullet on.
     *   Consecutive items nest by their text indent: an item indented further than the one
     *   before it is one level deeper, so nested `withBulletList` calls become nested levels,
     *   and an item without a text indent is at the first level. The indent itself and the
     *   bullet's shape, size and brush are dropped: the item is indented and its marker drawn
     *   from [RichTextConfig], like every list item. A bullet that does not start a paragraph
     *   is dropped.
     * - `LinkAnnotation.Url` and the deprecated `UrlAnnotation` become links. A link's
     *   `TextLinkStyles` are dropped: links are drawn with [RichTextConfig.linkColor] and
     *   [RichTextConfig.linkTextDecoration].
     * - `LinkAnnotation.Clickable` (it has no URL), string annotations (inline content
     *   included), `TtsAnnotation` and any other annotation are dropped. Their text is kept.
     *
     * Formatting outside [RichTextConfig.features] is removed and its text kept: without
     * [RichTextFeature.UnorderedList] a bulleted paragraph loads as a plain paragraph.
     *
     * This is not the inverse of [RichTextState.annotatedString]: that one is the rendered
     * text, where paragraphs are joined by a space, list markers are characters and links,
     * code spans and headings are plain styling.
     *
     * @param annotatedString The [AnnotatedString] to load.
     */
    @ExperimentalRichTextApi
    public fun setAnnotatedString(annotatedString: AnnotatedString): RichTextState {
        history.onProgrammaticReplace()
        updateRichParagraphList(
            admit(annotatedString.toRichParagraphs()),
            newSelection = TextRange(Int.MAX_VALUE),
        )
        return this
    }

    /**
     * Re-resolves all span styles from the current tree without changing the content, the
     * selection, the IME composition, staged style toggles, or the undo history. Call this
     * after an external resource a custom [RichSpanStyle] depends on (for example an
     * async-loaded font) becomes available, since style lambdas are otherwise only
     * re-evaluated on content changes.
     */
    @ExperimentalRichTextApi
    public fun invalidateStyles() {
        val currentTextFieldValue = textFieldValue
        keepingStagedStyles {
            updateRichParagraphList(
                newSelection = currentTextFieldValue.selection,
                newComposition = currentTextFieldValue.composition,
                keepsWordBesideDivider = true,
            )
        }
    }

    /**
     * A rebuild resets staged (collapsed-selection) style toggles; one that is no edit of the
     * user must not swallow them, so capture and restore around it.
     */
    private inline fun keepingStagedStyles(rebuild: () -> Unit) {
        val pendingAddSpanStyle = toAddSpanStyle
        val pendingRemoveSpanStyle = toRemoveSpanStyle
        val pendingAddRichSpanStyle = toAddRichSpanStyle
        val pendingRemoveRichSpanStyleKClass = toRemoveRichSpanStyleKClass

        rebuild()

        toAddSpanStyle = pendingAddSpanStyle
        toRemoveSpanStyle = pendingRemoveSpanStyle
        toAddRichSpanStyle = pendingAddRichSpanStyle
        toRemoveRichSpanStyleKClass = pendingRemoveRichSpanStyleKClass
        updateCurrentSpanStyle()
    }

    /**
     * Clears the [RichTextState] and sets the [TextFieldValue] to an empty value.
     */
    public fun clear() {
        suggestedEdit?.accept()
        richParagraphList.clear()
        richParagraphList.add(RichParagraph())
        updateTextFieldValue(TextFieldValue())
    }

    /** With the paragraphs that [toHtml] writes, where an edited formula or table can have other lines than here. */
    private fun savedUnknownBlocks(): List<String> =
        if (richParagraphList.none { it.unknownBlock != null }) emptyList()
        else richParagraphList.withReadSources().saveUnknownBlocks()

    /** The user has not accepted the suggested text, and it could be half of one. Undo is not saved, so save the original. */
    private fun withoutSuggestedEdit(): RichTextState {
        val before = suggestedEdit?.before ?: return this
        return copy().also {
            it.spanStyleRegistry.copyFrom(spanStyleRegistry)
            it.restoreSnapshot(before)
        }
    }

    public companion object {
        public val Saver: Saver<RichTextState, *> = saverFor { RichTextState() }

        /** Restores the saved content into the state that [newState] gives, which keeps its settings. */
        internal fun saverFor(newState: () -> RichTextState): Saver<RichTextState, Any> = listSaver(
            save = {
                val saved = it.withoutSuggestedEdit()
                val selection = saved.richParagraphList.withSeparatedDividers(saved.selection)
                listOf(
                    saved.toHtml(),
                    selection.start.toString(),
                    selection.end.toString(),
                    it.history.limit.toString(),
                ) + saved.savedUnknownBlocks()
            },
            restore = {
                val html = it[0]
                val selectionStart = it[1].toInt()
                val selectionEnd = it[2].toInt()
                val selection = TextRange(selectionStart, selectionEnd)
                val richTextState = newState()
                // The saved content was let in before. Loading filters by the features, and must not take any of it away.
                val features = richTextState.config.features
                richTextState.config.features = RichTextFeature.All
                // Missing in what an older version of the library saved.
                it.getOrNull(3)?.let { limit -> richTextState.history.limit = limit.toInt() }
                richTextState.setHtml(html)
                if (richTextState.richParagraphList.restoreUnknownBlocks(it.drop(4))) richTextState.updateRichParagraphList()
                richTextState.updateTextFieldValue(
                    richTextState.textFieldValue.copy(
                        selection = selection
                    )
                )
                richTextState.config.features = features
                richTextState
            }
        )
    }
}
