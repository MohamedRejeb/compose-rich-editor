package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Escapes and entities were shown as they are written: `\*` with its backslash, `&amp;` as `&amp;`.
 * Reading them needs export to write them, or the text `*a*` would come back in italics.
 */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownEscapesTest {

    private fun imported(markdown: String) = RichTextState().apply { setMarkdown(markdown) }

    private fun textOf(markdown: String) = imported(markdown).annotatedString.text

    private fun exported(text: String) = RichTextState().apply { setText(text) }.toMarkdown()

    private fun assertRoundTrip(text: String, markdown: String) {
        assertEquals(markdown, exported(text))
        assertEquals(text, textOf(markdown))
        assertTrue(imported(markdown).richParagraphList.single().type is DefaultParagraph)
    }

    @Test
    fun `an escaped character is shown without its backslash`() {
        assertEquals("*a* _b_ # [c](d) `e` ~~f~~", textOf("\\*a\\* \\_b\\_ \\# \\[c\\](d) \\`e\\` \\~\\~f\\~\\~"))
        assertEquals("5*3", textOf("**5\\*3**"))
        assertEquals("1. a", textOf("1\\. a"))
        assertEquals("a*b", textOf("# a\\*b"))
    }

    @Test
    fun `a backslash in front of anything else stays`() {
        assertEquals("C:\\Users \\ a", textOf("C:\\Users \\ a"))
        assertEquals("a\\b", textOf("a\\\\b"))
    }

    @Test
    fun `entities are shown as their character`() {
        assertEquals("a & b <c> \u00A9 *", textOf("a &amp; b &lt;c&gt; &copy; &#42;"))
        assertEquals("&lt;", textOf("&amp;lt;"))
    }

    @Test
    fun `what only looks like an entity stays`() {
        assertEquals("AT&T &bogus; &copy &notit; a&b;", textOf("AT&T &bogus; &copy &notit; a&b;"))
    }

    @Test
    fun `code keeps its escapes and entities`() {
        assertEquals("\\* &amp;", textOf("`\\* &amp;`"))
        assertEquals("`\\* &amp;`", imported("`\\* &amp;`").toMarkdown())
        assertEquals("```\n\\* &amp;\n```", imported("```\n\\* &amp;\n```").toMarkdown())
    }

    @Test
    fun `a formula keeps its backslashes`() {
        assertEquals("a $\\{x\\}\\_1$ b", textOf("a $\\{x\\}\\_1$ b"))
        assertEquals("$$ x\\_1 $$", textOf("${'$'}${'$'}x\\_1$$").trim())
    }

    @Test
    fun `a formula is exported as it was read`() {
        listOf("a ${'$'}x^2 * y_1$ b", "$$\nx\\_1 * y\n$$", "```math\na<b * c_1\n```").forEach { math ->
            assertEquals(math, imported(math).toMarkdown())
        }
        assertEquals("$$\nx\\_1\n$$", imported("${'$'}${'$'}x\\_1$$").toMarkdown())
    }

    @Test
    fun `an address in angle brackets is read without them`() {
        val link = imported("[doc](<my file.pdf>)")

        assertEquals("my file.pdf", (link.richParagraphList.single().children.single().richSpanStyle as RichSpanStyle.Link).url)
        assertEquals("[doc](my&#32;file.pdf)", link.toMarkdown())
        assertEquals("[doc](my&#32;file.pdf)", imported(link.toMarkdown()).toMarkdown())
        assertEquals("![a](my&#32;image.png)", imported("![a](<my image.png>)").toMarkdown())
    }

    @Test
    fun `a lone underscore is not shown as an asterisk`() {
        assertEquals("a _b", textOf("a _b"))
    }

    @Test
    fun `text that is not read as syntax is exported as it is`() {
        listOf(
            "2 * 3 = 6", "snake_case", "cp ~/a ~/b", "a - b", "#tag", "1.5 a", "AT&T", "a < b > c", "[a] (b)", "f(x)[1]",
            "C:\\Users", "https://x.y/a_b_?c=*d*e", "Hi! (yes) \"no\" 'maybe'", "a = b", "-5", "a | b", "$5 and $6", "Hi!",
        ).forEach { assertRoundTrip(it, it) }
    }

    @Test
    fun `text that would be read as syntax is escaped`() {
        assertRoundTrip("*a* **b**", "\\*a\\* \\*\\*b\\*\\*")
        assertRoundTrip("_a_ __init__", "\\_a\\_ \\_\\_init\\_\\_")
        assertRoundTrip("~~a~~ `b`", "\\~\\~a\\~\\~ \\`b\\`")
        assertRoundTrip("[a](b)", "[a\\](b)")
        assertRoundTrip("<u>a</u>", "\\<u>a\\</u>")
        assertRoundTrip("&amp; \\*", "\\&amp; \\\\\\*")
        assertRoundTrip("a\\", "a\\\\")
        assertRoundTrip("![a]", "\\![a]")
        assertRoundTrip("$5$", "\\$5$")
    }

    @Test
    fun `text that would start a block is escaped`() {
        assertRoundTrip("# a", "\\# a")
        assertRoundTrip("- a", "\\- a")
        assertRoundTrip("+ a", "\\+ a")
        assertRoundTrip("* a", "\\* a")
        assertRoundTrip("1. a", "1\\. a")
        assertRoundTrip("2) a", "2\\) a")
        assertRoundTrip("> a", "\\> a")
        assertRoundTrip("---", "\\---")
        assertRoundTrip("===", "\\===")
        assertRoundTrip("[a]: b", "\\[a]: b")
        assertRoundTrip("~~~ a", "\\~\\~\\~ a")
        assertRoundTrip("|-|-|", "\\|-|-|")
    }

    @Test
    fun `a number at the start of bold text is not escaped`() {
        assertEquals("**1. a** b", imported("**1. a** b").toMarkdown())
    }

    @Test
    fun `a heading keeps the number signs at its end`() {
        val state = imported("# C \\#")

        assertEquals("C #", state.annotatedString.text)
        assertEquals("# C \\#", state.toMarkdown())
        assertEquals(HeadingStyle.H1, state.richParagraphList.single().headingStyle)
    }

    @Test
    fun `links and images keep their labels and addresses`() {
        val link = "[a\\]b](https://x.y/?a=1\\&copy;=2)"
        val style = imported(link).richParagraphList.single().children.single().richSpanStyle

        assertEquals("https://x.y/?a=1&copy;=2", (style as RichSpanStyle.Link).url)
        assertEquals("a]b", textOf(link))
        assertEquals(link, imported(link).toMarkdown())
        assertEquals("[[1]](https://x.y)", imported("[[1]](https://x.y)").toMarkdown())
        assertEquals("![a\\_ &](https://x.y/z.png)", imported("![a\\_ &amp;](https://x.y/z.png)").toMarkdown())
    }

    @Test
    fun `a marker next to formatted text is escaped`() {
        val state = RichTextState(
            initialRichParagraphList = listOf(
                RichParagraph().also {
                    it.children.add(RichSpan(text = "a *", paragraph = it))
                    it.children.add(RichSpan(text = "b", paragraph = it, spanStyle = SpanStyle(fontWeight = FontWeight.Bold)))
                    it.children.add(RichSpan(text = "* c", paragraph = it))
                },
            )
        )

        assertEquals("a \\***b**\\* c", state.toMarkdown())
        assertEquals("a *b* c", textOf(state.toMarkdown()))
    }

    @Test
    fun `an exclamation mark in front of a link does not make it an image`() {
        val state = imported("Hi\\![a](https://x.y)")

        assertEquals("Hi!a", state.annotatedString.text)
        assertEquals("Hi\\![a](https://x.y)", state.toMarkdown())
    }

    @Test
    fun `a box typed in a list item stays text`() {
        assertEquals("- \\[ ] a", imported("- \\[ ] a").toMarkdown())
    }

    @Test
    fun `an entity outside of Unicode stays text`() {
        listOf("&#x110000;", "&#1114112;", "&#x7FFFFFFF;", "&#99999999999;", "&#xD800;", "&#0;", "&#x;", "&#;").forEach {
            assertRoundTrip(it, it)
            val link = "[a](https://x.y/$it)"
            assertEquals(link, imported(link).toMarkdown())
        }
    }

    @Test
    fun `an address cannot end its link`() {
        val link = "[a](https://x.y/&#41;&#10;&#60;b&#62;)"
        val exported = imported(link).toMarkdown()

        assertEquals("[a](https://x.y/&#41;&#10;&#60;b&#62;)", exported)
        assertEquals("a", textOf(exported))
        val pair = imported("[a](https://x.y/&#40;](b)&#41;[click](javascript:a))").toMarkdown()
        assertEquals("a", textOf(pair))
        assertEquals("[a](https://x.y/b_(c))", imported("[a](https://x.y/b_(c))").toMarkdown())
    }

    @Test
    fun `any address survives export and import`() {
        val parts = listOf(
            "(", ")", "[", "]", "](b)", "[c](javascript:a)", "!", "\\", "&amp;", "*", "_", "$", "`", "<", ">", " ", "a", "/", "www.a", "?a=1", "\"", "#", "~",
        )
        val random = Random(1)
        repeat(3_000) {
            val url = (if (random.nextBoolean()) "https://x.y/" else "") + buildString { repeat(random.nextInt(1, 7)) { append(parts.random(random)) } }
            if (url.isBlank()) return@repeat
            val markdown = RichTextState().apply { addLink("t", url) }.toMarkdown()
            val link = imported(markdown).richParagraphList.single().children.single()

            assertEquals("t", link.text, markdown)
            assertEquals(url, (link.richSpanStyle as RichSpanStyle.Link).url, markdown)
        }
    }

    @Test
    fun `text below empty paragraphs keeps its characters and formatting`() {
        listOf("*b*", "1. b", "# b", "&amp;", "<i>").forEach { text ->
            val state = RichTextState(
                initialRichParagraphList = listOf("a", "", "", "", text).map { line ->
                    RichParagraph().also { it.children.add(RichSpan(text = line, paragraph = it)) }
                }
            )
            assertEquals(text, imported(state.toMarkdown()).annotatedString.text.trim().removePrefix("a").trim(), text)
            assertEquals(state.toMarkdown(), imported(state.toMarkdown()).toMarkdown())
        }

        val bold = imported("a\n\n<br>\n**b** c")
        assertEquals(FontWeight.Bold, bold.richParagraphList.last().children.first().spanStyle.fontWeight)
    }

    private fun stateOf(vararg paragraphs: List<String>) = RichTextState(
        initialRichParagraphList = paragraphs.map { spans ->
            RichParagraph().also { paragraph ->
                spans.forEachIndexed { index, text ->
                    // Colours are not written to Markdown, so each text is a span without markers.
                    val style = SpanStyle(color = if (index % 2 == 0) Color.Red else Color.Unspecified)
                    paragraph.children.add(RichSpan(text = text, paragraph = paragraph, spanStyle = style))
                }
            }
        }
    )

    @Test
    fun `an indented paragraph is not read as code`() {
        listOf("    2*3", "\t2*3", " \t2*3", "      # a", "\t# a").forEach { text ->
            assertEquals(text.trim(), textOf(stateOf(listOf(text)).toMarkdown()), text)
        }
        listOf("  *b*", "  - a", "  1. a").forEach { text ->
            val back = imported(stateOf(listOf("a"), listOf(""), listOf(text)).toMarkdown())
            assertEquals(text.trim(), back.richParagraphList.last().plainText(), text)
        }
        assertEquals("- 2\\*3", imported("- a").apply { setText("    2*3"); toggleUnorderedList() }.toMarkdown())
    }

    @Test
    fun `a block marker that is spread over spans is escaped`() {
        assertEquals("1\\. a", stateOf(listOf("1", ". a")).toMarkdown())
        assertEquals("  \\- a", stateOf(listOf("  ", "- a")).toMarkdown())
        assertEquals("**1**. a", imported("**1**. a").toMarkdown())
    }

    /** Only a web address may be a link, and only to itself. */
    private fun assertNoLinkFromText(state: RichTextState) =
        state.richParagraphList.single().children.forEach { span ->
            (span.richSpanStyle as? RichSpanStyle.Link)?.let { assertEquals(span.text, it.url) }
        }

    @Test
    fun `text that looks like a link at an address stays text`() {
        listOf(
            "[https://bank.com](javascript:alert(1))",
            "https://x.y[click](javascript:alert(1))",
            "www.x.y[click](javascript:alert(1))",
            "www.x.y/www.a[b](c)",
        ).forEach { text ->
            val back = imported(exported(text))
            assertEquals(text, back.annotatedString.text)
            assertNoLinkFromText(back)
        }
        // The label ends in another span.
        val spread = stateOf(listOf("https://x.y[cl", "ick](javascript:a)"))
        assertNoLinkFromText(imported(spread.toMarkdown()))
    }

    @Test
    fun `an address that is spread over spans is not escaped`() {
        assertEquals("http${"s\\"}://x.y/a\\*b\\*", stateOf(listOf("http", "s://x.y/a*b*")).toMarkdown())
        assertEquals("https://x.y/user_id/_a b\\*c", stateOf(listOf("https://x.y/user", "_id/_a b*c")).toMarkdown())
    }

    @Test
    fun `characters next to an address stay text`() {
        listOf(
            "https://x.y*note*", "https://x.y/a*note*", "**https://a.com** and **https://b.com**", "https://x.y/a** and https://x.y/b**",
            "https://x.y_b_", "https://x.y?a=*b*", "https://x.y/</b>", "https://x.y/a`b`", "www.x.y:80*b*", "www.x.y__/**a**&",
        ).forEach { assertEquals(it, textOf(exported(it)), exported(it)) }
        assertEquals("https://x.y\\*note\\*", exported("https://x.y*note*"))
        assertEquals("https\\://x.y/a\\*note\\*", exported("https://x.y/a*note*"))
    }

    @Test
    fun `text behind a link with an address as its label is escaped`() {
        val markdown = "\\*\\*[https://a.com/b](https://a.com/b)\\*\\* and \\*\\*[https://b.com](https://b.com)\\*\\*"

        assertEquals("**https://a.com/b** and **https://b.com**", textOf(markdown))
        assertEquals(markdown, imported(markdown).toMarkdown())
    }

    @Test
    fun `a backslash in front of a space in an address is kept`() {
        val link = RichTextState().apply { addLink(text = "a", url = "C:\\a\\ b") }
        val back = imported(link.toMarkdown()).richParagraphList.single().children.single().richSpanStyle

        assertEquals("C:\\a\\ b", (back as RichSpanStyle.Link).url)
    }

    @Test
    fun `a tag in code below empty paragraphs does not show the escapes next to it`() {
        listOf("<code>", "<a href>", "<div>", "<p style=x>").forEach { code ->
            val state = imported("a\n\n<br>\n5\\*3 `$code` <u>x</u> style=y")

            assertEquals("5*3 $code x style=y", state.richParagraphList.last().plainText())
            assertEquals(state.toMarkdown(), imported(state.toMarkdown()).toMarkdown())
        }
    }

    @Test
    fun `a formula in formatted text or a label keeps its backslashes`() {
        val math = "${'$'}${'$'}\\{x\\}\\_1 \\\\ y$$"
        listOf(SpanStyle(fontWeight = FontWeight.Bold), SpanStyle(textDecoration = TextDecoration.Underline)).forEach { style ->
            val state = RichTextState(
                initialRichParagraphList = listOf(
                    RichParagraph().also { it.children.add(RichSpan(text = math, paragraph = it, spanStyle = style)) },
                )
            )
            assertEquals(math, textOf(state.toMarkdown()), state.toMarkdown())
        }
        val link = RichTextState().apply { addLink(math, "https://x.y") }
        assertEquals(math, textOf(link.toMarkdown()), link.toMarkdown())
        assertEquals(math, unescapeMarkdown(escapeMarkdownLabel(math)))
    }

    @Test
    fun `a tag that ends behind a formula stays escaped`() {
        listOf("\\$\\$\\<img src=x//\\$\\$ >", "\\$\\$\n\\<img src=x\nx>\n\\$\\$", "\\$\\$\\<img src=x\\$\\$\nx>").forEach { markdown ->
            assertTrue("\\<img" in imported(markdown).toMarkdown(), imported(markdown).toMarkdown())
        }
        val image = imported("\\$\\$\\<img src=x t='\\$\\$ ![' &gt;](https://x.y/z.png)").toMarkdown()
        assertTrue(">" !in image, image)
    }

    @Test
    fun `text between two lines of dollar signs cannot become a link`() {
        val link = "\\[click](javascript:alert(1))"
        listOf("\\# a\n$link", "\\- a\n$link", "$link", "a \\$\\$ $link", "\\`a\n$link\\`", "\\<b>\n$link").forEach { lines ->
            var state = imported("\\$\\$\n$lines\n\\$\\$")
            val text = state.annotatedString.text
            repeat(3) {
                state = imported(state.toMarkdown())
                assertEquals(text, state.annotatedString.text)
                state.richParagraphList.forEach { paragraph ->
                    assertTrue(paragraph.children.none { it.richSpanStyle is RichSpanStyle.Link }, state.toMarkdown())
                }
            }
        }
    }

    @Test
    fun `an address cannot open a code span or a formula`() {
        listOf("[a](x&#96;) `[b](c)`", "[a](x&#36;) and [b](y&#36;)").forEach { markdown ->
            val state = imported(markdown)

            assertEquals(markdown, state.toMarkdown())
            assertEquals(state.annotatedString.text, imported(state.toMarkdown()).annotatedString.text)
        }
    }

    @Test
    fun `characters at the edges of formatted text stay text`() {
        listOf("C:\\ ", "C:\\", "5 * ", "5*", "5**", "5 ~", " * 5", "*5", "~5").forEach { text ->
            val state = RichTextState(
                initialRichParagraphList = listOf(
                    RichParagraph().also {
                        it.children.add(RichSpan(text = "a ", paragraph = it))
                        it.children.add(RichSpan(text = text, paragraph = it, spanStyle = SpanStyle(fontWeight = FontWeight.Bold)))
                        it.children.add(RichSpan(text = " drive", paragraph = it))
                    },
                )
            )
            val back = imported(state.toMarkdown())

            assertEquals("a $text drive".replace("  ", " "), back.annotatedString.text.replace(Regex(" +"), " "), state.toMarkdown())
            assertTrue(back.richParagraphList.single().children.any { it.spanStyle.fontWeight == FontWeight.Bold }, state.toMarkdown())
        }
    }

    @Test
    fun `a tilde in struck text does not end it`() {
        listOf("~/bin", "a ~ b", "a~").forEach { text ->
            val back = imported(imported("~~x~~").apply { replaceTextRange(TextRange(0, 1), text) }.toMarkdown())

            assertEquals(text, back.annotatedString.text)
            assertEquals(TextDecoration.LineThrough, back.richParagraphList.single().children.single().spanStyle.textDecoration)
        }
    }

    @Test
    fun `an address with a user name or of a file is kept`() {
        listOf("file://server/a/_tmp_/x", "https://user@host/_x_/y", "ftp://user:p*w@host/a*b*", "https://x.y/a[*b*]", "https://x.y/a] \\_b_", "https://x.y/?a[*]=1&b[*]=2").forEach {
            assertEquals(it, textOf(exported(it)), exported(it))
        }
        assertEquals("https://user@host/a", exported("https://user@host/a"))
        listOf(
            "https://www.tiktok.com/@some_user/video/1", "https://mastodon.social/@user_name",
            "https://www.google.com/maps/@52.5,13.4,15z?entry=ttu&g_ep=x",
        ).forEach {
            assertEquals(it, exported(it))
            val link = imported(it).richParagraphList.single().children.single().richSpanStyle
            assertEquals(it, (link as RichSpanStyle.Link).url)
        }
        listOf("https://.../_id_/edit", "https://_dmarc_.example.com", "https://a_.b*c*", "https://a..b/_c_").forEach {
            assertEquals(it, textOf(exported(it)), exported(it))
        }
        val label = RichTextState().apply { addLink("https://x.y/a[b", "u") }.toMarkdown()
        assertEquals("https://x.y/a[b", textOf(label), label)
    }

    @Test
    fun `a list below an empty line keeps its nested items`() {
        listOf("- x\n\n    - 5\\*3", "- x\n    - 5\\*3").forEach { list ->
            val state = imported("a\n\n<br>\n\n$list")
            val back = imported(state.toMarkdown())

            assertEquals("5*3", back.richParagraphList.last().plainText(), state.toMarkdown())
            assertTrue(back.richParagraphList.last().type is UnorderedList, state.toMarkdown())
            assertEquals(state.toMarkdown(), back.toMarkdown())
        }
    }

    @Test
    fun `a link definition over two lines stays text`() {
        val back = imported(stateOf(listOf("[a"), listOf("b]: c")).toMarkdown())

        assertEquals("[a b]: c", back.annotatedString.text)
    }

    @Test
    fun `two prices are no formula`() {
        listOf("\\$5 and **\$6**", "**\\$5** and *\$6*").forEach { markdown ->
            val state = imported(markdown)

            assertEquals("\$5 and \$6", state.annotatedString.text)
            assertEquals(markdown, state.toMarkdown())
        }
        assertEquals("\$5 and \$6", exported("\$5 and \$6"))
    }

    @Test
    fun `HTML directly below a line break adds no empty line`() {
        listOf("<div>x</div>", "<h2>x</h2>", "x").forEach { html ->
            assertEquals(4, imported("Hello\n\n<br>\n$html").richParagraphList.size, html)
        }
    }

    @Test
    fun `a tilde next to struck text stays text`() {
        val state = imported("\\~~~5~~")

        assertEquals("~5", state.annotatedString.text)
        assertEquals("\\~~~5~~", state.toMarkdown())
        assertEquals("HTTPS://x.y/a*b*c", textOf(exported("HTTPS://x.y/a*b*c")))
    }

    @Test
    fun `a list written as HTML behind text below a line break stays a list`() {
        val state = imported("<br>\nIntro<ul><li>a</li></ul>")

        assertTrue(state.richParagraphList.last().type is UnorderedList)
        assertEquals("x", imported("<br>\nIntro<blockquote>x</blockquote>").richParagraphList.last().plainText())
    }

    @Test
    fun `a line break tag that is text or closed stays what it is below a line break`() {
        val text = stateOf(listOf("a"), listOf(""), listOf(""), listOf("see <br> tag"))

        assertEquals("see <br> tag", imported(text.toMarkdown()).richParagraphList.last().plainText())
        assertEquals("line two", imported("<br>\nline one<br/>line two").richParagraphList.last().plainText())
    }

    @Test
    fun `links and styles written as HTML below a line break are kept`() {
        val link = imported("<br>\n<a href=\"https://x.y\">link</a>").richParagraphList.last().children.first()

        assertEquals("https://x.y", (link.richSpanStyle as RichSpanStyle.Link).url)
        val code = imported("<br>\n<code>x</code>").richParagraphList.last().children.first()
        assertTrue(code.richSpanStyle is RichSpanStyle.Code)
        val red = imported("<br>\n<b style=\"color:red\">x</b>").richParagraphList.last().children.first()
        assertEquals(Color.Red, red.spanStyle.color)
        assertEquals("<a b>", imported("<br>\n\\<a b>").annotatedString.text.trim())
    }

    @Test
    fun `a block marker in a nested span is escaped`() {
        val state = RichTextState().apply {
            setHtml("<p><span style=\"font-size:20px\"><span style=\"color:red\">1</span>. Intro</span></p>")
        }
        assertEquals("1\\. Intro", state.toMarkdown())
        assertEquals("1. Intro", textOf("1\\. Intro"))
    }

    @Test
    fun `markers in front of punctuation at the end of an address stay text`() {
        assertRoundTrip("\"https://a.b/*\" and \"https://c.d/*\"", "\"https\\://a.b/\\*\" and \"https\\://c.d/\\*\"")
        assertRoundTrip("(https://a.b/*) and (https://c.d/*)", "(https\\://a.b/\\*) and (https\\://c.d/\\*)")
        // The address opens this parenthesis, so it goes on behind it.
        assertRoundTrip("https://a.b/x_(y_z)", "https://a.b/x_(y_z)")
    }

    @Test
    fun `a tag that is text below a line break is safe in apps that read it as HTML`() {
        val markdown = "a\n\n<br>\n&lt;img src=x&gt;"
        val exported = imported(markdown).toMarkdown()
        assertTrue(exported.endsWith("<br>\n&lt;img src=x>"), exported)
        assertEquals(textOf(markdown), textOf(exported))
        assertTrue(imported("$markdown\n\n&lt;b>").toMarkdown().endsWith("\\<b>"))
    }

    @Test
    fun `any formatted text survives export and import`() {
        val parts = listOf(
            "$$", "$", "*", "**", "_", "~", "~~", "`", "\\", "\\_", "&amp;", "[", "](u)", "<b>", "<", ">", "a", "b", " ", " ",
            "https://x.y/a_b", "www.a", "file://a/", "@", ":", "!", "#", "1.", "-",
        )
        val styles = listOf(
            SpanStyle(), SpanStyle(fontWeight = FontWeight.Bold), SpanStyle(fontStyle = FontStyle.Italic),
            SpanStyle(textDecoration = TextDecoration.Underline), SpanStyle(textDecoration = TextDecoration.LineThrough),
        )
        val random = Random(1)
        repeat(3_000) {
            val paragraph = RichParagraph()
            repeat(random.nextInt(1, 4)) {
                val text = buildString { repeat(random.nextInt(1, 4)) { append(parts.random(random)) } }
                paragraph.children.add(RichSpan(text = " x ", paragraph = paragraph))
                paragraph.children.add(RichSpan(text = text, paragraph = paragraph, spanStyle = styles.random(random)))
            }
            val state = RichTextState(initialRichParagraphList = listOf(paragraph))
            val markdown = state.toMarkdown()

            assertEquals(
                state.annotatedString.text.replace(Regex("\\s+"), " ").trim(),
                textOf(markdown).replace(Regex("\\s+"), " ").trim(),
                "exported as $markdown",
            )
        }
    }

    @Test
    fun `any text survives export and import`() {
        val parts = listOf(
            "*", "**", "_", "__", "~", "~~", "`", "\\", "&", "&amp;", "&#42;", ";", "[", "]", "(", ")", "<", ">", "<b>",
            "</b>", "#", "-", "+", "=", "1.", "2)", "!", ":", "|", " ", " ", " ", "a", "b2", "É", " https://x.y/a_b ", "$", "$$", "https://x.y", "www.x.y", "file://x/", "@", "/", "?", ".", "\"",
        )
        // What is typed between two pairs of dollar signs is a formula when it is loaded, with another number of them.
        fun String.comparable() =
            if ("$$" in this) replace(" ", "").replace(Regex("\\$+"), "\\$") else replace(Regex(" +"), " ")
        val random = Random(1)
        repeat(3_000) {
            val text = buildString { repeat(random.nextInt(1, 10)) { append(parts.random(random)) } }.trim()
            if (text.isEmpty()) return@repeat
            val markdown = exported(text)
            val state = imported(markdown)

            assertEquals(
                text.comparable(),
                state.annotatedString.text.let { if ("$$" in text && "$$" !in it) "$$$it" else it }.comparable(),
                "exported as $markdown",
            )
            assertTrue("$$" in text || state.annotatedString.spanStyles.all { it.item == SpanStyle() || listOf("http", "www", "file:").any { start -> start in text } }, "styled: $markdown")
        }
    }

    @Test
    fun `a tag in code or a label below a line break is not in an HTML block`() {
        fun exported(vararg html: String, loadsBack: Boolean = true): String {
            val state = RichTextState()
            state.setHtml(html.joinToString("") { "<p>$it</p>" })
            val markdown = state.toMarkdown()
            if (loadsBack) assertEquals(state.toHtml(), RichTextState().also { it.setMarkdown(markdown) }.toHtml(), markdown)
            return markdown
        }

        val code = "<code>&lt;img></code>"
        assertEquals("a\n\n<br>\n\n`<img>`", exported("a", "", "", code))
        assertEquals("a\n\n<br>\n<br>\n\nb\n`<img>`\n`<img>`", exported("a", "", "", "", "b", code, code))
        assertEquals("a\n\n<br>\n\nb\n`<img>`\n\n<br>\n\n`<img>`", exported("a", "", "", "b", code, "", "", code))
        assertEquals("a\n\n<br>\n<u>b</u> `a < b`", exported("a", "", "", "<u>b</u> <code>a &lt; b</code>"))
        assertEquals("a\n\n`<img>`", exported("a", "", code))
        val image = "<img src=\"u\" alt=\"&lt;img>\">"
        val mention = "<span data-trigger=\"t\" data-id=\"x\">&lt;img></span>"
        listOf(image, mention).forEach { label ->
            val markdown = exported("a", "", "", label, loadsBack = false)
            assertTrue(markdown.startsWith("a\n\n<br>\n\n") && "](" in markdown, markdown)
        }
        // In an item, right behind its marker and below it.
        val item = RichTextState().also { it.setHtml("<ul><li><p></p><p>$code</p><p></p><p></p><p>$code</p></li></ul>") }
        val markdown = item.toMarkdown()
        assertEquals("- <br>\n\n    `<img>`\n\n    <br>\n\n    `<img>`", markdown)
        assertEquals(item.toHtml(), RichTextState().also { it.setMarkdown(markdown) }.toHtml())
        // Text below an empty heading is still in the block, and the empty line for a divider is none in the content.
        assertEquals("a\n\n<br>\n\nb\n## \n`<img>`", exported("a", "", "", "b</p><h2></h2><p>$code"))
        // Import drops an empty heading right above a code block and reads the space of another kind as none, also without the <br>.
        val fence = "```\n<img>\n```"
        assertEquals("a\n\n<br>\n\nb\n## \n$fence", exported("a", "", "", "b</p><h2></h2><pre><code>&lt;img></code></pre><p>", loadsBack = false).trimEnd())
        assertEquals("a\n\n<br>\n\nb\n\u00A0\n`<img>`", exported("a", "", "", "b", "\u00A0", code, loadsBack = false))
        val items = exported("a", "", "", "b</p><h2></h2><ul><li>x</li><li></li></ul><p>$code", loadsBack = false)
        assertTrue("<br>\n\nb\n" in items, items)
        assertEquals("a\n\n<br>\n\nb\n***\nc", exported("a", "", "", "b</p><hr><p>c"))
    }

    @OptIn(ExperimentalRichTextApi::class)
    @Test
    fun `the language of a code block cannot end its fence`() {
        val state = RichTextState()
        listOf("kt\n<img>", "kt\r<img>", "kt```<img>").forEach { language ->
            state.setRichTextDocument(RichTextDocument(listOf(RichTextBlock("a", type = RichTextBlockType.CodeBlock(language)))))
            assertEquals("```kt\na\n```", state.toMarkdown())
        }
    }
}
