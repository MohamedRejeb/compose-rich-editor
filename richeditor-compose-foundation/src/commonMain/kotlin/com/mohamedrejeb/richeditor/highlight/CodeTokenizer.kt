package com.mohamedrejeb.richeditor.highlight

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * Finds the tokens of a code block. Set one as `RichTextState.config.codeBlockTokenizer` to
 * colour a language the library does not ship, or to replace its tokenizer with your own.
 */
@ExperimentalRichTextApi
public fun interface CodeTokenizer {

    /**
     * The tokens of [code], or null to leave this block to the library. [language] is the
     * language the block names, as it was written, or null when it names none.
     * A formula on a line of its own is a block of the language `math`, and its code has the lines with the delimiters.
     * A table is a block of the language `markdown`.
     *
     * A token that does not lie inside the code is ignored. An exception is printed and leaves the
     * block to the library, like null. This runs while the text is built,
     * so it has to be fast. The result is kept until the code or its language changes.
     */
    public fun tokenize(code: String, language: String?): List<CodeToken>?
}
