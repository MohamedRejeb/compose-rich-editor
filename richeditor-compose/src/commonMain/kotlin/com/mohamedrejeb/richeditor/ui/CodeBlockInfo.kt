package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * A code block as the read-only composables hand it to their `codeBlockAction`, and a viewer to
 * its `codeBlock` entry.
 *
 * @property code the code of the block, its lines joined by a line feed.
 * @property language the language the block names, as it was written, or null when it names none.
 */
@ExperimentalRichTextApi
@Immutable
public class CodeBlockInfo internal constructor(
    public val code: String,
    public val language: String?,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is CodeBlockInfo && code == other.code && language == other.language)

    override fun hashCode(): Int = 31 * code.hashCode() + language.hashCode()

    override fun toString(): String = "CodeBlockInfo(language=$language, code=$code)"
}
