package com.mohamedrejeb.richeditor.ui.material3

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.EditorBlocksStyle
import com.mohamedrejeb.richeditor.ui.LocalEditorBlocksStyle
import com.mohamedrejeb.richeditor.ui.RichTextEditorBlocksScope
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import com.mohamedrejeb.richeditor.ui.UndoBehavior

/**
 * An editor with a [style] of its own. The look in `state.config` has no effect on it, so texts and editors that show
 * the same state can each have another one. See the other overload for the parameters that are not listed here.
 *
 * [RichTextStyle.blockSpacing], [ListStyle.itemSpacing][com.mohamedrejeb.richeditor.ui.ListStyle.itemSpacing],
 * [CodeBlockStyle.contentPadding][com.mohamedrejeb.richeditor.ui.CodeBlockStyle.contentPadding] and
 * [CodeBlockStyle.overflow][com.mohamedrejeb.richeditor.ui.CodeBlockStyle.overflow] have no effect on the text of an editor.
 *
 * @param style the look of links, lists, headings, code, quotes, dividers and embedded blocks,
 * for example [RichTextDefaults.style].
 * @param blocks what the blocks inside the editor look like, an entry for each kind that is not drawn the way the
 * library does, see [RichTextEditorBlocksScope]. When a value it captures changes, every block is composed again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@ExperimentalRichTextApi
@Composable
public fun RichTextEditor(
    state: RichTextState,
    style: RichTextStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions(),
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    maxLength: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    shape: Shape = RichTextEditorDefaults.filledShape,
    colors: RichTextEditorColors = RichTextEditorDefaults.richTextEditorColors(),
    contentPadding: PaddingValues =
        if (label == null) {
            RichTextEditorDefaults.richTextEditorWithoutLabelPadding()
        } else {
            RichTextEditorDefaults.richTextEditorWithLabelPadding()
        },
    undoBehavior: UndoBehavior = UndoBehavior.Enabled,
    blocks: RichTextEditorBlocksScope.() -> Unit = {},
) {
    val outer = LocalEditorBlocksStyle.current
    val blocksStyle = remember(blocks, style, outer) { EditorBlocksStyle(blocks, style, outer.tableEditor, look = style) }
    CompositionLocalProvider(LocalEditorBlocksStyle provides blocksStyle) {
        RichTextEditor(
            state = state,
            modifier = modifier,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            label = label,
            placeholder = placeholder,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = supportingText,
            isError = isError,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
            maxLength = maxLength,
            onTextLayout = onTextLayout,
            interactionSource = interactionSource,
            shape = shape,
            colors = colors,
            contentPadding = contentPadding,
            undoBehavior = undoBehavior,
        )
    }
}

/**
 * An editor with a [style] of its own. The look in `state.config` has no effect on it, so texts and editors that show
 * the same state can each have another one. See the other overload for the parameters that are not listed here.
 *
 * [RichTextStyle.blockSpacing], [ListStyle.itemSpacing][com.mohamedrejeb.richeditor.ui.ListStyle.itemSpacing],
 * [CodeBlockStyle.contentPadding][com.mohamedrejeb.richeditor.ui.CodeBlockStyle.contentPadding] and
 * [CodeBlockStyle.overflow][com.mohamedrejeb.richeditor.ui.CodeBlockStyle.overflow] have no effect on the text of an editor.
 *
 * @param style the look of links, lists, headings, code, quotes, dividers and embedded blocks,
 * for example [RichTextDefaults.style].
 * @param blocks what the blocks inside the editor look like, an entry for each kind that is not drawn the way the
 * library does, see [RichTextEditorBlocksScope]. When a value it captures changes, every block is composed again.
 */
@ExperimentalMaterial3Api
@ExperimentalRichTextApi
@Composable
public fun OutlinedRichTextEditor(
    state: RichTextState,
    style: RichTextStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    maxLength: Int = Int.MAX_VALUE,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    shape: Shape = RichTextEditorDefaults.outlinedShape,
    colors: RichTextEditorColors = RichTextEditorDefaults.outlinedRichTextEditorColors(),
    contentPadding: PaddingValues = RichTextEditorDefaults.outlinedRichTextEditorPadding(),
    undoBehavior: UndoBehavior = UndoBehavior.Enabled,
    blocks: RichTextEditorBlocksScope.() -> Unit = {},
) {
    val outer = LocalEditorBlocksStyle.current
    val blocksStyle = remember(blocks, style, outer) { EditorBlocksStyle(blocks, style, outer.tableEditor, look = style) }
    CompositionLocalProvider(LocalEditorBlocksStyle provides blocksStyle) {
        OutlinedRichTextEditor(
            state = state,
            modifier = modifier,
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            label = label,
            placeholder = placeholder,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = supportingText,
            isError = isError,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
            maxLength = maxLength,
            onTextLayout = onTextLayout,
            interactionSource = interactionSource,
            shape = shape,
            colors = colors,
            contentPadding = contentPadding,
            undoBehavior = undoBehavior,
        )
    }
}
