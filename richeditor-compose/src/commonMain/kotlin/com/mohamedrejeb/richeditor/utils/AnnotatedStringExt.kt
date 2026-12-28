package com.mohamedrejeb.richeditor.utils

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.DividerSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.headingTextStyleFor
import kotlin.math.max
import kotlin.math.min

/** `withStyle` for a [style] that can be without any effect. Each range makes every layout of the text slower. */
internal inline fun AnnotatedString.Builder.withEffect(style: SpanStyle, block: AnnotatedString.Builder.() -> Unit) {
    if (style == NoStyle) block() else withStyle(style) { block() }
}

/**
 * [withEffect] for the style of [richSpan]. A style of an app can only draw, and its range stays also without a span style:
 * apps look at the annotated string to notice an edit.
 */
private inline fun AnnotatedString.Builder.withSpanEffect(
    state: RichTextState,
    richSpan: RichSpan,
    block: AnnotatedString.Builder.() -> Unit,
) {
    val style = effectiveSpanStyle(state, richSpan)
    if (style == NoStyle && richSpan.richSpanStyle is RichSpanStyle.Default) block() else withStyle(style) { block() }
}

internal val NoStyle: SpanStyle = SpanStyle()

/**
 * Used in [RichTextState.updateAnnotatedString]
*/
internal fun AnnotatedString.Builder.append(
    state: RichTextState,
    richSpanList: MutableList<RichSpan>,
    startIndex: Int,
    text: String,
    selection: TextRange,
    onStyledRichSpan: (RichSpan) -> Unit,
): Int {
    return appendRichSpan(
        state = state,
        richSpanList = richSpanList,
        startIndex = startIndex,
        text = text,
        selection = selection,
        onStyledRichSpan = onStyledRichSpan,
    )
}

/**
 * Used in [RichTextState.updateAnnotatedString]
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun AnnotatedString.Builder.appendRichSpan(
    state: RichTextState,
    parent: RichSpan? = null,
    richSpanList: MutableList<RichSpan>,
    startIndex: Int,
    text: String,
    selection: TextRange,
    onStyledRichSpan: (RichSpan) -> Unit,
): Int {
    var index = startIndex
    var previousRichSpan = parent
    val toRemoveRichSpanIndices = mutableListOf<Int>()

    richSpanList.fastForEachIndexed { i, richSpan ->
        index = append(
            state = state,
            richSpan = richSpan,
            startIndex = index,
            text = text,
            selection = selection,
            onStyledRichSpan = onStyledRichSpan,
        )

        if (
            previousRichSpan != null &&
            !richSpan.richSpanStyle.isAtomic &&
            previousRichSpan.spanStyle == richSpan.spanStyle &&
            previousRichSpan.richSpanStyle == richSpan.richSpanStyle &&
            previousRichSpan.children.isEmpty() &&
            richSpan.children.isEmpty()
        ) {
            previousRichSpan.text += richSpan.text
            previousRichSpan.textRange = TextRange(previousRichSpan.textRange.min, richSpan.textRange.max)
            toRemoveRichSpanIndices.add(i)
        } else {
            previousRichSpan = richSpan
        }
    }

    toRemoveRichSpanIndices.reversed().forEach { i ->
        richSpanList.removeAt(i)
    }

    if (
        parent != null &&
        parent.text.isEmpty() &&
        richSpanList.size == 1 &&
        (parent.richSpanStyle is RichSpanStyle.Default || richSpanList.first().richSpanStyle is RichSpanStyle.Default)
    ) {
        val firstChild = richSpanList.first()

        val richSpanStyle =
            if (firstChild.richSpanStyle !is RichSpanStyle.Default)
                firstChild.richSpanStyle
            else
                parent.richSpanStyle

        parent.spanStyle = parent.spanStyle.customMerge(firstChild.spanStyle)
        parent.richSpanStyle = richSpanStyle
        parent.text = firstChild.text
        parent.textRange = firstChild.textRange
        parent.children.clear()
        parent.children.addAll(firstChild.children)
        // The collapsed child is detached; its descendants now belong to parent.
        // Paragraph splitting walks these back-pointers when moving siblings.
        parent.children.fastForEach { it.parent = parent }
    }

    return index
}


/**
 * Used in [RichTextState.updateAnnotatedString]
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun AnnotatedString.Builder.append(
    state: RichTextState,
    richSpan: RichSpan,
    startIndex: Int,
    text: String,
    selection: TextRange,
    onStyledRichSpan: (RichSpan) -> Unit,
): Int {
    var index = startIndex

    withSpanEffect(state, richSpan) {
        if (richSpan.richSpanStyle is RichSpanStyle.Image) {
            // Image owns a single placeholder char in the raw text;
            // appendCustomContent (via appendInlineContent) emits that
            // char plus the inline-content annotation. Skip the normal
            // append path so the placeholder isn't duplicated. See #466.
            richSpan.textRange = TextRange(index, index + richSpan.text.length)

            with(richSpan.richSpanStyle) {
                appendCustomContent(richTextState = state)
            }

            onStyledRichSpan(richSpan)

            index += richSpan.text.length
            return@withSpanEffect
        }

        val newText = text.substring(index, index + richSpan.text.length)

        richSpan.text = newText
        richSpan.textRange = TextRange(index, index + richSpan.text.length)

        // Ignore setting the background color for the selected text to avoid the selection being hidden
        if (
            !selection.collapsed &&
            selection.min < index + richSpan.text.length &&
            selection.max > index
        ) {
            val beforeSelection =
                if (selection.min > index)
                    richSpan.text.substring(0, selection.min - index)
                else
                    ""

            val selectedText =
                richSpan.text.substring(
                    max(0, selection.min - index),
                    min(selection.max - index, richSpan.text.length)
                )

            val afterSelection =
                if (selection.max - index < richSpan.text.length)
                    richSpan.text.substring(selection.max - index)
                else
                    ""

            append(beforeSelection)
            withStyle(SpanStyle(background = Color.Transparent)) {
                append(selectedText)
            }
            append(afterSelection)
        } else {
            append(newText)
        }

        with(richSpan.richSpanStyle) {
            appendCustomContent(
                richTextState = state
            )
        }

        if (richSpan.richSpanStyle !is RichSpanStyle.Default) {
            onStyledRichSpan(richSpan)
        }

        index += richSpan.text.length

        index = appendRichSpan(
            state = state,
            parent = richSpan,
            richSpanList = richSpan.children,
            startIndex = index,
            text = text,
            selection = selection,
            onStyledRichSpan = onStyledRichSpan,
        )
    }
    return index
}

/**
 * Used in [RichTextState.updateRichParagraphList]
 */
internal fun AnnotatedString.Builder.append(
    state: RichTextState,
    richSpanList: List<RichSpan>,
    startIndex: Int,
    onStyledRichSpan: (RichSpan) -> Unit,
): Int {
    var index = startIndex
    richSpanList.fastForEach { richSpan ->
        index = append(
            state = state,
            richSpan = richSpan,
            startIndex = index,
            onStyledRichSpan = onStyledRichSpan,
        )
    }
    return index
}

/**
 * Used in [RichTextState.updateRichParagraphList]
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun AnnotatedString.Builder.append(
    state: RichTextState,
    richSpan: RichSpan,
    startIndex: Int,
    onStyledRichSpan: (RichSpan) -> Unit,
): Int {
    var index = startIndex

    withSpanEffect(state, richSpan) {
        richSpan.textRange = TextRange(index, index + richSpan.text.length)

        // Image owns a single placeholder char in the raw text;
        // appendCustomContent (via appendInlineContent) emits that
        // char plus the inline-content annotation. Skip append(text)
        // for images so the placeholder isn't duplicated. See #466.
        if (richSpan.richSpanStyle !is RichSpanStyle.Image) {
            append(richSpan.text)
        }

        with(richSpan.richSpanStyle) {
            appendCustomContent(
                richTextState = state,
            )
        }

        if (richSpan.richSpanStyle !is RichSpanStyle.Default) {
            onStyledRichSpan(richSpan)
        }

        index += richSpan.text.length
        richSpan.children.fastForEach { richSpan ->
            index = append(
                state = state,
                richSpan = richSpan,
                startIndex = index,
                onStyledRichSpan = onStyledRichSpan,
            )
        }
    }
    return index
}

/**
 * Resolve a span's render-time [SpanStyle], preferring the registered [Trigger]'s style
 * for [RichSpanStyle.Token] spans when the trigger is known. Falls back to the style
 * encoded on the [RichSpanStyle] itself (which, for Token, is a neutral default).
 */

/**
 * The style pushed for a span: its own style merged with its [RichSpanStyle]'s, with
 * the textDecoration combined with the inherited one. Builder nesting would let this
 * span's decoration replace the parent's, dropping underline or strikethrough when
 * the two are nested.
 */
@OptIn(ExperimentalRichTextApi::class)
private fun effectiveSpanStyle(state: RichTextState, richSpan: RichSpan): SpanStyle {
    // A color or a background put on the lines around it does not show the text of a divider.
    if (richSpan.richSpanStyle is DividerSpanStyle) return richSpan.richSpanStyle.getSpanStyle(state.config)
    // A restyled heading renders its typography from the config around the whole paragraph,
    // so the level's default kept on the span is dropped here, the same way the HTML
    // encoder drops it to tell the heading's own typography from styles added on top.
    val headingStyle = richSpan.paragraph.headingStyle
    val ownSpanStyle =
        if (state.config.headingTextStyleFor(headingStyle) == null)
            richSpan.spanStyle
        else
            richSpan.spanStyle.diff(headingStyle.defaultSpanStyle)
    val spanStyle = ownSpanStyle.merge(resolveRichSpanStyleStyle(state, richSpan.richSpanStyle))
    val inheritedDecoration = richSpan.parent?.fullSpanStyle?.textDecoration ?: return spanStyle
    val ownDecoration = spanStyle.textDecoration ?: return spanStyle
    if (inheritedDecoration == ownDecoration) return spanStyle
    return spanStyle.copy(
        textDecoration = TextDecoration.combine(listOf(inheritedDecoration, ownDecoration)),
    )
}

@OptIn(ExperimentalRichTextApi::class)
private fun resolveRichSpanStyleStyle(
    state: RichTextState,
    richSpanStyle: RichSpanStyle,
): SpanStyle {
    if (richSpanStyle is RichSpanStyle.Token) {
        val trigger = state.findTrigger(richSpanStyle.triggerId)
        if (trigger != null) return trigger.style(state.config)
    }
    return richSpanStyle.getSpanStyle(state.config)
}