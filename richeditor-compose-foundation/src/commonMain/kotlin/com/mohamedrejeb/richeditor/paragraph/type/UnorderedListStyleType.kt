package com.mohamedrejeb.richeditor.paragraph.type

import com.mohamedrejeb.richeditor.platform.usesAppleFonts

/** U+25AA, the square most fonts have. It also has an emoji form. */
internal const val CommonSquareMarker: String = "\u25AA"

/** U+2B1D, about the same size and with no emoji form, but missing from many Linux fonts. */
internal const val AppleSquareMarker: String = "\u2B1D"

/**
 * The square list marker. Skia on Apple platforms draws [CommonSquareMarker] from the colour
 * emoji font, so it ignores the text colour and stays black. [AppleSquareMarker] does not have
 * that problem, but other platforms may have no font for it.
 */
internal val SquareMarker: String = if (usesAppleFonts) AppleSquareMarker else CommonSquareMarker

@ConsistentCopyVisibility
public data class UnorderedListStyleType private constructor(
    internal val prefixes: List<String>,
) {
    public companion object {
        public fun from(vararg prefix: String): UnorderedListStyleType {
            return UnorderedListStyleType(prefix.toList())
        }

        public fun from(prefixes: List<String>): UnorderedListStyleType {
            return UnorderedListStyleType(prefixes)
        }

        public val Disc: UnorderedListStyleType = UnorderedListStyleType(
            prefixes = listOf("•")
        )

        public val Circle: UnorderedListStyleType = UnorderedListStyleType(
            prefixes = listOf("◦")
        )

        /** A square: `▪`, or `⬝` on iOS and macOS, where `▪` is drawn as an emoji. */
        public val Square: UnorderedListStyleType = UnorderedListStyleType(
            prefixes = listOf(SquareMarker)
        )
    }
}