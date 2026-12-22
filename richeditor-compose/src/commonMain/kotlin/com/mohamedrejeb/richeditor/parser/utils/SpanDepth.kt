package com.mohamedrejeb.richeditor.parser.utils

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan

/**
 * How many spans a parser nests in each other. The span tree is walked recursively, so content
 * nested without a limit overflows the stack. Formatting past this depth is dropped, its text is
 * kept.
 */
internal const val MaxSpanDepth = 100

/** The number of spans from the root down to this one, itself included. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichSpan.depth(): Int {
    var depth = 0
    var span: RichSpan? = this
    while (span != null) {
        depth++
        span = span.parent
    }
    return depth
}
