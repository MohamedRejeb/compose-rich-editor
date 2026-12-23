package com.mohamedrejeb.richeditor.json.internal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * The levels of objects and arrays that one unknown block or mark can have. The parser and the writer call
 * themselves for each level, and about a thousand of them overflow the stack, which no app on iOS can catch.
 */
internal const val MaxRawJsonDepth = 100

/** The levels of a whole document: an unknown mark as deep as it can be, in a cell of a table. */
internal const val MaxJsonDepth = MaxRawJsonDepth + 20

/** Whether objects and arrays in this JSON are nested deeper than [limit]. Does not check the JSON itself. */
internal fun String.isNestedDeeperThan(limit: Int): Boolean {
    var depth = 0
    var isInString = false
    var index = 0
    while (index < length) {
        when (this[index]) {
            '"' -> isInString = !isInString
            '\\' -> if (isInString) index++
            '{', '[' -> if (!isInString && ++depth > limit) return true
            '}', ']' -> if (!isInString) depth--
        }
        index++
    }
    return false
}

/**
 * The object in the public `rawJson` of an unknown block or mark, or null when an app put something else there, also a
 * number that cannot be written again, such as 1e999.
 */
internal fun parseRawJson(rawJson: String): JsonObject? =
    if (rawJson.isNestedDeeperThan(MaxRawJsonDepth)) null
    else runCatching {
        (Json.parseToJsonElement(rawJson) as JsonObject).also { Json.encodeToString(JsonObject.serializer(), it) }
    }.getOrNull()
