package com.mohamedrejeb.richeditor.image

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

/**
 * An image the user put into a rich text editor, see [imageReceiver].
 *
 * It belongs to the app it comes from. The permission to read it can end when the editor's screen
 * is closed or when something else is copied, so store what is needed in `onReceive`.
 */
@ExperimentalRichTextApi
public class ReceivedImage internal constructor(
    /**
     * The type of the image as the other app gave it, such as `image/png`. It is `image/` and a star when
     * that app does not say more.
     */
    public val mimeType: String,
    internal val content: ReceivedImageContent,
) {
    /**
     * Reads the whole image file into memory, off the main thread. Returns null when it cannot be
     * read, for example because the other app does not allow it anymore.
     */
    public suspend fun readBytes(): ByteArray? = content.readBytes()

    override fun toString(): String = "ReceivedImage(mimeType=$mimeType)"
}

/** Where a platform reads the image from. */
internal interface ReceivedImageContent {
    suspend fun readBytes(): ByteArray?
}
