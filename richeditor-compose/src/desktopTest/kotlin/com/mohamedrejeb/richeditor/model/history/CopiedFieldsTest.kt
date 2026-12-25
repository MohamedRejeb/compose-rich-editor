package com.mohamedrejeb.richeditor.model.history

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Undo steps share the paragraphs that [isSameAsCopy] calls unchanged. A new field fails here: add it to `deepCopy` and
 * `isSameAsCopy` when a user can change it, and then to the list.
 */
@OptIn(ExperimentalRichTextApi::class)
class CopiedFieldsTest {

    private fun fieldsOf(type: Class<*>) =
        type.declaredFields.filter { !Modifier.isStatic(it.modifiers) }.map { it.name.substringBefore('$') }.toSet()

    @Test
    fun `every field of a paragraph is compared or worked out again`() {
        val compared = setOf(
            "key", "children", "paragraphStyle", "type", "isFromLineBreak", "headingStyle", "quote", "listDepth", "unknownBlock",
        )
        val workedOutAgain = setOf("listItem", "quoteListDepth", "laidOutHeight")
        assertEquals(compared + workedOutAgain, fieldsOf(RichParagraph::class.java))
    }

    @Test
    fun `every field of a span is compared or worked out again`() {
        val compared = setOf("key", "children", "text", "spanStyle", "richSpanStyle")
        val workedOutAgain = setOf("paragraph", "parent", "textRange")
        assertEquals(compared + workedOutAgain, fieldsOf(RichSpan::class.java))
    }
}
