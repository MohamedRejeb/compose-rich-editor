@file:OptIn(com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.json.internal

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.json.MalformedRichTextJsonException
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The lowest schema version that can hold this block without a reader losing any of it. */
internal fun RichTextBlock.requiredVersion(): Int {
    val type = type
    return when {
        quote != null || listDepth > 0 || spans.any { it is RichTextSpanMark.Math } -> 3
        type is RichTextBlockType.ListItem -> if (type.checked != null) 3 else 1
        type is RichTextBlockType.Paragraph -> 1
        type is RichTextBlockType.CodeBlock -> 2
        else -> 3
    }
}

/**
 * [version] is the schema version of the document. From 3 on, a block type this reader does not
 * know is kept as [RichTextBlockType.Unknown]. Older documents only hold the types and fields of
 * their version.
 */
internal fun decodeBlock(json: JsonObject, version: Int, registry: RichSpanStyleRegistry): RichTextBlock {
    val typeName = (json["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?: throw MalformedRichTextJsonException("Block is missing its \"type\" field")
    val hasVersion3Content = version >= 3
    if (typeName !in KnownBlockTypes || (typeName in BlockTypesWithoutText && !hasVersion3Content)) {
        if (!hasVersion3Content) throw MalformedRichTextJsonException("Unknown block type: $typeName")
        return unknownBlock(typeName, json)
    }
    val hasText = typeName !in BlockTypesWithoutText
    val text = if (hasText) json.requireText("Block") else ""
    val spans = if (hasText) json.decodeSpans(registry) else emptyList()

    // The model types validate their own invariants (indent bounds, heading range, mark
    // bounds); everything constructed here stays inside the try so those violations
    // surface as MalformedRichTextJsonException, never as raw IllegalArgumentException.
    return try {
        val (type, headingLevel) = when (typeName) {
            "paragraph" -> RichTextBlockType.Paragraph to 0
            "heading" -> RichTextBlockType.Paragraph to json.requireBlockInt("level")
            "list-item" -> {
                val ordered = (json["ordered"] as? JsonPrimitive)?.booleanOrNull
                    ?: throw MalformedRichTextJsonException("list-item block is missing its \"ordered\" field")
                RichTextBlockType.ListItem(
                    ordered = ordered,
                    indent = (json["indent"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0,
                    startNumber = if (ordered) (json["start"] as? JsonPrimitive)?.content?.toIntOrNull() else null,
                    listStyleType = json["listStyle"]?.takeIf { it !is JsonNull }?.let { element ->
                        (element as? JsonPrimitive)?.takeIf { it.isString }?.content
                            ?: throw MalformedRichTextJsonException("list-item \"listStyle\" must be a string")
                    },
                    checked = if (hasVersion3Content) json.optionalBoolean("checked") else null,
                ) to ((json["heading"] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0)
            }
            "code-block" -> RichTextBlockType.CodeBlock(
                language = json["language"]?.takeIf { it !is JsonNull }?.let { element ->
                    (element as? JsonPrimitive)?.takeIf { it.isString }?.content
                        ?: throw MalformedRichTextJsonException("code-block \"language\" must be a string")
                },
                isBlockStart = (json["blockStart"] as? JsonPrimitive)?.booleanOrNull == true,
            ) to 0
            "divider" -> RichTextBlockType.Divider to 0
            "table" -> RichTextBlockType.Table(decodeTable(json, registry)) to 0
            "math" -> RichTextBlockType.Math(
                latex = (json["latex"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?: throw MalformedRichTextJsonException("math block is missing its \"latex\" field"),
            ) to 0
            else -> error("Unreachable: unknown types are handled above")
        }

        RichTextBlock(
            text = text,
            type = type,
            spans = spans,
            headingLevel = headingLevel,
            textAlign = (json["align"] as? JsonPrimitive)?.takeIf { it.isString }
                ?.let { textAlignFromJson(it.content) } ?: TextAlign.Unspecified,
            textDirection = (json["dir"] as? JsonPrimitive)?.takeIf { it.isString }
                ?.let { textDirectionFromJson(it.content) } ?: TextDirection.Unspecified,
            lineHeight = (json["lineHeight"] as? JsonObject)?.let(::textUnitFromJson) ?: TextUnit.Unspecified,
            textIndent = (json["textIndent"] as? JsonObject)?.let { indent ->
                TextIndent(
                    firstLine = (indent["firstLine"] as? JsonObject)?.let(::textUnitFromJson) ?: TextUnit.Unspecified,
                    restLine = (indent["restLine"] as? JsonObject)?.let(::textUnitFromJson) ?: TextUnit.Unspecified,
                )
            },
            isLineBreak = (json["br"] as? JsonPrimitive)?.booleanOrNull == true,
            quote = if (hasVersion3Content) json.decodeQuote() else null,
            listDepth = if (hasVersion3Content) json.optionalInt("listDepth") ?: 0 else 0,
        )
    } catch (e: IllegalArgumentException) {
        if (e is MalformedRichTextJsonException) throw e
        throw MalformedRichTextJsonException(e.message ?: "Invalid block", e)
    }
}

private val BlockTypesWithoutText = setOf("divider", "table", "math")

private val KnownBlockTypes = setOf("paragraph", "heading", "list-item", "code-block") + BlockTypesWithoutText

/**
 * Reads the text and the place of the block and does not check the rest: what a later version put
 * there is not known. The raw JSON is what gets written again.
 */
private fun unknownBlock(typeName: String, json: JsonObject): RichTextBlock = RichTextBlock(
    text = (json["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(),
    type = RichTextBlockType.Unknown(
        type = typeName,
        // The type goes first, as it is written, so a block reads the same after it was saved.
        rawJson = JsonObject(mapOf("type" to JsonPrimitive(typeName)) + (json - "id" - "type")).toRawJson(),
    ),
    quote = json.quoteOrNull(),
    listDepth = json.listDepthOrZero(),
)

private fun JsonObject.quoteOrNull(): RichTextQuote? = try {
    decodeQuote()
} catch (_: IllegalArgumentException) {
    null
}

private fun JsonObject.listDepthOrZero(): Int =
    (this["listDepth"] as? JsonPrimitive)?.content?.toIntOrNull()?.coerceAtLeast(0) ?: 0

private fun JsonObject.requireText(owner: String): String =
    (this["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?: throw MalformedRichTextJsonException("$owner is missing its \"text\" field")

private fun JsonObject.decodeSpans(registry: RichSpanStyleRegistry): List<RichTextSpanMark> =
    (this["spans"] as? JsonArray)?.map { element ->
        val markObject = element as? JsonObject
            ?: throw MalformedRichTextJsonException("Span mark must be an object")
        decodeMark(markObject, registry)
    } ?: emptyList()

private fun JsonObject.decodeQuote(): RichTextQuote? {
    val element = this["quote"]?.takeIf { it !is JsonNull } ?: return null
    val quote = element as? JsonObject ?: throw MalformedRichTextJsonException("\"quote\" must be an object")
    val alert = quote["alert"]?.takeIf { it !is JsonNull }?.let { name ->
        (name as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: throw MalformedRichTextJsonException("quote \"alert\" must be a string")
    }
    return RichTextQuote(
        depth = quote.optionalInt("depth") ?: 1,
        alert = alert?.let(::RichTextAlert),
        isQuoteStart = quote.optionalBoolean("start") == true,
    )
}

private fun decodeTable(json: JsonObject, registry: RichSpanStyleRegistry): RichTextTable {
    fun row(element: JsonElement?): List<RichTextTableCell> =
        (element as? JsonArray ?: throw MalformedRichTextJsonException("A table row must be an array")).map { cell ->
            val cellObject = cell as? JsonObject
                ?: throw MalformedRichTextJsonException("A table cell must be an object")
            RichTextTableCell(text = cellObject.requireText("Table cell"), spans = cellObject.decodeSpans(registry))
        }

    val rows = json["rows"] as? JsonArray
        ?: throw MalformedRichTextJsonException("table block is missing its \"rows\" array")
    val alignments = when (val aligns = json["columnAligns"]) {
        null, is JsonNull -> emptyList()
        is JsonArray -> aligns.map { align ->
            when {
                align is JsonNull -> TextAlign.Unspecified
                align is JsonPrimitive && align.isString -> textAlignFromJson(align.content)
                else -> throw MalformedRichTextJsonException("A column alignment must be a string or null")
            }
        }
        else -> throw MalformedRichTextJsonException("table \"columnAligns\" must be an array")
    }
    return RichTextTable(header = row(json["header"]), rows = rows.map(::row), columnAlignments = alignments)
}

private fun JsonObject.optionalInt(key: String): Int? = this[key]?.takeIf { it !is JsonNull }?.let { element ->
    (element as? JsonPrimitive)?.content?.toIntOrNull()
        ?: throw MalformedRichTextJsonException("\"$key\" must be an integer")
}

private fun JsonObject.optionalBoolean(key: String): Boolean? = this[key]?.takeIf { it !is JsonNull }?.let { element ->
    (element as? JsonPrimitive)?.booleanOrNull
        ?: throw MalformedRichTextJsonException("\"$key\" must be true or false")
}

private fun JsonObject.requireBlockInt(key: String): Int =
    (this[key] as? JsonPrimitive)?.content?.toIntOrNull()
        ?: throw MalformedRichTextJsonException("Block is missing its \"$key\" field")

internal fun encodeBlock(
    block: RichTextBlock,
    index: Int,
    registry: RichSpanStyleRegistry,
): JsonObject = buildJsonObject {
    put("id", "b$index")
    val type = block.type
    if (type is RichTextBlockType.Unknown) {
        // The raw block holds everything it was read with. rawJson is a public field, so one that
        // is not a JSON object leaves only the type and the text.
        val raw = parseRawJson(type.rawJson)
            ?: JsonObject(mapOf("text" to JsonPrimitive(block.text)))
        put("type", type.type)
        // The editor can move the block into a quote or out of a list item. A place that did not change stays as it was
        // written, also when it was not understood.
        val isQuoteKept = raw.quoteOrNull() == block.quote
        val isListDepthKept = raw.listDepthOrZero() == block.listDepth
        raw.forEach { (key, value) ->
            val isKept = when (key) {
                "id", "type" -> false
                "quote" -> isQuoteKept
                "listDepth" -> isListDepthKept
                else -> true
            }
            if (isKept) put(key, value)
        }
        if (!isQuoteKept) putQuote(block.quote)
        if (!isListDepthKept && block.listDepth > 0) put("listDepth", block.listDepth)
        return@buildJsonObject
    }
    when {
        type is RichTextBlockType.ListItem -> {
            put("type", "list-item")
            put("ordered", type.ordered)
            put("indent", type.indent)
            type.startNumber?.let { put("start", it) }
            type.listStyleType?.let { put("listStyle", it) }
            type.checked?.let { put("checked", it) }
            if (block.headingLevel > 0) put("heading", block.headingLevel)
        }
        type is RichTextBlockType.CodeBlock -> {
            put("type", "code-block")
            type.language?.let { put("language", it) }
            if (type.isBlockStart) put("blockStart", true)
        }
        type is RichTextBlockType.Divider -> put("type", "divider")
        type is RichTextBlockType.Math -> {
            put("type", "math")
            put("latex", type.latex)
        }
        type is RichTextBlockType.Table -> {
            put("type", "table")
            putTable(type.table, registry)
        }
        block.headingLevel > 0 -> {
            put("type", "heading")
            put("level", block.headingLevel)
        }
        else -> put("type", "paragraph")
    }
    block.textAlign.toJsonName()?.let { put("align", it) }
    block.textDirection.toJsonName()?.let { put("dir", it) }
    if (block.lineHeight.isWritable) put("lineHeight", block.lineHeight.toJsonObject())
    block.textIndent?.let { indent ->
        put(
            "textIndent",
            buildJsonObject {
                if (indent.firstLine.isWritable) put("firstLine", indent.firstLine.toJsonObject())
                if (indent.restLine.isWritable) put("restLine", indent.restLine.toJsonObject())
            },
        )
    }
    if (block.isLineBreak) put("br", true)
    putQuote(block.quote)
    if (block.listDepth > 0) put("listDepth", block.listDepth)
    val hasText = type !is RichTextBlockType.Table && type !is RichTextBlockType.Math && type !is RichTextBlockType.Divider
    if (hasText) putContent(block.text, block.spans, registry)
}

private fun JsonObjectBuilder.putQuote(quote: RichTextQuote?) {
    if (quote == null) return
    put(
        "quote",
        buildJsonObject {
            if (quote.depth > 1) put("depth", quote.depth)
            quote.alert?.let { put("alert", it.name) }
            if (quote.isQuoteStart) put("start", true)
        },
    )
}

private fun JsonObjectBuilder.putContent(
    text: String,
    spans: List<RichTextSpanMark>,
    registry: RichSpanStyleRegistry,
) {
    put("text", text)
    // Custom marks are carried only when a registered descriptor opts into the JSON format;
    // encodeMark returns null for the rest and they are skipped.
    put(
        "spans",
        buildJsonArray {
            spans.forEach { mark -> encodeMark(mark, registry)?.let(::add) }
        },
    )
}

private fun JsonObjectBuilder.putTable(table: RichTextTable, registry: RichSpanStyleRegistry) {
    fun row(cells: List<RichTextTableCell>): JsonArray =
        JsonArray(cells.map { cell -> buildJsonObject { putContent(cell.text, cell.spans, registry) } })

    val alignments = table.columnAlignments.map { it.toJsonName() }
    if (alignments.any { it != null }) put("columnAligns", JsonArray(alignments.map(::JsonPrimitive)))
    put("header", row(table.header))
    put("rows", JsonArray(table.rows.map(::row)))
}
