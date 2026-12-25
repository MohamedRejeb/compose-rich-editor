package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.node.Ref
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.MarkerMeasurer
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TextLayoutSource

/** The calling composable, with the layout it owns. */
@OptIn(ExperimentalRichTextApi::class)
@Composable
internal fun rememberTextLayoutSource(
    state: RichTextState,
    isEditor: Boolean,
    textStyle: TextStyle,
    style: RichTextStyle?,
): TextLayoutSource {
    val latest = remember { Ref<TextLayoutSource>() }
    val source = remember(state) {
        TextLayoutSource(state, isEditor).also {
            // Focus is only reported when it changes, and it stays when the state is replaced.
            it.isFocused = latest.value?.isFocused == true
            latest.value = it
        }
    }
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()
    // Before the first read of the text, so the first frame has the final look and indents.
    source.look = remember(style, density) { style?.toLook(density) }
    source.markers = remember(measurer, fonts, textStyle, density) { MarkerMeasurer(measurer, fonts, textStyle, density) }
    DisposableEffect(state, source) {
        onDispose { state.onTextLayoutSourceDisposed(source) }
    }
    return source
}
