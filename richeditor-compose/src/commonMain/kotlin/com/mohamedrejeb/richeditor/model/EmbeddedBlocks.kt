package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * The kinds of blocks an editor shows as a composable on a line of its own, see
 * [RichTextConfig.embeddedBlocks]. A kind that is off is shown as text: a table and a formula as
 * their Markdown source, and code as lines of code. An image that is off is not shown.
 *
 * ```kotlin
 * state.config.embeddedBlocks = EmbeddedBlocks(
 *     tables = true,
 *     images = true,
 *     codeLanguages = setOf("video", "mermaid"),
 * )
 * ```
 *
 * @property tables tables.
 * @property images images that are a paragraph of their own. An image between words, and one in the first line
 * of a list item, is not a block.
 * @property math formulas on a line of their own.
 * @property codeLanguages the languages whose code blocks are shown as a composable. This is how an app adds blocks
 * of its own: a video, a poll or a diagram is a code block with a language that the app names, and its code holds
 * the data. It is saved as HTML, Markdown and JSON like all code, and any other reader still shows its text.
 * Upper and lower case are the same.
 */
@ExperimentalRichTextApi
@Immutable
public class EmbeddedBlocks(
    public val tables: Boolean = false,
    public val images: Boolean = false,
    public val math: Boolean = false,
    codeLanguages: Set<String> = emptySet(),
) {
    public val codeLanguages: Set<String> = codeLanguages.toSet()

    override fun equals(other: Any?): Boolean =
        this === other || (
            other is EmbeddedBlocks && tables == other.tables && images == other.images && math == other.math &&
                codeLanguages == other.codeLanguages
            )

    override fun hashCode(): Int =
        31 * (31 * (31 * tables.hashCode() + images.hashCode()) + math.hashCode()) + codeLanguages.hashCode()

    override fun toString(): String =
        "EmbeddedBlocks(tables=$tables, images=$images, math=$math, codeLanguages=$codeLanguages)"

    public companion object {
        /** Every block is text, the default. */
        public val None: EmbeddedBlocks = EmbeddedBlocks()
    }
}
