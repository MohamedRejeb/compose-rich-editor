package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.node.Ref
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TextLayoutSource

/** The calling composable, as [RichTextState.onTextLayout] knows it while it is in the composition. */
@Composable
internal fun rememberTextLayoutSource(state: RichTextState, isEditor: Boolean): TextLayoutSource {
    val latest = remember { Ref<TextLayoutSource>() }
    val source = remember(state) {
        TextLayoutSource(state, isEditor).also {
            // Focus is only reported when it changes, and it stays when the state is replaced.
            it.isFocused = latest.value?.isFocused == true
            latest.value = it
        }
    }
    DisposableEffect(state, source) {
        onDispose { state.onTextLayoutSourceDisposed(source) }
    }
    return source
}
