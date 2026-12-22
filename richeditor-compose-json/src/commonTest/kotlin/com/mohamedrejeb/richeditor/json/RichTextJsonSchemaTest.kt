package com.mohamedrejeb.richeditor.json

import kotlin.test.Test
import kotlin.test.assertEquals

class RichTextJsonSchemaTest {
    @Test
    fun `current schema version is 3`() {
        assertEquals(3, CURRENT_JSON_SCHEMA_VERSION)
    }
}
