package com.blindnavai.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

val LocalHighContrastMode = staticCompositionLocalOf { false }

private val LightColorScheme = lightColorScheme(
    primary = AccentBlue,
    onPrimary = PureWhiteBackground,
    primaryContainer = AccentBlueContainer,
    onPrimaryContainer = AccentBlueOnContainer,
    secondary = PrimaryTextBlack,
    onSecondary = PureWhiteBackground,
    secondaryContainer = SecondarySurfaceGrey,
    onSecondaryContainer = PrimaryTextBlack,
    error = EmergencyRedLight,
    onError = EmergencyOnRed,
    errorContainer = EmergencyRedContainerLight,
    onErrorContainer = EmergencyOnContainerLight,
    background = PureWhiteBackground,
    onBackground = PrimaryTextBlack,
    surface = PureWhiteSurface,
    onSurface = PrimaryTextBlack,
    surfaceVariant = SecondarySurfaceGrey,
    onSurfaceVariant = SecondaryTextGrey,
    outline = OutlineAccessible,
    outlineVariant = OutlineSubtle
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkAccentBlue,
    onPrimary = DarkOnAccentBlue,
    primaryContainer = DarkAccentContainer,
    onPrimaryContainer = DarkOnAccentContainer,
    secondary = DarkPrimaryText,
    onSecondary = DarkBackground,
    secondaryContainer = DarkSecondarySurface,
    onSecondaryContainer = DarkPrimaryText,
    error = EmergencyRedDark,
    onError = EmergencyOnRed,
    background = DarkBackground,
    onBackground = DarkPrimaryText,
    surface = DarkSurface,
    onSurface = DarkPrimaryText,
    surfaceVariant = DarkSecondarySurface,
    onSurfaceVariant = DarkSecondaryText,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant
)

private val HighContrastColorScheme = darkColorScheme(
    primary = HighContrastAccentBlue,
    onPrimary = HighContrastOnAccent,
    primaryContainer = HighContrastContainer,
    onPrimaryContainer = HighContrastPrimaryText,
    secondary = HighContrastPrimaryText,
    onSecondary = HighContrastBackground,
    secondaryContainer = HighContrastSecondarySurface,
    onSecondaryContainer = HighContrastPrimaryText,
    error = EmergencyRedLight,
    onError = EmergencyOnRed,
    background = HighContrastBackground,
    onBackground = HighContrastPrimaryText,
    surface = HighContrastSurface,
    onSurface = HighContrastPrimaryText,
    surfaceVariant = HighContrastSecondarySurface,
    onSurfaceVariant = HighContrastSecondaryText,
    outline = HighContrastOutline,
    outlineVariant = HighContrastOutline
)

private val BlindNavShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BlindNavTheme(
    darkCharcoalMode: Boolean = false,
    darkTheme: Boolean = isSystemInDarkTheme(),
    textScaleFactor: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        darkCharcoalMode -> HighContrastColorScheme
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    CompositionLocalProvider(LocalHighContrastMode provides darkCharcoalMode) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = createBlindNavTypography(textScaleFactor),
            shapes = BlindNavShapes,
            content = content
        )
    }
}
