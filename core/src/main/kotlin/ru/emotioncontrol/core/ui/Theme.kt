package ru.emotioncontrol.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp

enum class ThemeMode { SYSTEM, LIGHT, DARK }

// Интерфейс нейтральный: цвет несут только данные (группы эмоций).
private val Light = lightColorScheme(
    primary = Color(0xFF34403F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2E7E5),
    onPrimaryContainer = Color(0xFF1C2322),
    secondary = Color(0xFF55605E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E7E5),
    onSecondaryContainer = Color(0xFF1C2322),
    tertiary = Color(0xFF55605E),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF8F8F5),
    onBackground = Color(0xFF1C2120),
    surface = Color(0xFFF8F8F5),
    onSurface = Color(0xFF1C2120),
    surfaceVariant = Color(0xFFE9EBE7),
    onSurfaceVariant = Color(0xFF55605E),
    surfaceTint = Color(0xFFF8F8F5),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF0F1ED),
    surfaceContainerHigh = Color(0xFFEDEFEB),
    surfaceContainerHighest = Color(0xFFE6E9E5),
    outline = Color(0xFF7C8785),
    outlineVariant = Color(0xFFD3D8D5),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFD3DCDA),
    onPrimary = Color(0xFF1F2726),
    primaryContainer = Color(0xFF39423F),
    onPrimaryContainer = Color(0xFFE4EAE8),
    secondary = Color(0xFFB5C0BD),
    onSecondary = Color(0xFF1F2726),
    secondaryContainer = Color(0xFF39423F),
    onSecondaryContainer = Color(0xFFE4EAE8),
    tertiary = Color(0xFFB5C0BD),
    onTertiary = Color(0xFF1F2726),
    background = Color(0xFF141817),
    onBackground = Color(0xFFE3E7E5),
    surface = Color(0xFF141817),
    onSurface = Color(0xFFE3E7E5),
    surfaceVariant = Color(0xFF2E3533),
    onSurfaceVariant = Color(0xFFB0BAB7),
    surfaceTint = Color(0xFF141817),
    surfaceContainerLowest = Color(0xFF101312),
    surfaceContainerLow = Color(0xFF1D2221),
    surfaceContainer = Color(0xFF1D2221),
    surfaceContainerHigh = Color(0xFF262C2A),
    surfaceContainerHighest = Color(0xFF303735),
    outline = Color(0xFF8A9592),
    outlineVariant = Color(0xFF3D4643),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

/** Длинные слова при крупном шрифте переносятся по слогам, а не обрываются на любой букве. */
private fun TextStyle.hyphenated() = copy(hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph)

private val AppTypography = Typography().run {
    copy(
        headlineSmall = headlineSmall.hyphenated(),
        titleLarge = titleLarge.hyphenated(),
        titleMedium = titleMedium.hyphenated(),
        bodyLarge = bodyLarge.hyphenated(),
        bodyMedium = bodyMedium.hyphenated(),
        labelLarge = labelLarge.hyphenated(),
    )
}

@Composable
fun isDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun EmotionControlTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isDark(mode)) Dark else Light, shapes = AppShapes, typography = AppTypography, content = content)
}
