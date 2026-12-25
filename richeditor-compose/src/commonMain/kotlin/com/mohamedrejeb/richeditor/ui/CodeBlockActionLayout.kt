package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TextLayoutSource
import com.mohamedrejeb.richeditor.model.OffsetMap
import com.mohamedrejeb.richeditor.model.isFor
import com.mohamedrejeb.richeditor.model.verticalBoundsOf
import kotlin.math.roundToInt

/**
 * Lays [text] out and puts [action] over the top right corner of each code block in it, where a
 * line of code ends in every layout direction. A code
 * block shares one text layout with the text around it, so the action is drawn over the block
 * and takes no room of its own. Without an [action], [text] is emitted as it is.
 */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun CodeBlockActionLayout(
    state: RichTextState,
    source: TextLayoutSource,
    modifier: Modifier,
    action: (@Composable (block: CodeBlockInfo) -> Unit)?,
    text: @Composable (Modifier) -> Unit,
) {
    if (action == null) {
        text(modifier)
        return
    }

    val blocks = state.renderedCodeBlocks
    Layout(
        content = {
            text(Modifier)
            blocks.forEachIndexed { index, block ->
                key(index) { Box { action(CodeBlockInfo(block.source?.latexIn(block.code) ?: block.code, block.language)) } }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val textPlaceable = measurables.first().measure(constraints)
        val actionConstraints = Constraints(maxWidth = textPlaceable.width, maxHeight = textPlaceable.height)
        val actionPlaceables = measurables.drop(1).map { it.measure(actionConstraints) }

        layout(textPlaceable.width, textPlaceable.height) {
            textPlaceable.placeRelative(0, 0)
            val map = source.window?.map ?: OffsetMap.None
            val layoutResult = source.layoutResult
                ?.takeIf { it.isFor(map, state.annotatedString.length) }
                ?: return@layout
            actionPlaceables.forEachIndexed { index, placeable ->
                // A block that maxLines or overflow left out has no line to sit on and is not placed.
                val bounds = blocks.getOrNull(index)
                    // A block that starts in a part that is left out starts far above the screen.
                    ?.takeIf { block -> map.hidden.none { block.range.min >= it.min && block.range.min < it.max } }
                    ?.let { listOf(it).partsShownIn(map).firstOrNull() }
                    ?.let { layoutResult.verticalBoundsOf(it) } ?: return@forEachIndexed
                placeable.place(
                    x = textPlaceable.width - placeable.width,
                    y = (bounds.start + CodeBlockVerticalGap.toPx()).roundToInt(),
                )
            }
        }
    }
}
