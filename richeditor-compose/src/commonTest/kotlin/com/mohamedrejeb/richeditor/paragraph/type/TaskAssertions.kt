package com.mohamedrejeb.richeditor.paragraph.type

import kotlin.test.assertIs
import kotlin.test.assertNotNull

/** Fails unless [type] is a list item with a checkbox. */
internal fun assertTask(type: ParagraphType, message: String? = null): ConfigurableListLevel {
    val item = assertIs<ConfigurableListLevel>(type, message)
    assertNotNull(item.checked, message)
    return item
}
