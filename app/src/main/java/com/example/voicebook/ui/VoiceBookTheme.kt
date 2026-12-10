package com.example.voicebook.ui

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily

private val Ink = Color(0xFF141510)
val AntiqueGold = Color(0xFFDFC38D)
private val GoldColors = darkColorScheme(
    primary = AntiqueGold, onPrimary = Color(0xFF30230D),
    primaryContainer = Color(0xFF333226), onPrimaryContainer = AntiqueGold,
    secondary = Color(0xFFCABD9F), onSecondary = Color(0xFF302A20),
    secondaryContainer = Color(0xFF282920), onSecondaryContainer = Color(0xFFF0EEE5),
    tertiary = AntiqueGold, tertiaryContainer = Color(0xFF333226),
    background = Ink, onBackground = Color(0xFFF0EEE5),
    surface = Ink, onSurface = Color(0xFFF0EEE5),
    surfaceVariant = Color(0xFF282920), onSurfaceVariant = Color(0xFFB5B4A5),
    surfaceContainer = Color(0xFF20211B), surfaceContainerHigh = Color(0xFF282920),
    surfaceContainerLow = Color(0xFF1A1B16), outline = Color(0xFF747666),
    outlineVariant = Color(0xFF3C3E32), error = Color(0xFFFFB4AB)
)

@Composable fun VoiceBookTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(colorScheme = GoldColors, typography = base.copy(
        headlineLarge = base.headlineLarge.copy(fontFamily = FontFamily.Serif),
        headlineMedium = base.headlineMedium.copy(fontFamily = FontFamily.Serif),
        titleLarge = base.titleLarge.copy(fontFamily = FontFamily.Serif)
    ), content = content)
}
