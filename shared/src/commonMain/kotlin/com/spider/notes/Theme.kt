package com.spider.notes

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

object Obsidian {
    val Background = Color(0xFF1E1E1E)
    val BackgroundSecondary = Color(0xFF262626)
    val Border = Color(0xFF363636)
    val Text = Color(0xFFDADADA)
    val TextBright = Color(0xFFFFFFFF)
    val TextMuted = Color(0xFFB3B3B3)
    val TextDim = Color(0xFF999999)
    val TextFaint = Color(0xFF8A8A8A)
    val Accent = Color(0xFF8257F0)
    val AccentText = Color(0xFFA68AF9)
    val CodeBackground = Color(0xFF2A2A2A)
}

@Composable
fun ObsidianTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Obsidian.Accent,
            onPrimary = Obsidian.TextBright,
            background = Obsidian.Background,
            onBackground = Obsidian.Text,
            surface = Obsidian.Background,
            onSurface = Obsidian.Text,
            surfaceVariant = Obsidian.BackgroundSecondary,
            onSurfaceVariant = Obsidian.TextMuted,
            outline = Obsidian.Border,
            outlineVariant = Obsidian.Border,
        ),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides Obsidian.Text,
            LocalTextSelectionColors provides TextSelectionColors(
                handleColor = Obsidian.Accent,
                backgroundColor = Obsidian.Accent.copy(alpha = 0.4f),
            ),
            content = content,
        )
    }
}
