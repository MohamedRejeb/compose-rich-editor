package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import kotlin.math.absoluteValue

/** How wide the list marker at [marker] is, in pixels. All of it is on one line. */
internal fun TextLayoutResult.markerWidth(marker: TextRange): Float {
    // Between two directions an offset has two positions, and the one at the end of the marker is then on the far
    // side of the text behind it. The characters themselves have one place.
    val direction = getParagraphDirection(marker.min)
    val lineEnd = getLineEnd(getLineForOffset(marker.min), visibleEnd = true)
    if ((marker.min..minOf(marker.max, lineEnd - 1)).any { getBidiRunDirection(it) != direction }) {
        var left = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        for (offset in marker.min..<marker.max) {
            val box = getBoundingBox(offset)
            left = minOf(left, box.left)
            right = maxOf(right, box.right)
        }
        // The space at the end of an empty item can have no box.
        if (marker.max >= lineEnd) {
            val end = getHorizontalPosition(marker.max, usePrimaryDirection = true)
            left = minOf(left, end)
            right = maxOf(right, end)
        }
        return right - left
    }
    val start = getHorizontalPosition(marker.min, usePrimaryDirection = true)
    val end = getHorizontalPosition(marker.max, usePrimaryDirection = true)
    return (end - start).absoluteValue
}
