package com.mohamedrejeb.richeditor.json.internal

import com.mohamedrejeb.richeditor.json.MalformedRichTextJsonException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/*
 * A code block is written as one object whose text holds all its lines, and the document model holds one
 * block for each line. Versions before 1.5 wrote one object for each line. They read the joined form too, so
 * the type and the schema version are the same, and one rule reads both: a "code-block" goes on with the one
 * right above it, unless it has a "blockStart".
 */

/** These blocks as they are written, with the lines of each code block joined. */
internal fun List<JsonObject>.joinCodeLines(): List<JsonObject> {
    val result = mutableListOf<JsonObject>()
    var start = 0
    while (start < size) {
        val first = this[start]
        var end = start + 1
        // A line that differs in more than its text and marks is written on its own, so nothing of it is lost.
        if (first.isCodeBlock) while (end < size && this[end].isNextLineOf(first)) end++
        result += if (end == start + 1) first else subList(start, end).joinedText()
        start = end
    }
    return result
}

/** The lines of this block, when it is a code block. A mark over several lines becomes one in each. */
internal fun JsonObject.splitCodeLines(): List<JsonObject> {
    val text = textOrNull()
    // What is malformed is left to the reader of the block, which says what is wrong.
    if (!isCodeBlock || text == null || '\n' !in text) return listOf(this)
    val spans = this["spans"] as? JsonArray ?: JsonArray(emptyList())
    val ranges = spans.map { span ->
        val range = (span as? JsonObject)?.rangeOrNull() ?: return listOf(this)
        if (range.first < 0 || range.isEmpty() || range.last >= text.length)
            throw MalformedRichTextJsonException("Span mark $range is out of bounds for text of length ${text.length}")
        range
    }
    var lineStart = 0
    return text.split('\n').mapIndexed { index, line ->
        val start = lineStart
        lineStart += line.length + 1
        val lineSpans = spans.mapIndexedNotNull { spanIndex, span ->
            val first = maxOf(ranges[spanIndex].first, start)
            val last = minOf(ranges[spanIndex].last, start + line.length - 1)
            if (first > last) null else (span as JsonObject).withRange(first - start..last - start)
        }
        val own = if (index == 0) this else withoutStart()
        JsonObject(own + mapOf("text" to JsonPrimitive(line), "spans" to JsonArray(lineSpans)))
    }
}

private val JsonObject.isCodeBlock: Boolean
    get() = (this["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content == "code-block"

private fun JsonObject.isNextLineOf(first: JsonObject): Boolean =
    withoutContent() == first.withoutStart().withoutContent()

private fun JsonObject.withoutContent(): Map<String, JsonElement> = this - "id" - "text" - "spans"

/** What only the first line of a block says: that a block begins, and that a quote does. */
private fun JsonObject.withoutStart(): JsonObject {
    val quote = this["quote"] as? JsonObject
    val rest = this - "blockStart"
    return JsonObject(if (quote == null) rest else rest + ("quote" to JsonObject(quote - "start")))
}

private fun List<JsonObject>.joinedText(): JsonObject {
    var offset = 0
    val spans = flatMap { line ->
        val lineStart = offset
        offset += line.textOrNull().orEmpty().length + 1
        (line["spans"] as? JsonArray).orEmpty().map { span ->
            val range = (span as JsonObject).rangeOrNull() ?: return@map span
            span.withRange(range.first + lineStart..range.last + lineStart)
        }
    }
    val text = joinToString("\n") { it.textOrNull().orEmpty() }
    return JsonObject(first() + mapOf("text" to JsonPrimitive(text), "spans" to JsonArray(spans)))
}

private fun JsonObject.textOrNull(): String? = (this["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.rangeOrNull(): IntRange? {
    val range = this["r"] as? JsonArray ?: return null
    if (range.size != 2) return null
    val (first, last) = range.map { (it as? JsonPrimitive)?.intOrNull ?: return null }
    return first..last
}

private fun JsonObject.withRange(range: IntRange): JsonObject =
    JsonObject(this + ("r" to JsonArray(listOf(JsonPrimitive(range.first), JsonPrimitive(range.last)))))
