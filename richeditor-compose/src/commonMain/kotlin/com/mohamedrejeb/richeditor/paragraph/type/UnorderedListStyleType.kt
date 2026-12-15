package com.mohamedrejeb.richeditor.paragraph.type

/**
 * The square list marker, U+2B1D. The more common U+25AA has an emoji form, and Skia on Apple
 * platforms draws it from the colour emoji font, so it ignores the text colour and stays black.
 */
internal const val SquareMarker: String = "\u2B1D"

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

        public val Square: UnorderedListStyleType = UnorderedListStyleType(
            prefixes = listOf(SquareMarker)
        )
    }
}