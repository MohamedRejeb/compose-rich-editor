package com.mohamedrejeb.richeditor.json

import kotlin.test.Test
import kotlin.test.assertEquals

class RichTextJsonSchemaTest {
    @Test
    fun `current schema version is 2`() {
        assertEquals(2, CURRENT_JSON_SCHEMA_VERSION)
    }
}
