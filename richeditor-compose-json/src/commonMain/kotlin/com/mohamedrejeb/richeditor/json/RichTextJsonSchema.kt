package com.mohamedrejeb.richeditor.json

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * The newest schema version this library reads. Compare a stored document's "v" against this
 * to check compatibility before calling [setJson] or [fromJson].
 *
 * A document is written with the lowest version that can hold it: 3 when it has a quote, a task,
 * a table, a formula, a divider, a block inside a list item or an unknown block, 2 when it has a
 * code block, 1 otherwise. An older reader therefore still reads every document it can, and rejects the others
 * by their version.
 */
@ExperimentalRichTextApi
public const val CURRENT_JSON_SCHEMA_VERSION: Int = 3

/** Thrown by [setJson] and [fromJson] when JSON is structurally invalid for the rich text schema. */
@ExperimentalRichTextApi
public class MalformedRichTextJsonException internal constructor(
    message: String,
    cause: Throwable? = null,
) : IllegalArgumentException(message, cause)

/** Thrown by [setJson] and [fromJson] when a document declares a schema version newer than this library understands. */
@ExperimentalRichTextApi
public class UnsupportedRichTextJsonVersionException internal constructor(
    public val documentVersion: Int,
) : IllegalArgumentException(
    "Document schema version $documentVersion is newer than supported version $CURRENT_JSON_SCHEMA_VERSION"
)
