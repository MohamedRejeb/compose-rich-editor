package com.mohamedrejeb.richeditor.platform

import androidx.compose.ui.text.TextRange

internal actual val currentPlatform: Platform = Platform.Android

internal actual val usesAppleFonts: Boolean = false

internal actual fun selectInBrowser(selection: TextRange) {}
