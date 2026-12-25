package com.mohamedrejeb.richeditor.platform

import androidx.compose.ui.text.TextRange

internal actual val currentPlatform: Platform = Platform.Desktop

internal actual val usesAppleFonts: Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac")

internal actual fun selectInBrowser(selection: TextRange) {}
