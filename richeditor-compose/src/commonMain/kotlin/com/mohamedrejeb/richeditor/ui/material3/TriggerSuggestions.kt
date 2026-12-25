package com.mohamedrejeb.richeditor.ui.material3

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.Ref
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import com.mohamedrejeb.richeditor.ui.BasicTriggerSuggestions

/**
 * Material 3 suggestions popup that renders while a matching [Trigger] is active.
 *
 * Reads [RichTextState.activeTriggerQuery]; shows nothing when no query is active
 * or the trigger id does not match [triggerId]. Otherwise, anchors a [Popup] just
 * below the caret with one row per item returned by [suggestions].
 *
 * Supports keyboard navigation while visible:
 *  - `ArrowDown` / `ArrowUp` move the highlighted row;
 *  - `Enter` commits the highlight;
 *  - `Esc` cancels the active query (leaves the typed text in place).
 *
 * On commit (click or Enter), [onSelect] returns a [RichSpanStyle.Token]; the
 * library then calls [RichTextState.insertToken] to splice it into the document
 * as an atomic span followed by a trailing space.
 *
 * @param state The editor's rich text state.
 * @param triggerId Id of the trigger this popup serves (e.g. `"mention"`).
 * @param suggestions Maps the current query text to a list of candidates. When it reads snapshot
 * state, such as results loaded from a server, the popup follows that state. It can run several
 * times for one query, so it must have no side effects: start the loading outside it.
 * @param onSelect Invoked when a row is committed; must return a [RichSpanStyle.Token]
 * whose [RichSpanStyle.Token.triggerId] equals [triggerId] and whose
 * [RichSpanStyle.Token.label] starts with the trigger's char.
 * @param modifier Modifier applied to the popup's content container.
 * @param verticalOffset Gap between the caret bottom and the popup top. Tune per decoration
 * (e.g. `OutlinedRichTextEditor` needs more space than `BasicRichTextEditor`).
 * @param containerColor Popup background. Defaults to [MaterialTheme.colorScheme.surface].
 * @param contentColor Text color for rows. Defaults to [MaterialTheme.colorScheme.onSurface].
 * @param highlightColor Background of the currently-highlighted row. Defaults to a translucent
 * `surfaceVariant`.
 * @param shape Shape of the popup container.
 * @param maxVisibleItems Soft cap on rendered rows; content scrolls past this count.
 * @param item Row composable for a single suggestion.
 */
@ExperimentalRichTextApi
@Composable
public fun <T> TriggerSuggestions(
    state: RichTextState,
    triggerId: String,
    suggestions: (query: String) -> List<T>,
    onSelect: (T) -> RichSpanStyle.Token,
    modifier: Modifier = Modifier,
    verticalOffset: Dp = 4.dp,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    highlightColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    shape: Shape = RoundedCornerShape(8.dp),
    maxVisibleItems: Int = 5,
    item: @Composable (T) -> Unit,
) {
    BasicTriggerSuggestions(
        state = state,
        triggerId = triggerId,
        suggestions = suggestions,
        onSelect = onSelect,
        modifier = modifier,
        verticalOffset = verticalOffset,
        maxHeight = 40.dp * maxVisibleItems,
        container = { rows ->
            Surface(
                shape = shape,
                color = containerColor,
                contentColor = contentColor,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                content = rows,
            )
        },
    ) { value, isHighlighted ->
        Box(
            Modifier
                .fillMaxWidth()
                .background(if (isHighlighted) highlightColor else Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) { item(value) }
    }
}
