package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val PipBotColorScheme =
  darkColorScheme(
    primary = ChampagneGold,
    onPrimary = ObsidianVisorBottom,
    primaryContainer = ChampagneGoldDeep,
    onPrimaryContainer = PearlWhiteHighlight,
    secondary = IceBlueGlow,
    onSecondary = ObsidianVisorBottom,
    background = MidnightGlassSurface,
    onBackground = WarmIvoryText,
    surface = MidnightGlassSurface,
    onSurface = WarmIvoryText,
    onSurfaceVariant = MutedSlateText,
    outline = MidnightBorder,
  )

@Composable
fun PipBotTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = PipBotColorScheme, typography = Typography, content = content)
}
