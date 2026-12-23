package com.mohamedrejeb.richeditor.json

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry

/**
 * Reads a document from rich text JSON written by [toJson], with everything in it. Loading the JSON into an editor
 * with [setJson] turns the content that the editor has no form for, an unknown block, into text.
 *
 * @param spanStyleRegistry the custom span styles to read, by default none. A custom mark without a descriptor in it is
 * read as [RichTextSpanMark.Unknown].
 * @throws MalformedRichTextJsonException on structurally invalid input, and on JSON nested more
 * than 120 deep, or 100 in an unknown block or mark
 * @throws UnsupportedRichTextJsonVersionException when the document is from a newer schema
 */
@ExperimentalRichTextApi
public fun RichTextDocument.Companion.fromJson(
    json: String,
    spanStyleRegistry: RichSpanStyleRegistry = RichSpanStyleRegistry(),
): RichTextDocument = RichTextDocumentCodec.decodeFromString(json, spanStyleRegistry)

/**
 * Writes the document as versioned rich text JSON. Equal documents give equal strings.
 *
 * A size that is not finite, and a mark with such a number or with a font weight outside of 1 to 1000, is left out.
 *
 * @param spanStyleRegistry the custom span styles to write, by default none. A custom mark without a descriptor in it
 * that supports JSON is left out, and its text stays.
 */
@ExperimentalRichTextApi
public fun RichTextDocument.toJson(
    spanStyleRegistry: RichSpanStyleRegistry = RichSpanStyleRegistry(),
): String = RichTextDocumentCodec.encodeToString(this, spanStyleRegistry)
