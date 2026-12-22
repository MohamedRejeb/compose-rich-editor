package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable

/** Keeps the entries of a [RichTextViewerScope] out of reach inside the content of an entry. */
@ExperimentalRichTextApi
@DslMarker
public annotation class RichTextViewerDsl

/**
 * Replaces the way a viewer such as [BasicRichTextViewer] draws a kind of block. Every function adds
 * an entry for one kind, and a kind without an entry is drawn by the library. When a kind has
 * several entries the last one counts, so an app can put its entries in a
 * `fun RichTextViewerScope.appBlocks()` and still replace one of them on a screen.
 *
 * The content of an entry is placed where the block sits, also inside a quote or a list item. It can
 * call [RichTextBlockScope.DefaultContent] to draw the library's version of the block.
 */
@ExperimentalRichTextApi
@RichTextViewerDsl
public sealed interface RichTextViewerScope {
    /**
     * Replaces headings, or puts something around their default content, which holds the text.
     * `level` is 1 to 6.
     */
    public fun heading(content: @Composable RichTextBlockScope.(level: Int) -> Unit)

    /**
     * Replaces quotes and alerts. The default content holds the blocks in the quote, which use the
     * entries of this scope too. `depth` is 1 for a quote that is not in another one. Quotes nested
     * deeper than the viewer draws are drawn as one quote.
     */
    public fun quote(content: @Composable RichTextBlockScope.(quote: RichTextQuote) -> Unit)

    /**
     * Replaces the code blocks that name one of [languages], or every code block when none is
     * given. An entry for a language goes before the one for every code block. Upper and lower case
     * are the same.
     */
    public fun codeBlock(
        vararg languages: String,
        content: @Composable RichTextBlockScope.(block: CodeBlockInfo) -> Unit,
    )

    /** Replaces tables. */
    public fun table(content: @Composable RichTextBlockScope.(table: RichTextTable) -> Unit)

    /** Replaces images that are a paragraph of their own. An image between words is not a block. */
    public fun image(content: @Composable RichTextBlockScope.(image: ImageBlockInfo) -> Unit)

    /** Replaces dividers. */
    public fun divider(content: @Composable RichTextBlockScope.() -> Unit)

    /**
     * Replaces formulas on a line of their own. The library has no formula renderer: the default
     * content is the LaTeX source in a fixed-width font.
     */
    public fun math(content: @Composable RichTextBlockScope.(formula: MathBlockInfo) -> Unit)
}

/** The receiver of the content of an entry in a [RichTextViewerScope]. */
@ExperimentalRichTextApi
@RichTextViewerDsl
@Stable
public sealed interface RichTextBlockScope {
    /** Draws the block the way the library does without the entry. */
    @Composable
    public fun DefaultContent()
}

/**
 * A formula on a line of its own, as a viewer hands it to the `math` entry.
 *
 * @property latex the LaTeX source, without delimiters. It may span several lines.
 */
@ExperimentalRichTextApi
@Immutable
public class MathBlockInfo internal constructor(
    public val latex: String,
) {
    override fun equals(other: Any?): Boolean = this === other || (other is MathBlockInfo && latex == other.latex)

    override fun hashCode(): Int = latex.hashCode()

    override fun toString(): String = "MathBlockInfo(latex=$latex)"
}

/**
 * An image that is a paragraph of its own, as a viewer hands it to the `image` entry.
 *
 * @property image the address, the description and the size of the image.
 * @property linkUrl the address the image links to, or null when it is no link or one that would run
 * as code. The default content opens it on a tap. Content that draws the image itself has to do that.
 */
@ExperimentalRichTextApi
@Immutable
public class ImageBlockInfo internal constructor(
    public val image: RichTextSpanMark.Image,
    public val linkUrl: String?,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is ImageBlockInfo && image == other.image && linkUrl == other.linkUrl)

    override fun hashCode(): Int = 31 * image.hashCode() + linkUrl.hashCode()

    override fun toString(): String = "ImageBlockInfo(image=$image, linkUrl=$linkUrl)"
}

@OptIn(ExperimentalRichTextApi::class)
internal class DefaultRichTextBlockScope(private val content: @Composable () -> Unit) : RichTextBlockScope {
    @Composable
    override fun DefaultContent() = content()
}

/** The entries of one viewer. It is filled once and only read afterwards. */
@OptIn(ExperimentalRichTextApi::class)
@Stable
internal class RichTextViewerSlots : RichTextViewerScope {
    var heading: (@Composable RichTextBlockScope.(Int) -> Unit)? = null
        private set
    var quote: (@Composable RichTextBlockScope.(RichTextQuote) -> Unit)? = null
        private set
    var table: (@Composable RichTextBlockScope.(RichTextTable) -> Unit)? = null
        private set
    var image: (@Composable RichTextBlockScope.(ImageBlockInfo) -> Unit)? = null
        private set
    var divider: (@Composable RichTextBlockScope.() -> Unit)? = null
        private set
    var math: (@Composable RichTextBlockScope.(MathBlockInfo) -> Unit)? = null
        private set
    private var anyCodeBlock: (@Composable RichTextBlockScope.(CodeBlockInfo) -> Unit)? = null
    private val codeBlocks = mutableMapOf<String, @Composable RichTextBlockScope.(CodeBlockInfo) -> Unit>()

    fun codeBlockFor(language: String?): (@Composable RichTextBlockScope.(CodeBlockInfo) -> Unit)? =
        language?.let { codeBlocks[languageKey(it)] } ?: anyCodeBlock

    override fun heading(content: @Composable RichTextBlockScope.(level: Int) -> Unit) {
        heading = content
    }

    override fun quote(content: @Composable RichTextBlockScope.(quote: RichTextQuote) -> Unit) {
        quote = content
    }

    override fun codeBlock(
        vararg languages: String,
        content: @Composable RichTextBlockScope.(block: CodeBlockInfo) -> Unit,
    ) {
        if (languages.isEmpty()) anyCodeBlock = content
        languages.forEach { codeBlocks[languageKey(it)] = content }
    }

    override fun table(content: @Composable RichTextBlockScope.(table: RichTextTable) -> Unit) {
        table = content
    }

    override fun image(content: @Composable RichTextBlockScope.(image: ImageBlockInfo) -> Unit) {
        image = content
    }

    override fun divider(content: @Composable RichTextBlockScope.() -> Unit) {
        divider = content
    }

    override fun math(content: @Composable RichTextBlockScope.(formula: MathBlockInfo) -> Unit) {
        math = content
    }
}

private fun languageKey(language: String): String = languageName(language).lowercase()

/** The language in a fence's info string, which can go on after it: `kotlin title="Main.kt"`. */
internal fun languageName(infoString: String): String = infoString.trim().takeWhile { !it.isWhitespace() }
