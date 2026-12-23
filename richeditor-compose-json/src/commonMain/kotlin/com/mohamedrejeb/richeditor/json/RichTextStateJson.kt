package com.mohamedrejeb.richeditor.json

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState

/**
 * Serializes the editor content to versioned rich text JSON. Custom span styles
 * are carried when a matching descriptor on [RichTextState.spanStyleRegistry] opts into the
 * JSON format. A size that is not finite, and a mark with such a number, is left out.
 */
@ExperimentalRichTextApi
public fun RichTextState.toJson(): String =
    RichTextDocumentCodec.encodeToString(toRichTextDocument(), spanStyleRegistry)

/**
 * Replaces the editor content from rich text JSON produced by [toJson]. Unknown mark kinds
 * survive document decoding but are not applied to the editor state. Content the editor has no
 * form for yet, an unknown block, is loaded as plain text, see [RichTextState.setRichTextDocument].
 *
 * @throws MalformedRichTextJsonException on structurally invalid input, and on JSON nested more
 * than 120 deep, or 100 in an unknown block or mark
 * @throws UnsupportedRichTextJsonVersionException when the document is from a newer schema
 */
@ExperimentalRichTextApi
public fun RichTextState.setJson(json: String): RichTextState =
    setRichTextDocument(RichTextDocumentCodec.decodeFromString(json, spanStyleRegistry))
