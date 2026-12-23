package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * A code block as the read-only composables hand it to their `codeBlockAction`, and a viewer to
 * its `codeBlock` entry. A `codeBlockAction` also gets each formula on a line of its own, as `math`: [code] is then the
 * LaTeX without its delimiters, or the text as it is shown when an edit left no formula in it. It gets a table too, as
 * `markdown` with the lines that are shown.
 *
 * @property code the code of the block, its lines joined by a line feed.
 * @property language the language the block names, as it was written, or null when it names none. It is `math` for a formula and
 * `markdown` for a table.
 * @property isComplete false while more of the block is expected: for a fenced block without its closing fence at the
 * end of a text that is still being written, see [com.mohamedrejeb.richeditor.model.RichTextStreamState]. It is true
 * everywhere else, also when the text was stopped in the middle of the block. Wait for it before drawing a diagram, or
 * anything else that needs all of the [code], and accept code that is cut off.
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
