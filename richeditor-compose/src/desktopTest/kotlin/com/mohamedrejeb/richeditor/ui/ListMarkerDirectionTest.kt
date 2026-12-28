package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableStartTextWidth
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** The width of a marker does not depend on the text of its item, also when that runs against the layout direction. */
@OptIn(ExperimentalTestApi::class)
class ListMarkerDirectionTest {

    @Test
    fun `a marker is as wide beside text of the other direction`() {
        for (marker in listOf("- ", "- [ ] ", "1. ", "12. ")) {
            for (direction in LayoutDirection.entries) {
                val widths = listOf("task one", "\u0645\u0647\u0645\u0629", "7 days", "").map { markerWidth(marker, it, direction) }
                assertTrue(widths.all { abs(it - widths[0]) < 0.5f && it > 0f }, "$marker $direction $widths")
            }
        }
    }

    private fun markerWidth(marker: String, text: String, direction: LayoutDirection): Float {
        var width = 0f
        runDesktopComposeUiTest {
            val state = RichTextState().setMarkdown(marker + text)
            setContent {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    BasicRichTextEditor(state, Modifier.width(400.dp))
                }
            }
            waitForIdle()
            width = (state.richParagraphList.single().type as ConfigurableStartTextWidth).startTextWidth.value
        }
        return width
    }
}
