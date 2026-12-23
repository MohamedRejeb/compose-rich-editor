package com.mohamedrejeb.richeditor.sample.common.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mohamedrejeb.richeditor.sample.common.coil.setSingletonImageLoaderFactory

@Composable
fun ComposeRichEditorTheme(
    initialDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    setSingletonImageLoaderFactory()

    var darkTheme by remember(initialDarkTheme) { mutableStateOf(initialDarkTheme) }

    val controller = remember(darkTheme) {
        ThemeController(
            darkTheme = darkTheme,
            toggle = { darkTheme = !darkTheme },
        )
    }

    CompositionLocalProvider(LocalThemeController provides controller) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            content = content,
        )
    }
}
