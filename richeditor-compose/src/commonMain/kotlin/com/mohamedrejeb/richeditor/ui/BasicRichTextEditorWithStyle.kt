package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState

/**
 * An editor with a [style] of its own. The look in `state.config` has no effect on it, so texts and editors that show
 * the same state can each have another one. See the other overload for the parameters that are not listed here.
 *
 * [RichTextStyle.blockSpacing], [ListStyle.itemSpacing][com.mohamedrejeb.richeditor.ui.ListStyle.itemSpacing],
 * [CodeBlockStyle.contentPadding][com.mohamedrejeb.richeditor.ui.CodeBlockStyle.contentPadding] and
 * [CodeBlockStyle.overflow][com.mohamedrejeb.richeditor.ui.CodeBlockStyle.overflow] have no effect on the text of an editor.
 *
 * @param style the look of links, lists, headings, code, quotes, dividers and embedded blocks.
 * @param blocks what the blocks inside the editor look like, an entry for each kind that is not drawn the way the
 * library does, see [RichTextEditorBlocksScope]. When a value it captures changes, every block is composed again.
 */
@ExperimentalRichTextApi
@Composable
public fun BasicRichTextEditor(
    state: RichTextState,
    style: RichTextStyle,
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
        @Composable { innerTextField -> innerTextField() },
    blocks: RichTextEditorBlocksScope.() -> Unit = {},
) {
    val outer = LocalEditorBlocksStyle.current
    val blocksStyle = remember(blocks, style, outer) { EditorBlocksStyle(blocks, style, outer.tableEditor, look = style) }
    CompositionLocalProvider(LocalEditorBlocksStyle provides blocksStyle) {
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
        )
    }
}
