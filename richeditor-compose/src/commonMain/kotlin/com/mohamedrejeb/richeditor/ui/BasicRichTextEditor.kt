package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.Ref
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setSelection
import androidx.compose.ui.semantics.textSelectionRange
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.clipboard.ClipboardEventEffect
import com.mohamedrejeb.richeditor.clipboard.createRichTextClipboardManager
import com.mohamedrejeb.richeditor.model.LayoutWindow
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.applyChangeList
import com.mohamedrejeb.richeditor.model.correctPressCaret
import com.mohamedrejeb.richeditor.model.correctTripleClickSelection
import com.mohamedrejeb.richeditor.model.holdCaretHandleOnParagraphEnd
import com.mohamedrejeb.richeditor.model.keepDragStart
import com.mohamedrejeb.richeditor.model.LayoutEnvironment
import com.mohamedrejeb.richeditor.model.ParagraphHeights
import com.mohamedrejeb.richeditor.model.TextLayoutSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import com.mohamedrejeb.richeditor.model.reconcileBufferWithModel
import kotlin.math.abs

/**
 * Basic composable that enables users to edit rich text via hardware or software keyboard, but provides no decorations like hint or placeholder.
 * Whenever the user edits the texe.
 *
 * BasicRichTextEditor is a wrapper around [BasicTextField] and it accepts all the parameters that [BasicTextField] accepts.
 *
 * This composable provides basic rich text editing functionality, however does not include any
 * decorations such as borders, hints/placeholder. A design system based implementation such as
 * Material Design Filled text field is typically what is needed to cover most of the needs. This
 * composable is designed to be used when a custom implementation for different design system is
 * needed.
 *
 * @param state [RichTextState] that holds the state of the [BasicRichTextEditor].
 * @param modifier optional [Modifier] for this text field.
 * @param enabled controls the enabled state of the [BasicRichTextEditor]. When `false`, the text
 * field will be neither editable nor focusable, the input of the text field will not be selectable
 * @param readOnly controls the editable state of the [BasicRichTextEditor]. When `true`, the text
 * field can not be modified, however, a user can focus it and copy text from it. Read-only text
 * fields are usually used to display pre-filled forms that user can not edit. Only user input is
 * blocked: calls on the [RichTextState] (styles, undo, redo, content) still apply, so an app
 * disables its own toolbar for a read-only editor
 * @param textStyle Style configuration that applies at character level such as color, font etc.
 * @param keyboardOptions software keyboard options that contains configuration such as
 * [KeyboardType] and [ImeAction].
 * @param keyboardActions when the input service emits an IME action, the corresponding callback
 * is called. Note that this IME action may be different from what you specified in
 * [KeyboardOptions.imeAction].
 * @param singleLine when set to true, this text field becomes a single horizontally scrolling
 * text field instead of wrapping onto multiple lines. The keyboard will be informed to not show
 * the return key as the [ImeAction]. [maxLines] and [minLines] are ignored as both are
 * automatically set to 1.
 * @param maxLines the maximum height in terms of maximum number of visible lines. It is required
 * that 1 <= [minLines] <= [maxLines]. This parameter is ignored when [singleLine] is true.
 * @param minLines the minimum height in terms of minimum number of visible lines. It is required
 * that 1 <= [minLines] <= [maxLines]. This parameter is ignored when [singleLine] is true.
 * @param maxLength the maximum length of the text field. If the text is longer than this value,
 * it will be ignored. The default value of this parameter is [Int.MAX_VALUE].
 * @param onTextLayout Callback that is executed when a new text layout is calculated. A
 * [TextLayoutResult] object that callback provides contains paragraph information, size of the
 * text, baselines and other details. The callback can be used to add additional decoration or
 * functionality to the text. For example, to draw a cursor or selection around the text.
 * @param interactionSource the [MutableInteractionSource] representing the stream of
 * [Interaction]s for this TextField. You can create and pass in your own remembered
 * [MutableInteractionSource] if you want to observe [Interaction]s and customize the
 * appearance / behavior of this TextField in different [Interaction]s.
 * @param cursorBrush [Brush] to paint cursor with. If [SolidColor] with [Color.Unspecified]
 * provided, there will be no cursor drawn
 * @param decorationBox Composable lambda that allows to add decorations around text field, such
 * as icon, placeholder, helper messages or similar, and automatically increase the hit target area
 * of the text field. To allow you to control the placement of the inner text field relative to your
 * decorations, the text field implementation will pass in a framework-controlled composable
 * parameter "innerTextField" to the decorationBox lambda you provide. You must call
 * innerTextField exactly once.
 *
 */
@Composable
public fun BasicRichTextEditor(
    state: RichTextState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle.Default,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    maxLength: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    cursorBrush: Brush = SolidColor(Color.Black),
    undoBehavior: UndoBehavior = UndoBehavior.Enabled,
    decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit =
        @Composable { innerTextField -> innerTextField() }
) {
    BasicRichTextEditor(
        state = state,
        modifier = modifier,
        enabled = enabled,
        readOnly = readOnly,
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        maxLength = maxLength,
        onTextLayout = onTextLayout,
        interactionSource = interactionSource,
        cursorBrush = cursorBrush,
        undoBehavior = undoBehavior,
        decorationBox = decorationBox,
        contentPadding = PaddingValues()
    )
}

/**
 * Basic composable that enables users to edit rich text via hardware or software keyboard, but provides no decorations like hint or placeholder.
 * Whenever the user edits the texe.
 *
 * BasicRichTextEditor is a wrapper around [BasicTextField] and it accepts all the parameters that [BasicTextField] accepts.
 *
 * This composable provides basic rich text editing functionality, however does not include any
 * decorations such as borders, hints/placeholder. A design system based implementation such as
 * Material Design Filled text field is typically what is needed to cover most of the needs. This
 * composable is designed to be used when a custom implementation for different design system is
 * needed.
 *
 * @param state [RichTextState] that holds the state of the [BasicRichTextEditor].
 * @param modifier optional [Modifier] for this text field.
 * @param enabled controls the enabled state of the [BasicRichTextEditor]. When `false`, the text
 * field will be neither editable nor focusable, the input of the text field will not be selectable
 * @param readOnly controls the editable state of the [BasicRichTextEditor]. When `true`, the text
 * field can not be modified, however, a user can focus it and copy text from it. Read-only text
 * fields are usually used to display pre-filled forms that user can not edit. Only user input is
 * blocked: calls on the [RichTextState] (styles, undo, redo, content) still apply, so an app
 * disables its own toolbar for a read-only editor
 * @param textStyle Style configuration that applies at character level such as color, font etc.
 * @param keyboardOptions software keyboard options that contains configuration such as
 * [KeyboardType] and [ImeAction].
 * @param keyboardActions when the input service emits an IME action, the corresponding callback
 * is called. Note that this IME action may be different from what you specified in
 * [KeyboardOptions.imeAction].
 * @param singleLine when set to true, this text field becomes a single horizontally scrolling
 * text field instead of wrapping onto multiple lines. The keyboard will be informed to not show
 * the return key as the [ImeAction]. [maxLines] and [minLines] are ignored as both are
 * automatically set to 1.
 * @param maxLines the maximum height in terms of maximum number of visible lines. It is required
 * that 1 <= [minLines] <= [maxLines]. This parameter is ignored when [singleLine] is true.
 * @param minLines the minimum height in terms of minimum number of visible lines. It is required
 * that 1 <= [minLines] <= [maxLines]. This parameter is ignored when [singleLine] is true.
 * @param maxLength the maximum length of the text field. If the text is longer than this value,
 * it will be ignored. The default value of this parameter is [Int.MAX_VALUE].
 * @param onTextLayout Callback that is executed when a new text layout is calculated. A
 * [TextLayoutResult] object that callback provides contains paragraph information, size of the
 * text, baselines and other details. The callback can be used to add additional decoration or
 * functionality to the text. For example, to draw a cursor or selection around the text.
 * @param interactionSource the [MutableInteractionSource] representing the stream of
 * [Interaction]s for this TextField. You can create and pass in your own remembered
 * [MutableInteractionSource] if you want to observe [Interaction]s and customize the
 * appearance / behavior of this TextField in different [Interaction]s.
 * @param cursorBrush [Brush] to paint cursor with. If [SolidColor] with [Color.Unspecified]
 * provided, there will be no cursor drawn
 * @param decorationBox Composable lambda that allows to add decorations around text field, such
 * as icon, placeholder, helper messages or similar, and automatically increase the hit target area
 * of the text field. To allow you to control the placement of the inner text field relative to your
 * decorations, the text field implementation will pass in a framework-controlled composable
 * parameter "innerTextField" to the decorationBox lambda you provide. You must call
 * innerTextField exactly once.
 *
 */
@Composable
public fun BasicRichTextEditor(
    state: RichTextState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = TextStyle.Default,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    singleParagraph: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    maxLength: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    cursorBrush: Brush = SolidColor(Color.Black),
    undoBehavior: UndoBehavior = UndoBehavior.Enabled,
    decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit =
        @Composable { innerTextField -> innerTextField() },
    contentPadding: PaddingValues
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val clipboard = LocalClipboard.current
    val richClipboardManager = remember(state, clipboard) {
        createRichTextClipboardManager(
            richTextState = state,
            clipboard = clipboard
        )
    }

    ClipboardEventEffect(richTextState = state, readOnly = readOnly)

    val textLayoutSource = rememberTextLayoutSource(state, isEditor = true)

    val window = textLayoutSource.window
    if (window != null) {
        window.emPx = with(density) { textStyle.fontSize.let { if (it.isSp) it else 14.sp }.toPx() }
        MeasureFarParagraphs(state, textLayoutSource, window)
    }

    // rememberRichTextState can restore content before the editor composes, so the buffer
    // starts out empty while the state already holds text. Seed it once per state.
    LaunchedEffect(state) {
        if (state.textFieldState.text.toString() != state.annotatedString.text) {
            state.setTextFieldStateFromValue(
                text = state.annotatedString.text,
                selection = state.selection,
            )
        }
    }

    // textFieldState is canonical for the selection; this keeps the derived state
    // (span style, paragraph style, trigger query, selection mask) in step with the
    // selections BTF2 applies on its own for mouse drags and keyboard navigation.
    LaunchedEffect(state) {
        snapshotFlow { state.textFieldState.selection }
            .collect { newSelection ->
                state.handleSelectionChanged(newSelection, fromGestureObserver = true)
            }
    }

    // A composition can end with no text or caret change, which neither the
    // InputTransformation nor the selection observer sees (#779).
    LaunchedEffect(state) {
        snapshotFlow { state.textFieldState.composition }
            .collect { composition -> state.handleCompositionChanged(composition) }
    }

    // A focus loss consumes the range in the dispatch that set it; one still pending a
    // frame later came from the user collapsing the selection.
    LaunchedEffect(state) {
        snapshotFlow { state.selectionCollapsedToEndFrom }
            .collect { collapsedFrom ->
                if (collapsedFrom == null) return@collect
                withFrameNanos { }
                state.selectionCollapsedToEndFrom = null
            }
    }

    LaunchedEffect(singleParagraph) {
        state.singleParagraphMode = singleParagraph
    }

    DisposableEffect(state, undoBehavior) {
        state.suppressUndoShortcuts = (undoBehavior == UndoBehavior.Disabled)
        onDispose { state.suppressUndoShortcuts = false }
    }

    if (!singleParagraph) {
        LaunchedEffect(interactionSource) {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> state.onSelectionGestureStart()

                    is PressInteraction.Release,
                    is PressInteraction.Cancel -> state.onSelectionGestureEnd()
                }
            }
        }
    }

    val canToggleTasks by rememberUpdatedState(enabled && !readOnly)

    val editorCoordinates = remember { Ref<LayoutCoordinates>() }
    val innerTextFieldCoordinates = remember { Ref<LayoutCoordinates>() }

    // The text field plays this haptic after every caret or selection handle step, which is
    // the only sign of a handle drag the editor gets: the handles live in popups.
    val hapticFeedback = LocalHapticFeedback.current
    val handleAwareHapticFeedback = remember(hapticFeedback, state) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                val undone = hapticFeedbackType == HapticFeedbackType.TextHandleMove &&
                    state.holdCaretHandleOnParagraphEnd()
                if (!undone) hapticFeedback.performHapticFeedback(hapticFeedbackType)
            }
        }
    }

    CompositionLocalProvider(
        LocalClipboard provides richClipboardManager,
        LocalHapticFeedback provides handleAwareHapticFeedback,
    ) {
        // Capture position on the innerTextField (the actual text content composable),
        // not on the outer BasicTextField, so trigger-suggestion popups can anchor
        // precisely at the text content's origin - not at the top of the decorated
        // container (which for OutlinedRichTextEditor is ~16dp higher).
        val positionCapturingDecorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit =
            { innerTextField ->
                decorationBox {
                    Layout(
                        content = { innerTextField() },
                        modifier = Modifier
                            .onPlaced { coords ->
                                innerTextFieldCoordinates.value = coords
                                state.textFieldWindowPosition = coords.positionInWindow()
                            }
                            .then(
                                if (window == null) Modifier
                                else Modifier.onGloballyPositioned { coords ->
                                    val shown = coords.boundsInWindow()
                                    val top = (shown.top - coords.positionInWindow().y).toInt()
                                    window.visible =
                                        if (shown.height <= 0f) null else top until top + shown.height.toInt()
                                }
                            )
                            // Only the inner text field is dimmed. The decoration content
                            // around it already renders in the disabled colors the Material
                            // wrappers compute, and dimming it again compounds the two.
                            .then(
                                if (enabled)
                                    Modifier
                                else
                                    Modifier.alpha(DisabledStateAlpha)
                            )
                    ) { measurables, constraints ->
                        val placeable = measurables.first().measure(constraints)
                        layout(placeable.width, placeable.height) {
                            placeable.place(0, 0)
                        }
                    }
                }
            }

        BasicTextField(
            state = state.textFieldState,
            modifier = modifier
                .onFocusChanged { focusState ->
                    state.onFocusChanged(focusState.isFocused)
                    state.onTextLayoutSourceFocusChanged(textLayoutSource, focusState.isFocused)
                }
                .onPreviewKeyEvent { event ->
                    if (event.isClipboardShortcutKeyDown())
                        state.sawClipboardShortcutKey = true

                    if (readOnly) {
                        // The selection keys still work in a read-only editor, and the state
                        // tells their changes from gestures by the key press.
                        if (event.type == KeyEventType.KeyDown)
                            state.notePhysicalKeyEvent()
                        return@onPreviewKeyEvent false
                    }

                    state.onPreviewKeyEvent(event)
                }
                .then(if (window == null) Modifier else Modifier.wholeTextSemantics(state, enabled))
                .drawRichSpanStyle(
                    richTextState = state,
                    source = textLayoutSource,
                    topPadding = with(density) { contentPadding.calculateTopPadding().toPx() },
                    startPadding = with(density) { contentPadding.calculateStartPadding(layoutDirection).toPx() },
                    endPadding = with(density) { contentPadding.calculateEndPadding(layoutDirection).toPx() },
                    bottomPadding = with(density) { contentPadding.calculateBottomPadding().toPx() },
                )
                .then(
                    if (singleParagraph)
                        Modifier
                    else
                        Modifier
                            .onPlaced { coords -> editorCoordinates.value = coords }
                            // Passive pointer observer feeding the selection corrections,
                            // in the coordinates of the text layout; never consumes events.
                            .pointerInput(state, singleLine, layoutDirection) {
                                awaitPointerEventScope {
                                    // A secondary mouse button opens the context menu.
                                    var isPrimaryPress = false
                                    var extendsSelection = false
                                    var stopsScroll = false
                                    // A parent that scrolls moves the editor along with the finger,
                                    // so only the position on the screen tells a swipe from a tap.
                                    var pressInRoot = Offset.Unspecified
                                    var leftPress = false
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes
                                            .firstOrNull { it.pressed || it.changedToUpIgnoreConsumed() }
                                            ?: continue
                                        textLayoutPositionOf(
                                            position = change.position,
                                            editor = editorCoordinates.value,
                                            innerTextField = innerTextFieldCoordinates.value,
                                            scroll = state.scrollState.asTextLayoutOffset(
                                                horizontal = singleLine,
                                                layoutDirection = layoutDirection,
                                            ),
                                        )?.let(state::onSelectionGesturePointerMove)

                                        val positionInRoot = editorCoordinates.value
                                            ?.takeIf { it.isAttached }
                                            ?.localToRoot(change.position)
                                            ?: Offset.Unspecified
                                        if (change.changedToDown()) {
                                            pressInRoot = positionInRoot
                                            leftPress = false
                                            isPrimaryPress =
                                                change.type != PointerType.Mouse || event.buttons.isPrimaryPressed
                                            extendsSelection = event.keyboardModifiers.isShiftPressed
                                            // A press that stops a moving scroll is not a tap. The scroll
                                            // of a parent has consumed it, the one of the editor still runs.
                                            stopsScroll = change.isConsumed || state.scrollState.isScrollInProgress
                                            state.onSelectionGesturePointerDown(
                                                position = change.position,
                                                uptimeMillis = change.uptimeMillis,
                                                doubleTapTimeoutMillis = viewConfiguration.doubleTapTimeoutMillis,
                                                slop = viewConfiguration.touchSlop,
                                                shiftPressed = event.keyboardModifiers.isShiftPressed,
                                            )
                                        }
                                        if (pressInRoot.isSpecified && positionInRoot.isSpecified &&
                                            (positionInRoot - pressInRoot).getDistance() >= viewConfiguration.touchSlop
                                        )
                                            leftPress = true
                                        if (event.changes.none { it.pressed }) {
                                            // Every caret placement the press causes is made by
                                            // the time its release has been dispatched.
                                            awaitPointerEvent(PointerEventPass.Final)
                                            if (canToggleTasks && isPrimaryPress && !extendsSelection && !stopsScroll && !leftPress) {
                                                state.toggleTaskOnTap(
                                                    releasePosition = change.position,
                                                    uptimeMillis = change.uptimeMillis,
                                                    longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis,
                                                )
                                            }
                                            state.onSelectionGesturePointerUp(releasePosition = change.position)
                                        }
                                    }
                                }
                            }
                            .adjustTextIndicatorOffset(
                                state = state,
                                contentPadding = contentPadding,
                                density = density,
                                layoutDirection = layoutDirection,
                            )
                ),
            enabled = enabled,
            readOnly = readOnly,
            inputTransformation = InputTransformation {
                // Cleared on every user edit, including those the early returns below keep out
                // of the pipeline, so a clipboard write can only see the edit before it.
                state.pendingCutContent = null
                if (state.isApplyingProgrammaticSync) {
                    // Programmatic write to textFieldState; the state already reflects it.
                    // Treating it as user input would corrupt richParagraphList.
                    return@InputTransformation
                }
                // Selection changes pass: a read-only editor can be focused and selected like
                // a read-only BasicTextField, only its text is frozen.
                state.selectionBeforeUserSelectionChange = originalSelection
                @OptIn(ExperimentalFoundationApi::class)
                val textChanged = changes.changeCount > 0
                state.noteUserSelectionChange(originalSelection, selection, textChanged)
                if (readOnly && textChanged) {
                    revertAllChanges()
                    return@InputTransformation
                }
                if (length > maxLength) {
                    revertAllChanges()
                    return@InputTransformation
                }
                state.applyChangeList(this)

                state.reconcileBufferWithModel(this)
                // Stays here rather than inside reconcileBufferWithModel, which returns early
                // when the buffer already matches: the clear must be unconditional, because a
                // stale pending selection would override a later gesture selection.
                state.pendingSelectionDuringSync = null
                state.keepDragStart(this)
                state.correctPressCaret(this)
                state.correctTripleClickSelection(this)
            },
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = keyboardActions.toKeyboardActionHandler(keyboardOptions.imeAction, singleLine),
            lineLimits = computeLineLimits(singleLine, minLines, maxLines),
            onTextLayout = textLayoutCallback@{ resultProvider ->
                val result = resultProvider() ?: return@textLayoutCallback
                window?.widthPx = result.layoutInput.constraints.maxWidth
                window?.environment = with(result.layoutInput) {
                    LayoutEnvironment(constraints.maxWidth, style, this.density, layoutDirection, fontFamilyResolver)
                }
                state.onTextLayout(textLayoutResult = result, density = density, source = textLayoutSource)
                onTextLayout(result)
            },
            interactionSource = interactionSource,
            cursorBrush = cursorBrush,
            outputTransformation = textLayoutSource.outputTransformation,
            decorator = TextFieldDecorator { innerTextField ->
                positionCapturingDecorationBox(innerTextField)
            },
            scrollState = state.scrollState,
        )
    }
}

/**
 * Gives screen readers and other services the text of the document instead of the part that is laid out. One that
 * replaces the text it was given would delete the rest.
 */
private fun Modifier.wholeTextSemantics(state: RichTextState, enabled: Boolean): Modifier = semantics {
    editableText = AnnotatedString(state.textFieldState.text.toString())
    textSelectionRange = state.textFieldState.selection
    // Its offsets are those of the shortened text.
    getTextLayoutResult { false }
    setSelection { start, end, _ ->
        val isValid = enabled && minOf(start, end) >= 0 && maxOf(start, end) <= state.textFieldState.text.length
        if (isValid) state.selection = TextRange(start, end)
        isValid
    }
}

/** Measures what is not laid out, so the text is as high as if it was. */
@Composable
private fun MeasureFarParagraphs(state: RichTextState, source: TextLayoutSource, window: LayoutWindow) {
    LaunchedEffect(state, source, window) {
        val heights = ParagraphHeights(state, source, window)
        var isFirst = true
        snapshotFlow { state.annotatedString to window.environment }.collectLatest { (_, environment) ->
            if (environment == null) return@collectLatest
            // Not between two keys.
            if (!isFirst) delay(200)
            heights.measureAll(environment)
            isFirst = false
        }
    }
    LaunchedEffect(state, window) {
        snapshotFlow { window.hold }.collectLatest { hold ->
            if (hold == null) return@collectLatest
            withFrameNanos { }
            // The text field scrolls to the caret when the height of the text changes. Nobody typed here, so the text
            // goes back to where it was.
            val jump = state.scrollState.value - hold.scroll
            val page = state.scrollState.viewportSize
            if (window.laidOut == hold.laidOut && (!state.scrollState.isScrollInProgress || abs(jump) > page))
                state.scrollState.dispatchRawDelta(-jump.toFloat())
        }
    }
}

/** Ctrl or Cmd with C, X or V, and the Insert and Delete forms (Ctrl+Insert, Shift+Insert, Shift+Delete). */
private fun KeyEvent.isClipboardShortcutKeyDown(): Boolean {
    if (type != KeyEventType.KeyDown) return false
    val command = isCtrlPressed || isMetaPressed
    return when (key) {
        Key.C, Key.X, Key.V -> command
        Key.Insert -> command || isShiftPressed
        Key.Delete -> isShiftPressed
        else -> false
    }
}

private fun computeLineLimits(
    singleLine: Boolean,
    minLines: Int,
    maxLines: Int,
): TextFieldLineLimits =
    when {
        singleLine -> TextFieldLineLimits.SingleLine
        minLines == 1 && maxLines == Int.MAX_VALUE -> TextFieldLineLimits.Default
        else -> TextFieldLineLimits.MultiLine(minHeightInLines = minLines, maxHeightInLines = maxLines)
    }

private fun KeyboardActions.toKeyboardActionHandler(
    imeAction: ImeAction,
    singleLine: Boolean,
): KeyboardActionHandler =
    KeyboardActionHandler { performDefaultAction ->
        val callback = when (imeAction) {
            ImeAction.Done -> onDone
            ImeAction.Go -> onGo
            ImeAction.Next -> onNext
            ImeAction.Previous -> onPrevious
            ImeAction.Search -> onSearch
            ImeAction.Send -> onSend
            // The keyboard shows its Done key for a single line field that names no action.
            ImeAction.Unspecified, ImeAction.Default -> if (singleLine) onDone else null
            else -> null
        }
        val scope = object : KeyboardActionScope {
            override fun defaultKeyboardAction(imeAction: ImeAction) {
                performDefaultAction()
            }
        }
        if (callback != null) callback(scope) else performDefaultAction()
    }

internal expect fun Modifier.adjustTextIndicatorOffset(
    state: RichTextState,
    contentPadding: PaddingValues,
    density: Density,
    layoutDirection: LayoutDirection,
): Modifier

/**
 * Maps a pointer [position] on the editor to the text layout: the decoration places the text
 * somewhere inside the editor, and a scrolled editor shows the part of the layout at [scroll].
 */
private fun textLayoutPositionOf(
    position: Offset,
    editor: LayoutCoordinates?,
    innerTextField: LayoutCoordinates?,
    scroll: Offset,
): Offset? {
    if (editor == null || innerTextField == null) return null
    if (!editor.isAttached || !innerTextField.isAttached) return null

    return innerTextField.localPositionOf(editor, position) + scroll
}

/**
 * The corner of the text layout that is at the corner of the text field. A single line editor
 * scrolls sideways, from the right end of the line when the layout direction is right to left.
 */
private fun ScrollState.asTextLayoutOffset(horizontal: Boolean, layoutDirection: LayoutDirection): Offset =
    when {
        !horizontal -> Offset(x = 0f, y = value.toFloat())
        layoutDirection == LayoutDirection.Ltr -> Offset(x = value.toFloat(), y = 0f)
        else -> Offset(x = (maxValue - value).toFloat(), y = 0f)
    }

/**
 * Alpha of the inner text field when the editor is disabled. Matches the `ContentAlpha.disabled`
 * convention of the Material and Material3 disabled text colors.
 */
internal const val DisabledStateAlpha: Float = 0.38f

public typealias RichTextChangedListener = (RichTextState) -> Unit
