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
 * Like the other overload, and [blocks] says what the blocks inside the editor look like: dividers, checkboxes and
 * the kinds of blocks that [RichTextConfig.embeddedBlocks][com.mohamedrejeb.richeditor.model.RichTextConfig.embeddedBlocks]
 * turns on, such as tables, images and blocks of the app.
 *
 * @param blocks an entry for each kind of block that is not drawn the way the library does, see
 * [RichTextEditorBlocksScope]. When a value it captures changes, every block is composed again, so read values
 * that change often inside an entry.
 * @param blocksStyle the look of the blocks without an entry, and of those that call their default content.
 */
@ExperimentalRichTextApi
@Composable
public fun BasicRichTextEditor(
    state: RichTextState,
    blocks: RichTextEditorBlocksScope.() -> Unit,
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
    blocksStyle: RichTextStyle = RichTextStyle(),
) {
    val outer = LocalEditorBlocksStyle.current
    val blocksStyle = remember(blocks, blocksStyle, outer) { EditorBlocksStyle(blocks, blocksStyle, outer.tableEditor) }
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
