package com.mohamedrejeb.richeditor.document

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * What kind of block a [RichTextBlock] is. More kinds can be added in a minor release, so a
 * `when` over the type needs an `else` branch.
 */
@ExperimentalRichTextApi
public sealed interface RichTextBlockType {

    public data object Paragraph : RichTextBlockType

    /**
     * A list item. [indent] is the 0-based nesting depth. [startNumber] restarts ordered
     * numbering at this item (only meaningful for ordered lists). Negative values are
     * allowed, matching the HTML `start` attribute. [listStyleType] is the CSS
     * `list-style-type` keyword of the item's list (`lower-alpha`, `square`, ...), or null
     * when the list follows the editor's configured style. [checked] is the state of a task, an
     * item with a checkbox, and null for an item without one.
     */
    public data class ListItem(
        public val ordered: Boolean,
        public val indent: Int = 0,
        public val startNumber: Int? = null,
        public val listStyleType: String? = null,
        public val checked: Boolean? = null,
    ) : RichTextBlockType {
        init {
            require(indent >= 0) { "indent must be >= 0, was $indent" }
            require(startNumber == null || ordered) { "startNumber requires an ordered list" }
        }
    }

    /**
     * One line of a code block. Consecutive code lines form one block. [isBlockStart] starts a
     * new block at this line, which is only needed to keep two blocks next to each other apart:
     * the first code line after anything else starts a block by itself. [language] is the tag as
     * written (`kotlin`, `js`, ...), or null when the block names none.
     */
    public data class CodeBlock(
        public val language: String? = null,
        public val isBlockStart: Boolean = false,
    ) : RichTextBlockType

    /** A horizontal line between two parts of the document, `<hr>` in HTML. */
    public data object Divider : RichTextBlockType

    /** A [table], held as one block. */
    @Immutable
    public class Table(public val table: RichTextTable) : RichTextBlockType {
        override fun equals(other: Any?): Boolean = this === other || (other is Table && table == other.table)

        override fun hashCode(): Int = table.hashCode()

        override fun toString(): String = "Table(table=$table)"
    }

    /**
     * A formula on a line of its own. [latex] is its source without delimiters, which may span
     * several lines. A formula inside text is a [RichTextSpanMark.Math].
     */
    @Immutable
    public class Math(public val latex: String) : RichTextBlockType {
        override fun equals(other: Any?): Boolean = this === other || (other is Math && latex == other.latex)

        override fun hashCode(): Int = latex.hashCode()

        override fun toString(): String = "Math(latex=$latex)"
    }

    /**
     * A block of a [type] this library version does not know, preserved by the JSON codec.
     * [rawJson] is the whole block as it was read, without its id. The [RichTextBlock.text] is its text, when it
     * has one. JSON writes [rawJson] as the block, in the [RichTextBlock.quote] and [RichTextBlock.listDepth] it has now.
     * Changes to its other properties are not saved.
     */
    @Immutable
    public class Unknown(
        public val type: String,
        public val rawJson: String,
    ) : RichTextBlockType {
        override fun equals(other: Any?): Boolean =
            this === other || (other is Unknown && type == other.type && rawJson == other.rawJson)

        override fun hashCode(): Int = 31 * type.hashCode() + rawJson.hashCode()

        override fun toString(): String = "Unknown(type=$type, rawJson=$rawJson)"
    }
}
