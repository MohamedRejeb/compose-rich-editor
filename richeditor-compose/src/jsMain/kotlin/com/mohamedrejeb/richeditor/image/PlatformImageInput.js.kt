package com.mohamedrejeb.richeditor.image

import androidx.compose.ui.Modifier

// Modifier.contentReceiver throws outside Android, see https://youtrack.jetbrains.com/issue/CMP-1263
internal actual fun Modifier.platformImageInput(receiver: ImageReceiver): Modifier = this
