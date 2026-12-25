package com.mohamedrejeb.richeditor.highlight

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * What a piece of code is, for colouring. The library's tokenizer produces the kinds in the
 * companion. A [CodeTokenizer] of your own can add kinds, styled through [CodeBlockColors.other].
 */
@ExperimentalRichTextApi
@Immutable
public class CodeTokenKind(public val name: String) {
    override fun equals(other: Any?): Boolean = this === other || (other is CodeTokenKind && name == other.name)

    override fun hashCode(): Int = name.hashCode()

    override fun toString(): String = name

    public companion object {
        public val Keyword: CodeTokenKind = CodeTokenKind("Keyword")
        public val String: CodeTokenKind = CodeTokenKind("String")
        public val Number: CodeTokenKind = CodeTokenKind("Number")
        public val Comment: CodeTokenKind = CodeTokenKind("Comment")
        public val Annotation: CodeTokenKind = CodeTokenKind("Annotation")
    }
}

/** A coloured piece of code: the characters from [start] up to, not including, [end]. */
@ExperimentalRichTextApi
@Immutable
public class CodeToken(
    public val start: Int,
    public val end: Int,
    public val kind: CodeTokenKind,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is CodeToken && start == other.start && end == other.end && kind == other.kind)

    override fun hashCode(): Int = 31 * (31 * start + end) + kind.hashCode()

    override fun toString(): String = "CodeToken($start, $end, $kind)"
}
