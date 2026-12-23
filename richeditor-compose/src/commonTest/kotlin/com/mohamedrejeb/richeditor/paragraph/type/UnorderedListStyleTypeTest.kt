package com.mohamedrejeb.richeditor.paragraph.type

import com.mohamedrejeb.richeditor.model.DefaultUnorderedListStyleType
import com.mohamedrejeb.richeditor.platform.usesAppleFonts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UnorderedListStyleTypeTest {

    // Shapes that also have an emoji form. Skia on Apple platforms draws them from the colour
    // emoji font, so a marker made of one ignores the text colour (black on a dark theme).
    private val emojiShapes = setOf(
        0x25AA, 0x25AB, 0x25B6, 0x25C0, 0x25FB, 0x25FC, 0x25FD, 0x25FE, 0x2B1B, 0x2B1C, 0x2B50, 0x2B55,
        0x2611, 0x2705, 0x2714,
    )

    @Test
    fun `built in markers have no emoji form on Apple platforms`() {
        if (!usesAppleFonts) return

        val markers = DefaultUnorderedListStyleType.prefixes +
            UnorderedListStyleType.Disc.prefixes +
            UnorderedListStyleType.Circle.prefixes +
            UnorderedListStyleType.Square.prefixes +
            taskBox(checked = false) +
            taskBox(checked = true)

        markers.forEach { marker ->
            assertTrue(
                marker.none { it.code in emojiShapes },
                "Marker $marker has an emoji form and would not follow the text colour",
            )
        }
    }

    @Test
    fun `the Apple square has no emoji form`() {
        assertTrue(AppleSquareMarker.single().code !in emojiShapes)
    }

    @Test
    fun `a list made from the common square exports as a square list`() {
        listOf(CommonSquareMarker, SquareMarker)
            .forEach { marker ->
                assertEquals("square", ListStyleTypeKeywords.keywordOf(UnorderedListStyleType.from(marker)))
            }
    }
}
