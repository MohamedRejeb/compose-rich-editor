@file:OptIn(com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.json

import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.annotation.InternalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.json.internal.MaxJsonDepth
import com.mohamedrejeb.richeditor.json.internal.decodeBlock
import com.mohamedrejeb.richeditor.json.internal.encodeBlock
import com.mohamedrejeb.richeditor.json.internal.isNestedDeeperThan
import com.mohamedrejeb.richeditor.json.internal.joinCodeLines
import com.mohamedrejeb.richeditor.json.internal.requiredVersion
import com.mohamedrejeb.richeditor.json.internal.splitCodeLines
import com.mohamedrejeb.richeditor.model.copyWithRange
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Serializes [RichTextDocument]s to and from versioned rich text JSON.
 *
 * The output is canonical: the same document always produces the same string, so it is
 * safe to compare, cache, and store. Unknown mark kinds decode to
 * [com.mohamedrejeb.richeditor.document.RichTextSpanMark.Unknown], and unknown block types to
 * [RichTextBlockType.Unknown] from version 3 on; Custom marks encode
 * only when the registry has a matching descriptor opted into the JSON format.
 */
@OptIn(InternalRichTextApi::class)
internal object RichTextDocumentCodec {

    private val json: Json = Json { prettyPrint = false }

    fun encode(
        document: RichTextDocument,
        registry: RichSpanStyleRegistry,
    ): JsonObject = buildJsonObject {
        put("v", document.blocks.maxOf { it.requiredVersion() })
        put(
            "blocks",
            buildJsonArray {
                document.blocks.joinCodeLines { mark, by -> mark.copyWithRange(mark.range.first + by..mark.range.last + by) }.forEachIndexed { index, block ->
                    add(encodeBlock(block, index, registry))
                }
            },
        )
    }

    fun encodeToString(
        document: RichTextDocument,
        registry: RichSpanStyleRegistry,
    ): String =
        json.encodeToString(JsonObject.serializer(), encode(document, registry))

    /**
     * Decodes a document from its JSON string form.
     *
     * @throws MalformedRichTextJsonException when the input is not valid rich text JSON.
     * @throws UnsupportedRichTextJsonVersionException when the document declares a schema
     * version newer than [CURRENT_JSON_SCHEMA_VERSION].
     */
    fun decodeFromString(
        jsonString: String,
        registry: RichSpanStyleRegistry,
    ): RichTextDocument {
        if (jsonString.isNestedDeeperThan(MaxJsonDepth))
            throw MalformedRichTextJsonException("JSON nested deeper than $MaxJsonDepth levels")
        val element = try {
            json.parseToJsonElement(jsonString)
        } catch (e: SerializationException) {
            throw MalformedRichTextJsonException("Invalid JSON", e)
        }
        val jsonObject = element as? JsonObject
            ?: throw MalformedRichTextJsonException("Root must be an object")
        return decode(jsonObject, registry)
    }

    fun decode(
        json: JsonObject,
        registry: RichSpanStyleRegistry,
    ): RichTextDocument {
        val version = (json["v"] as? JsonPrimitive)?.intOrNull
            ?: throw MalformedRichTextJsonException("Missing or invalid \"v\" field")
        if (version < 1) throw MalformedRichTextJsonException("Invalid schema version $version")
        if (version > CURRENT_JSON_SCHEMA_VERSION) throw UnsupportedRichTextJsonVersionException(version)

        val blocks = json["blocks"] as? JsonArray
            ?: throw MalformedRichTextJsonException("Missing \"blocks\" array")
        val decoded = mutableListOf<RichTextBlock>()
        blocks.forEach { blockElement ->
            val blockObject = blockElement as? JsonObject
                ?: throw MalformedRichTextJsonException("Block must be an object")
            decoded += decodeBlock(blockObject, version, registry).splitCodeLines { mark, range -> mark.copyWithRange(range) }
        }
        return try {
            RichTextDocument(blocks = decoded.ifEmpty { RichTextDocument.empty().blocks })
        } catch (e: IllegalArgumentException) {
            throw MalformedRichTextJsonException(e.message ?: "Invalid document", e)
        }
    }
}
