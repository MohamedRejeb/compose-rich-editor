package com.mohamedrejeb.richeditor.platform

internal actual val currentPlatform: Platform = Platform.Desktop

internal actual val usesAppleFonts: Boolean = System.getProperty("os.name").orEmpty().startsWith("Mac")
