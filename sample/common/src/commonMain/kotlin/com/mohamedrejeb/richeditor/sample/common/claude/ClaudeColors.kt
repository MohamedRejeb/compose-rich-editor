package com.mohamedrejeb.richeditor.sample.common.claude

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Claude.ai dark palette. Sampled to match the warm-grey background, soft
 * panel surfaces, and the signature copper/orange accent so the demo reads as
 * "Claude" instead of a generic chat surface.
 */
internal object ClaudeColors {
    val Background = Color(0xFF262624)
    val Surface = Color(0xFF30302E)
    val SurfaceElevated = Color(0xFF3A3A37)
    val SurfaceHover = Color(0xFF3F3F3C)
    val UserBubble = Color(0xFF3A3A37)

    val Border = Color(0xFF3F3F3C)
    val BorderStrong = Color(0xFF55534E)
    val Divider = Color(0xFF3F3F3C)

    val TextPrimary = Color(0xFFEDEDE6)
    val TextStrong = Color(0xFFFAF9F5)
    val TextSecondary = Color(0xFFB7B5AE)
    val TextMuted = Color(0xFF8F8D86)
    val TextPlaceholder = Color(0xFF8F8D86)

    val AccentOrange = Color(0xFFC96442)
    val AccentOrangeHover = Color(0xFFD7714E)
    val AccentOrangeMuted = Color(0xFF8B4530)

    val MentionAccent = Color(0xFFE89B6B)
    val SlashAccent = Color(0xFFC96442)
    val LinkAccent = Color(0xFFE89B6B)

    val CodeText = Color(0xFFE89B6B)
    val CodeBackground = Color(0xFF1F1F1D)
    val CodeStroke = Color(0xFF44433F)

    val MenuSurface = Color(0xFF353532)
    val MenuHighlight = Color(0xFF45433E)

    val StreamingDot = Color(0xFFC96442)
}

internal val ClaudeColorScheme = darkColorScheme(
    primary = ClaudeColors.LinkAccent,
    background = ClaudeColors.Background,
    onBackground = ClaudeColors.TextPrimary,
    surface = ClaudeColors.Background,
    onSurface = ClaudeColors.TextPrimary,
    onSurfaceVariant = ClaudeColors.TextSecondary,
    surfaceContainer = ClaudeColors.CodeBackground,
    surfaceContainerHigh = ClaudeColors.CodeBackground,
    surfaceContainerHighest = ClaudeColors.CodeBackground,
    outline = ClaudeColors.BorderStrong,
    outlineVariant = ClaudeColors.Border,
)
