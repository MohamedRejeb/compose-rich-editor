package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * A code block as the read-only composables hand it to their `codeBlockAction`, and a viewer to
 * its `codeBlock` entry.
 *
 * @property code the code of the block, its lines joined by a line feed.
 * @property language the language the block names, as it was written, or null when it names none.
 * @property isComplete whether the block has its end. It is false for the last block of a text that is still being
 * written, see [com.mohamedrejeb.richeditor.model.RichTextStreamState], and true everywhere else. Draw a diagram, or
 * anything else that needs all of the [code], when it is true.
 */
@ExperimentalRichTextApi
@Immutable
public class CodeBlockInfo internal constructor(
    public val code: String,
    public val language: String?,
    public val isComplete: Boolean = true,
) {
    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is CodeBlockInfo && code == other.code && language == other.language && isComplete == other.isComplete)

    override fun hashCode(): Int = 31 * (31 * code.hashCode() + language.hashCode()) + isComplete.hashCode()

    override fun toString(): String = "CodeBlockInfo(language=$language, isComplete=$isComplete, code=$code)"
}
