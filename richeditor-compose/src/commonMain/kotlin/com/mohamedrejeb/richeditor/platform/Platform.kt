package com.mohamedrejeb.richeditor.platform

import androidx.compose.ui.text.TextRange

internal enum class Platform {
    Android, IOS, Desktop, WebJs, WebWasm;

    val isAndroid: Boolean
        get() = this == Android

    val isIOS: Boolean
        get() = this == IOS

    val isDesktop: Boolean
        get() = this == Desktop

    val isWebJs: Boolean
        get() = this == WebJs

    val isWebWasm: Boolean
        get() = this == WebWasm

    val isWeb: Boolean
        get() = isWebJs || isWebWasm
}

internal expect val currentPlatform: Platform

/** Whether text is drawn with Apple's system fonts: iOS, and desktop on macOS. */
internal expect val usesAppleFonts: Boolean

/** Puts the caret of the browser's own focused text field at [selection]. Does nothing outside of web. */
internal expect fun selectInBrowser(selection: TextRange)
