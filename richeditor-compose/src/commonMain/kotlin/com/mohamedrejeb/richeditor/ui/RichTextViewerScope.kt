package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.text.TextStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable

/** Keeps the entries of a [RichTextViewerScope] out of reach inside the content of an entry. */
@ExperimentalRichTextApi
@DslMarker
public annotation class RichTextViewerDsl

/**
 * Replaces the way a viewer such as [BasicRichTextViewer] draws a kind of block, a formula between
 * words or a link. Every function adds an entry for one kind, and a kind without an entry is drawn
 * by the library. When a kind has several entries the last one counts, so an app can put its entries
 * in a `fun RichTextViewerScope.appBlocks()` and still replace one of them on a screen.
 *
 * The content of an entry for a block is placed where the block sits, also inside a quote or a list
 * item. It can call [RichTextBlockScope.DefaultContent] to draw the library's version of the block.
 * [inlineMath] and [link] are for parts of a text and have no default content.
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
     *
     * While an answer streams in, the block at its end is handed over with the code so far and
     * [CodeBlockInfo.isComplete] is false.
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
     * content is the LaTeX source in a fixed-width font. While an answer streams in, a formula without
     * its end is drawn like that too, and handed over when it is whole.
     */
    public fun math(content: @Composable RichTextBlockScope.(formula: MathBlockInfo) -> Unit)

    /**
     * Replaces formulas between words, in every text of the document. Without an entry the LaTeX
     * source is shown in a fixed-width font.
     *
     * The content sits in the line, centered on the text, and the text makes room for its size. It is
     * never given more width than the text has, or than 240 dp in a table cell. It cannot be selected, and a selection that is copied
     * has the character `U+FFFC` in its place.
     *
     * In a table cell, and under a parent that asks for the size of the viewer, such as one
     * with `IntrinsicSize` or a row that scrolls sideways, the content is asked
     * for its size too. Compose has no answer to that for a `BoxWithConstraints` or a lazy list and
     * throws, so do not use those here.
     */
    public fun inlineMath(content: @Composable RichTextInlineScope.(formula: InlineMathInfo) -> Unit)

    /**
     * Replaces the links that [matches] accepts, such as citations, in every text of the document.
     * The other links stay as they are, and without [matches] every link is replaced. When several entries match a link, the last one counts,
     * so an entry without [matches] goes first.
     * [matches] can run more than once for a link, so it should only look at it. It may read a state.
     *
     * The content takes the place of the whole link and is laid out like the one of [inlineMath]. It
     * has to react to a tap itself. A link that would run as code, such as `javascript:`, is not
     * handed to an entry. An image that is a paragraph of its own goes to [image], also when it is a link.
     * As long as that image is not loaded, its description is a text, and a link in it goes to this entry.
     * A link with a line break in a list item is handed over once for each line, with the text of that line.
     */
    public fun link(
        matches: (link: LinkInfo) -> Boolean = { true },
        content: @Composable RichTextInlineScope.(link: LinkInfo) -> Unit,
    )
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
 * The receiver of the content that [RichTextViewerScope.inlineMath] and [RichTextViewerScope.link]
 * put in a line. It keeps the entries of the viewer out of reach there.
 */
@ExperimentalRichTextApi
@RichTextViewerDsl
@Stable
public sealed interface RichTextInlineScope

@OptIn(ExperimentalRichTextApi::class)
internal data object DefaultRichTextInlineScope : RichTextInlineScope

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
 * A formula between words, as a viewer hands it to the `inlineMath` entry.
 *
 * @property latex the LaTeX source, without delimiters. It may hold line breaks, which are spaces in a
 * list item.
 * @property textStyle the style of the text around the formula, with marks such as bold, a color or a size
 * that cover all of it. It does not have the look of inline code.
 * What the viewer was not given is unspecified, such as the color, and outside headings also the
 * size, with the default `textStyle` of [BasicRichTextViewer].
 */
@ExperimentalRichTextApi
@Immutable
public class InlineMathInfo internal constructor(
    public val latex: String,
    public val textStyle: TextStyle,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is InlineMathInfo && latex == other.latex && textStyle == other.textStyle)

    override fun hashCode(): Int = 31 * latex.hashCode() + textStyle.hashCode()

    override fun toString(): String = "InlineMathInfo(latex=$latex, textStyle=$textStyle)"
}

/**
 * A link in a text, as a viewer hands it to a `link` entry.
 *
 * @property url the address, as it is in the document. It can have any scheme, so check it before
 * you open one from a document that other people wrote.
 * @property text the text of the link. An image in it is its description.
 * @property textStyle the style of the text around the link, with marks such as bold, a color or a size that
 * cover all of it. It does not have the look of a link or of inline code.
 * What the viewer was not given is unspecified, such as the color, and outside headings also the
 * size, with the default `textStyle` of [BasicRichTextViewer].
 */
@ExperimentalRichTextApi
@Immutable
public class LinkInfo internal constructor(
    public val url: String,
    public val text: String,
    public val textStyle: TextStyle,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is LinkInfo && url == other.url && text == other.text && textStyle == other.textStyle)

    override fun hashCode(): Int = 31 * (31 * url.hashCode() + text.hashCode()) + textStyle.hashCode()

    override fun toString(): String = "LinkInfo(url=$url, text=$text, textStyle=$textStyle)"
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
    var inlineMath: (@Composable RichTextInlineScope.(InlineMathInfo) -> Unit)? = null
        private set
    private val links = mutableListOf<Pair<(LinkInfo) -> Boolean, @Composable RichTextInlineScope.(LinkInfo) -> Unit>>()
    private var anyCodeBlock: (@Composable RichTextBlockScope.(CodeBlockInfo) -> Unit)? = null
    private val codeBlocks = mutableMapOf<String, @Composable RichTextBlockScope.(CodeBlockInfo) -> Unit>()

    fun codeBlockFor(language: String?): (@Composable RichTextBlockScope.(CodeBlockInfo) -> Unit)? =
        language?.let { codeBlocks[languageKey(it)] } ?: anyCodeBlock

    val hasLinks: Boolean get() = links.isNotEmpty()

    val hasInline: Boolean get() = inlineMath != null || hasLinks

    fun linkFor(link: LinkInfo): (@Composable RichTextInlineScope.(LinkInfo) -> Unit)? = links.lastOrNull { (matches, _) -> matches(link) }?.second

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

    override fun inlineMath(content: @Composable RichTextInlineScope.(formula: InlineMathInfo) -> Unit) {
        inlineMath = content
    }

    override fun link(matches: (link: LinkInfo) -> Boolean, content: @Composable RichTextInlineScope.(link: LinkInfo) -> Unit) {
        links += matches to content
    }
}

internal fun languageKey(language: String): String = languageName(language).lowercase()

/** The language in a fence's info string, which can go on after it: `kotlin title="Main.kt"`. */
internal fun languageName(infoString: String): String = infoString.trim().takeWhile { !it.isWhitespace() }
