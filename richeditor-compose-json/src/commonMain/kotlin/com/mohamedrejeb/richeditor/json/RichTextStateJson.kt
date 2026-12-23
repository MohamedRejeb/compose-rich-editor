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
 * survive document decoding but are not applied to the editor state. An unknown block is shown as
 * its text, and [toJson] writes it as it was read until it is edited, see [RichTextState.setRichTextDocument].
 *
 * @throws MalformedRichTextJsonException on structurally invalid input, and on JSON nested more
 * than 120 deep, or 100 in an unknown block or mark
 * @throws UnsupportedRichTextJsonVersionException when the document is from a newer schema
 */
@ExperimentalRichTextApi
public fun RichTextState.setJson(json: String): RichTextState =
    setRichTextDocument(RichTextDocumentCodec.decodeFromString(json, spanStyleRegistry))
