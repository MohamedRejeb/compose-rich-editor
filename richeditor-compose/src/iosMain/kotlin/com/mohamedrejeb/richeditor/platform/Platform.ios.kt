package com.mohamedrejeb.richeditor.platform

import androidx.compose.ui.text.TextRange

internal actual val currentPlatform: Platform = Platform.IOS

internal actual val usesAppleFonts: Boolean = true

internal actual fun selectInBrowser(selection: TextRange) {}
