package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * Internal, color-less marker for a span that came from a `<mark>` element with its own
 * (non-yellow) background color. The color itself lives in the span's [SpanStyle]; the marker
 * only lets the HTML export tell such a mark apart from a plain background span (#885).
 */
@OptIn(ExperimentalRichTextApi::class)
internal object MarkRichSpanStyle : RichSpanStyle {
    override fun getSpanStyle(config: RichTextConfig): SpanStyle = SpanStyle()
}
