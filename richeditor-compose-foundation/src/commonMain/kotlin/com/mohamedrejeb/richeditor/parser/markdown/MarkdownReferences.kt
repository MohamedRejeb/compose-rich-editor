package com.mohamedrejeb.richeditor.parser.markdown

import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode

/**
 * The addresses of links that stand apart from them, such as `[name]: https://example.com`.
 *
 * @param urls the addresses by their name.
 * @param used the names that a link has.
 * @param around the addresses of the Markdown that this one is a part of, or null.
 */
internal class MarkdownReferences private constructor(
    private val urls: Map<String, String>,
    private val used: Set<String>,
    private val around: MarkdownReferences?,
    private val budget: Budget,
) {
    /** How many characters of addresses can still be put in the document. */
    private class Budget(var length: Int) {
        var isExceeded = false
    }

    /** The keys that were looked up here and in no text inside of this one, in order, or null when nobody needs them. */
    private var lookups: MutableList<String>? = null

    /** The keys that were looked up in [forStream] references. */
    val lookedUp: List<String> get() = lookups.orEmpty()

    /** How many characters of addresses can still be put in the document. */
    val lengthLeft: Int get() = budget.length

    /** Whether a link stayed text because of the limit. */
    val isLimitExceeded: Boolean get() = budget.isExceeded

    val addresses: Map<String, String> get() = urls

    /**
     * The address of the link with this [label], or null when there is none.
     *
     * A short link can repeat a long address, so without a limit a small text could fill the memory. Past the limit,
     * links stay text.
     */
    fun urlOf(label: String): String? {
        val key = referenceKey(label)
        val url = generateSequence(this) { it.around }.firstNotNullOfOrNull {
            it.lookups?.add(key)
            it.urls[key]
        } ?: return null
        if (url.length > budget.length) {
            budget.isExceeded = true
            return null
        }
        budget.length -= url.length
        return url
    }

    fun isUsed(label: String): Boolean = referenceKey(label) in used

    companion object {
        /** How many characters of addresses every document can have. A longer document can have more. */
        const val MinBudget = 100_000

        /**
         * References to the [urls] of a whole document, for a part of it that is read on its own.
         *
         * @param length how many characters of addresses the part can have.
         */
        fun forStream(urls: Map<String, String>, length: Int): MarkdownReferences =
            MarkdownReferences(urls, used = emptySet(), around = null, Budget(length)).also { it.lookups = mutableListOf() }

        /** @param end only what starts in front of this offset is read. */
        fun read(
            document: MarkdownDocument,
            formulas: MarkdownFormulas,
            around: MarkdownReferences?,
            end: Int = Int.MAX_VALUE,
        ): MarkdownReferences {
            fun ASTNode.source() = formulas.restore(getTextInNode(document.text).toString())

            val urls = mutableMapOf<String, String>()
            val used = mutableSetOf<String>()
            val nodes = mutableListOf(document.tree)
            while (nodes.isNotEmpty()) {
                val node = nodes.removeAt(nodes.lastIndex)
                if (node.startOffset >= end) continue
                val label = node.findChildOfType(MarkdownElementTypes.LINK_LABEL)
                when (node.type) {
                    MarkdownElementTypes.LINK_DEFINITION -> {
                        val name = label?.source() ?: continue
                        val url = node.findChildOfType(MarkdownElementTypes.LINK_DESTINATION)?.source() ?: continue
                        // The first of two counts.
                        if (!name.startsWith("[^")) urls.getOrPut(referenceKey(name)) { readMarkdownDestination(url) }
                        continue
                    }
                    MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK ->
                        label?.let { used += referenceKey(it.source()) }
                    // Text below a `<br>` can have links too.
                    MarkdownElementTypes.HTML_BLOCK -> {
                        val html = node.source()
                        if (html.lineBreakEnd() > 0) Label.findAll(html).forEach { if (it.value[0] == '[') used += referenceKey(it.value) }
                        continue
                    }
                }
                for (index in node.children.indices.reversed()) nodes += node.children[index]
            }
            return MarkdownReferences(urls, used, around, around?.budget ?: Budget(maxOf(MinBudget, document.text.length)))
        }

        // Also a backslash with what it escapes, so that `\[a]` is no label.
        private val Label = Regex("\\\\.|\\[[^\\[\\]]+\\]")
    }
}
