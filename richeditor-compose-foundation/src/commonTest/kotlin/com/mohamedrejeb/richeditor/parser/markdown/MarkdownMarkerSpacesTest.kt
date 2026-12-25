package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Import and export moved the spaces around `*` and `~` in the raw text, also where they are not
 * formatting: `cp ~/a ~/b` became `cp ~/a~ /b`, in text, in inline code, and in a fence that opens
 * on the line of a list marker.
 */
class MarkdownMarkerSpacesTest {

    private fun imported(markdown: String) = RichTextState().apply { setMarkdown(markdown) }

    private fun RichTextState.styledText(isStyled: (SpanStyle) -> Boolean): String =
        annotatedString.spanStyles
            .filter { isStyled(it.item) }
            .joinToString("") { annotatedString.text.substring(it.start, it.end) }

    private fun RichTextState.boldText() = styledText { it.fontWeight == FontWeight.Bold }

    private fun RichTextState.italicText() = styledText { it.fontStyle == FontStyle.Italic }

    private fun assertTextIsKept(text: String, markdown: String = text) {
        val state = imported(markdown)
        assertEquals(text, state.annotatedString.text)
        assertEquals("", state.boldText() + state.italicText())
    }

    private fun codeLines(markdown: String) =
        imported(markdown).richParagraphList.filter { it.type is CodeBlock }.map { it.plainText() }

    @Test
    fun `tildes in front of paths are kept where they are`() {
        assertTextIsKept("cp ~/a ~/b")
        assertTextIsKept("Approx ~5 items and ~10 more")
        assertTextIsKept("cp ~/a ~/b", RichTextState().apply { setText("cp ~/a ~/b") }.toMarkdown())
    }

    @Test
    fun `inline code is kept as written`() {
        assertTextIsKept("Run cp ~/a ~/b now", "Run `cp ~/a ~/b` now")
        assertTextIsKept("Pointer char *s = *t; in C", "Pointer `char *s = *t;` in C")
        assertTextIsKept("Pass **a and **b here", "Pass `**a and **b` here")
    }

    @Test
    fun `an asterisk in front of a word does not close the one before it`() {
        assertTextIsKept("Pass *args and *more here")
        assertTextIsKept("char *s = *t;")
        assertTextIsKept("rm *.txt *.md")
        assertTextIsKept("f(*args, **kwargs) calls g(*args, **kwargs)")
        assertTextIsKept("**kwargs, *args, **more")
        assertEquals("not", imported("Pass **kwargs, *args is **not** ok").boldText())
        assertEquals("not", imported("Pass **kwargs is **not** ok").boldText())
    }

    @Test
    fun `code in a fence on the line of a list marker is kept as written`() {
        assertEquals(listOf("cp ~/a ~/b"), codeLines("- ```bash\n  cp ~/a ~/b\n  ```"))
        assertEquals(listOf("char *s = *t;"), codeLines("1. ```c\n   char *s = *t;\n   ```"))
        assertEquals(
            listOf("if (a) {", "  b()", "}"),
            codeLines("- ```js\n  if (a) {\n    b()\n  }\n  ```"),
        )
    }

    @Test
    fun `a fence on a nested list marker keeps its code and the levels around it`() {
        val markdown = "- a\n  - ```js\n    if (a) {\n      b()\n    }\n    ```\n  - c\n    - d"

        assertEquals(
            "- a\n    - ```js\n      if (a) {\n        b()\n      }\n      ```\n    - c\n        - d",
            correctMarkdownText(markdown),
        )
    }

    @Test
    fun `text after an unclosed fence on a list marker line is still corrected`() {
        assertEquals("- ```\n  a **b\n\n**bold** text", correctMarkdownText("- ```\n  a **b\n\n**bold **text"))
    }

    @Test
    fun `links and addresses are kept as written`() {
        val state = imported("[a](https://x.y/**b) and [c **d](https://x.y/e **f)")

        assertEquals("a and [c **d](https://x.y/e **f)", state.annotatedString.text)
    }

    @Test
    fun `an asterisk between spaces inside italic text does not end it`() {
        val state = imported("*2 * 3 = 6*")

        assertEquals("2 * 3 = 6", state.annotatedString.text)
        assertEquals("2 * 3 = 6", state.italicText())
    }

    @Test
    fun `a closing marker after a space still closes`() {
        assertEquals("bold", imported("**bold **text").boldText())
        assertEquals("bold", imported("- item **bold **text").boldText())
        assertEquals("bold", imported("> **bold **text").boldText())
        assertEquals("both", imported("***both ***text").boldText())
        assertEquals(
            "gone",
            imported("~~gone ~~text").styledText { it.textDecoration == TextDecoration.LineThrough },
        )
        assertEquals("**a *b* c** d", correctMarkdownText("**a *b* c **d"))
    }

    @Test
    fun `a closing marker is not looked for in another paragraph or line indentation`() {
        assertEquals("**a\n\nb **c", correctMarkdownText("**a\n\nb **c"))
        assertEquals("**a\n **b", correctMarkdownText("**a\n **b"))
    }

    @Test
    fun `an escaped marker is not a marker`() {
        assertEquals("\\**a **b", correctMarkdownText("\\**a **b"))
    }

    @Test
    fun `a line of many list markers is read`() {
        assertEquals("* ".repeat(20_000), widenListIndentation("* ".repeat(20_000)))
    }

    @Test
    fun `spaces move out of all the markers that close together`() {
        assertEquals("**~~a~~**  b", correctMarkdownText("**~~a ~~** b"))
        assertEquals("**~~a~~** b", correctMarkdownText("**~~a ~~**b"))
        assertEquals("*~~a~~*  b", correctMarkdownText("*~~a ~~* b"))
        assertEquals("~~**a**~~  b", correctMarkdownText("~~**a **~~ b"))
        assertEquals("**a *b*** c", correctMarkdownText("**a *b ***c"))
        assertEquals("*a **b*** c", correctMarkdownText("*a **b ***c"))
        assertEquals("**a** *b*", correctMarkdownText("**a ***b*"))
        assertEquals("~~a~~ ~~b~~", correctMarkdownText("~~a ~~~~b~~"))
    }

    @Test
    fun `spaces move out of an opening marker that touches the text before it`() {
        assertEquals("a **b** c", correctMarkdownText("a** b **c"))
        assertEquals("a **b** c", correctMarkdownText("a** b** c"))
        assertEquals("a ~~b~~ c", correctMarkdownText("a~~ b ~~c"))
        assertEquals("a* and b* c", correctMarkdownText("a* and b* c"))
    }

    @Test
    fun `a marker between punctuation and a word does not open`() {
        // The editor exports a bold label and the text right after it like this.
        assertEquals("**Name:**John **Age:**30", correctMarkdownText("**Name:**John **Age:**30"))
        assertEquals("~~a.~~b ~~c.~~d", correctMarkdownText("~~a.~~b ~~c.~~d"))
        assertEquals("**Name:**John **Age:** 30", correctMarkdownText("**Name:**John **Age: **30"))
        assertEquals("(**a** b", correctMarkdownText("(**a **b"))
        assertEquals("f**(x)** and g**(y)** end", correctMarkdownText("f**(x)** and g**(y)** end"))
        assertEquals("Name**:** John, Age**:** 30", correctMarkdownText("Name**:** John, Age**:** 30"))
        assertEquals("a**\uD83D\uDE00 b** c", correctMarkdownText("a**\uD83D\uDE00 b **c"))
    }

    @Test
    fun `text between two tildes and one is not lost`() {
        assertTextIsKept("~~b~")
        assertTextIsKept("a ~~b c~ d")
    }

    @Test
    fun `markers with only spaces between them are kept where they are`() {
        assertTextIsKept("4*** **** **** 1234")
        assertTextIsKept("12** **34")
    }

    @Test
    fun `text between two phrases with spaces inside their markers stays plain`() {
        assertEquals("a **b** c **d** e", correctMarkdownText("a** b **c** d **e"))
        assertEquals("a ~~b~~ c ~~d~~ e", correctMarkdownText("a~~ b ~~c~~ d ~~e"))
        assertEquals("**Note:** this **is important**", correctMarkdownText("**Note: **this** is important**"))
        assertEquals("**a** b **c** d", correctMarkdownText("**a **b **c **d"))
        assertEquals("**a *b* c**", correctMarkdownText("**a *b* c**"))
    }

    @Test
    fun `underscores inside asterisks are not taken for the ends of a phrase`() {
        listOf(
            "**Read __this__ first** and **then __that__ one**",
            "__a **b** c__ d __e **f** g__",
            "__a __b__ c__",
            "*a _b_ c* d *e _f_ g*",
        ).forEach { assertEquals(it, correctMarkdownText(it)) }
        assertEquals("**a __b__ c** d **e** f", correctMarkdownText("**a __b__ c** d **e **f"))
    }

    @Test
    fun `a closing asterisk after a space closes in front of a tag that ends the text`() {
        assertEquals("italic", imported("*italic *<br>next").italicText())
        assertEquals("italic", imported("<u>*italic *</u>").italicText())
        assertEquals("*args and *<b>more</b>", correctMarkdownText("*args and *<b>more</b>"))
    }

    @Test
    fun `a single tilde does not change how asterisks pair`() {
        assertTextIsKept("rm *.bak *~")
        assertEquals("not", imported("Pass **kwargs is **not** ok, see ~/x").boldText())
    }

    @Test
    fun `a closing asterisk after a space closes at the end of a link label`() {
        assertEquals("[*a* ](https://x.y)", correctMarkdownText("[*a *](https://x.y)"))
    }

    @Test
    fun `text in brackets that is not a link is corrected`() {
        assertEquals("[**a** b]", correctMarkdownText("[**a **b]"))
    }

    @Test
    fun `an indented fence does not add its indentation to every line`() {
        val markdown = "a\n  b\n" + " ".repeat(1_000) + "> - ```\n" + "x\n".repeat(1_000)

        assertTrue(correctMarkdownText(markdown).length <= markdown.length * 2)
    }
}
