package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/** What a read-only composable does with a line of a code block that is wider than the view. */
@ExperimentalRichTextApi
@Immutable
public class CodeBlockOverflow private constructor(private val name: String) {
    override fun toString(): String = name

    public companion object {
        /** The line wraps onto the next one. */
        public val Wrap: CodeBlockOverflow = CodeBlockOverflow("Wrap")

        /**
         * The line stays on one line and its block scrolls sideways, while the text around the
         * block still wraps. Each block is then a single line of the text layout, which is what
         * `onTextLayout` and `maxLines` see.
         */
        public val Scroll: CodeBlockOverflow = CodeBlockOverflow("Scroll")
    }
}
