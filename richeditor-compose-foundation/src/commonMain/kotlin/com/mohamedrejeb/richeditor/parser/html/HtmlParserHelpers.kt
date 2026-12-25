package com.mohamedrejeb.richeditor.parser.html

import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.ksoup.entities.KsoupEntities

/**
 * Collapses runs of ASCII whitespace from HTML text content, matching the
 * "white-space: normal" rule that browsers apply by default.
 *
 * The non-breaking space (U+00A0, `&nbsp;`) is intentionally not collapsed
 * or trimmed: per the HTML spec it is not part of the collapsible whitespace
 * set, and authors use it to preserve visual leading or repeated whitespace
 * (e.g. indentation, see issue #388). The collapsing regex is therefore
 * restricted to ASCII whitespace, and `trimStart` relies on Kotlin's
 * `Char.isWhitespace`, which also returns false for U+00A0.
 *
 * @param input the input to remove extra spaces from.
 * @return the input without extra spaces.
 */
internal fun removeHtmlTextExtraSpaces(input: String, trimStart: Boolean = false): String {
    return input
        .replace('\n', ' ')
        .replace("[ \\t\\r\\u000C]+".toRegex(), " ")
        .let {
            if (trimStart)
                it.trimStart(::isCollapsibleHtmlWhitespace)
            else
                it
        }
}

/**
 * Whether [c] is the kind of whitespace that browsers collapse in HTML text
 * content (`white-space: normal`). This matches ASCII whitespace only;
 * non-breaking spaces (U+00A0) and other Unicode space characters are
 * preserved so leading or repeated visual whitespace authored with `&nbsp;`
 * survives encode/decode (see issue #388).
 *
 * `Char.isWhitespace()` cannot be used directly because Kotlin treats
 * U+00A0 as whitespace via `Character.isSpaceChar` on JVM, which would
 * trim out the very characters this function is meant to preserve.
 */
internal fun isCollapsibleHtmlWhitespace(c: Char): Boolean = when (c) {
    ' ', '\t', '\n', '\r', '\u000C' -> true
    else -> false
}

/**
 * HTML inline elements.
 *
 * @see <a href="https://www.w3schools.com/html/html_blocks.asp">HTML blocks</a>
 */
internal val htmlInlineElements = setOf(
    "a", "abbr", "acronym", "b", "bdo", "big", "br", "button", "cite", "code", "dfn", "em", "i", "img", "input",
    "kbd", "label", "map", "object", "q", "samp", "script", "select", "small", "span", "strong", "sub", "sup",
    "textarea", "time", "tt", "var"
)

/**
 * HTML block elements.
 *
 * @see <a href="https://www.w3schools.com/html/html_blocks.asp">HTML blocks</a>
 */
internal val htmlBlockElements = setOf(
    "address", "article", "aside", "blockquote", "canvas", "dd", "div", "dl", "fieldset", "figcaption",
    "figure", "footer", "form", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hgroup", "hr", "li", "main", "nav",
    "noscript", "ol", "p", "pre", "section", "table", "tfoot", "ul", "video"
)

/**
 * HTML elements that should be skipped.
 */
internal val skippedHtmlElements = setOf(
    "html",
    "head",
    "meta",
    "title",
    "style",
    "script",
    "noscript",
    "link",
    "base",
    "template",
)

internal const val BrElement = "br"

internal const val TableTagName = "table"

/** The classes GitHub gives the list and the item of a task list. */
internal const val TaskListClass = "contains-task-list"
internal const val TaskListItemClass = "task-list-item"

private val NumericReferenceRegex = Regex("&#(?:[xX]([0-9a-fA-F]+)|([0-9]+));?")

/**
 * This text with its character references decoded. A number that is no Unicode character, which
 * `KsoupEntities` throws on, becomes the replacement character, as in a browser.
 */
internal fun decodeHtmlEntities(text: String): String {
    val decodable =
        if ("&#" !in text) text
        else NumericReferenceRegex.replace(text) { match ->
            val (hex, decimal) = match.destructured
            val code = if (hex.isNotEmpty()) hex.toIntOrNull(radix = 16) else decimal.toIntOrNull()
            if (code != null && code <= MaxUnicodeCode) match.value else "\uFFFD"
        }
    return KsoupEntities.decodeHtml(decodable)
}

private const val MaxUnicodeCode = 0x10FFFF

/** What Tiptap writes for a formula: its source in [LatexAttr], in an element with one of these as its `data-type`. */
internal const val LatexAttr = "data-latex"
internal const val InlineMathType = "inline-math"
internal const val BlockMathType = "block-math"

/** The CSS property that carries a list's marker style on `<ol>`, `<ul>` and `<li>`. */
internal const val ListStyleTypeCssProperty = "list-style-type"

/** Span attribute carrying a registered custom style's kind. */
internal const val CustomSpanKindAttr = "data-richeditor-kind"

/** Span attribute carrying a registered custom style's attributes as an escaped k=v payload. */
internal const val CustomSpanAttrsAttr = "data-richeditor-attrs"

/**
 * Encodes descriptor attributes as `key=value` pairs joined by `&`, percent-escaping the
 * structural characters so keys and values survive verbatim. HTML attribute names are
 * case-insensitive, which is why the map rides in one attribute value instead of one
 * attribute per key.
 */
internal fun encodeCustomSpanAttrs(attributes: Map<String, String>): String =
    attributes.entries.joinToString("&") { (key, value) ->
        "${escapeCustomSpanToken(key)}=${escapeCustomSpanToken(value)}"
    }

internal fun decodeCustomSpanAttrs(payload: String): Map<String, String> =
    if (payload.isEmpty()) {
        emptyMap()
    } else {
        payload.split("&").associate { entry ->
            val separator = entry.indexOf('=')
            if (separator == -1) {
                unescapeCustomSpanToken(entry) to ""
            } else {
                unescapeCustomSpanToken(entry.substring(0, separator)) to
                    unescapeCustomSpanToken(entry.substring(separator + 1))
            }
        }
    }

private fun escapeCustomSpanToken(value: String): String =
    value.replace("%", "%25").replace("&", "%26").replace("=", "%3D")

private fun unescapeCustomSpanToken(value: String): String =
    value.replace("%3D", "=").replace("%26", "&").replace("%25", "%")
/** The classes GitHub gives an alert and its title: `<div class="markdown-alert markdown-alert-note">`. */
internal const val AlertClass = "markdown-alert"
internal const val AlertTitleClass = "markdown-alert-title"
internal const val AlertKindClassPrefix = "markdown-alert-"

/** An open quote or alert element. [parent] is the quote around it, and [depth] counts both. */
@OptIn(ExperimentalRichTextApi::class)
internal class HtmlQuote(val parent: HtmlQuote?, val alert: RichTextAlert?) {
    val depth: Int = (parent?.depth ?: 0) + 1

    fun atDepth(depth: Int): HtmlQuote? {
        var quote: HtmlQuote? = this
        while (quote != null && quote.depth > depth) quote = quote.parent
        return quote?.takeIf { it.depth == depth }
    }

    /** The quote of a paragraph right in this element, below a paragraph in [previous]. */
    fun toQuote(previous: HtmlQuote?): RichTextQuote {
        val previousAtDepth = previous?.atDepth(depth)
        val joinsAnother = previousAtDepth != null && previousAtDepth !== this &&
            (previous.depth > depth || previous.alert == alert)
        return RichTextQuote(depth = depth, alert = alert, isQuoteStart = joinsAnother)
    }
}

/** The alert that an element with these attributes is, or null when it is none. */
@OptIn(ExperimentalRichTextApi::class)
internal fun alertOf(attributes: Map<String, String>): RichTextAlert? {
    val classes = attributes["class"]?.split(' ') ?: return null
    if (AlertClass !in classes) return null
    return classes.firstOrNull { it.startsWith(AlertKindClassPrefix) && it != AlertTitleClass }
        ?.removePrefix(AlertKindClassPrefix)
        ?.takeIf { it.isNotBlank() }
        ?.let { RichTextAlert(it) }
}
