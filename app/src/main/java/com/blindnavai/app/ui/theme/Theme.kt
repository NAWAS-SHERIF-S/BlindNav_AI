package com.blindnavai.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val WarmWhiteColorScheme = lightColorScheme(
    primary = CharcoalBlack,
    onPrimary = WarmWhiteBackground,
    primaryContainer = NeutralLightGrey,
    onPrimaryContainer = CharcoalBlack,
    secondary = CharcoalSecondary,
    onSecondary = WarmWhiteSurface,
    secondaryContainer = NeutralLightGrey,
    onSecondaryContainer = CharcoalBlack,
    error = EmergencyRedLight,
    onError = EmergencyOnRed,
    background = WarmWhiteBackground,
    onBackground = CharcoalBlack,
    surface = WarmWhiteSurface,
    onSurface = CharcoalBlack,
    surfaceVariant = NeutralLightGrey,
    onSurfaceVariant = NeutralTextGrey,
    outline = NeutralBorderGrey
)

private val CharcoalDarkColorScheme = darkColorScheme(
    primary = WarmWhiteText,
    onPrimary = CharcoalBackground,
    primaryContainer = CharcoalSurfaceVariant,
    onPrimaryContainer = WarmWhiteText,
    secondary = NeutralLightText,
    onSecondary = CharcoalBackground,
    secondaryContainer = CharcoalSurfaceVariant,
    onSecondaryContainer = WarmWhiteText,
    error = EmergencyRedDark,
    onError = EmergencyOnRed,
    background = CharcoalBackground,
    onBackground = WarmWhiteText,
    surface = CharcoalSurface,
    onSurface = WarmWhiteText,
    surfaceVariant = CharcoalSurfaceVariant,
    onSurfaceVariant = NeutralLightText,
    outline = CharcoalBorderGrey
)

@Composable
fun BlindNavTheme(
    darkCharcoalMode: Boolean = false,
    textScaleFactor: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkCharcoalMode) CharcoalDarkColorScheme else WarmWhiteColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = createBlindNavTypography(textScaleFactor),
        content = content
    )
}
