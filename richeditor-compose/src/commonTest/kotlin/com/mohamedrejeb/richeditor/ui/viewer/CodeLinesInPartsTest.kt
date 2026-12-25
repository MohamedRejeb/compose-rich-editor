package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.ui.text.AnnotatedString
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.highlight.CodeLanguage
import com.mohamedrejeb.richeditor.highlight.highlightCode
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalRichTextApi::class)
class CodeLinesInPartsTest {

    private fun AnnotatedString.styleAt(index: Int) = spanStyles.filter { index >= it.start && index < it.end }.map { it.item }

    @Test
    fun partsHaveTheSameTextAndStyles() {
        val codes = listOf(
            "", "\n", "a", "a\n", "\n\n\n\n", "a\nb\nc\nd\ne",
            "/* a comment\nover\nmany\nlines */\nval a = \"text\" // end\n\n\nfun b() = 1\n",
        )
        for (code in codes) for (size in 1..4) {
            val whole = highlightCode(code, CodeLanguage.Kotlin)
            val parts = whole.linesInParts(size)
            assertEquals(code, parts.joinToString("\n") { it.text })
            assertEquals((code.count { it == '\n' } + size) / size, parts.size, "$size lines of $code")
            var start = 0
            for (part in parts) {
                for (index in part.indices) assertEquals(whole.styleAt(start + index), part.styleAt(index))
                start += part.length + 1
            }
        }
    }
}
