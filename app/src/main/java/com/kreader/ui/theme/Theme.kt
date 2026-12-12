package com.kreader.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Strictly monochrome palette. Every color is a neutral gray (R == G == B); there is no hue
 * anywhere in the app, including Material's normally colored roles (error, tertiary, tint…).
 */
private fun gray(v: Int): Color = Color(v, v, v)

/** Reader-specific colors that are not part of Material's scheme. */
@Immutable
data class ReaderColors(
    val paper: Color,
    val ink: Color,
    val secondaryInk: Color,
    val hairline: Color,
    val scrim: Color,
    val isDark: Boolean,
    /** Surfaces floating above the page (dialogs, menus, sheets): white in light mode, dark gray at night. */
    val raised: Color = paper,
)

val LocalReaderColors = staticCompositionLocalOf {
    ReaderColors(gray(255), gray(17), gray(110), gray(222), Color.Black.copy(alpha = 0.04f), false)
}

private fun lightScheme(highContrast: Boolean): ColorScheme {
    val ink = if (highContrast) gray(0) else gray(17)
    val muted = if (highContrast) gray(40) else gray(92)
    return lightColorScheme(
        primary = ink,
        onPrimary = gray(255),
        primaryContainer = gray(232),
        onPrimaryContainer = ink,
        inversePrimary = gray(200),
        secondary = gray(70),
        onSecondary = gray(255),
        secondaryContainer = gray(236),
        onSecondaryContainer = ink,
        tertiary = gray(70),
        onTertiary = gray(255),
        tertiaryContainer = gray(236),
        onTertiaryContainer = ink,
        background = gray(250),
        onBackground = ink,
        surface = gray(250),
        onSurface = ink,
        surfaceVariant = gray(238),
        onSurfaceVariant = muted,
        surfaceTint = gray(250),
        inverseSurface = gray(30),
        inverseOnSurface = gray(245),
        error = gray(0),
        onError = gray(255),
        errorContainer = gray(230),
        onErrorContainer = gray(0),
        outline = if (highContrast) gray(60) else gray(150),
        outlineVariant = if (highContrast) gray(120) else gray(220),
        scrim = gray(0),
        surfaceBright = gray(255),
        surfaceContainer = gray(244),
        surfaceContainerHigh = gray(239),
        surfaceContainerHighest = gray(233),
        surfaceContainerLow = gray(248),
        surfaceContainerLowest = gray(255),
        surfaceDim = gray(225),
    )
}

private fun darkScheme(highContrast: Boolean): ColorScheme {
    val ink = if (highContrast) gray(255) else gray(226)
    val muted = if (highContrast) gray(215) else gray(160)
    return darkColorScheme(
        primary = ink,
        onPrimary = gray(0),
        primaryContainer = gray(48),
        onPrimaryContainer = ink,
        inversePrimary = gray(60),
        secondary = gray(190),
        onSecondary = gray(0),
        secondaryContainer = gray(40),
        onSecondaryContainer = ink,
        tertiary = gray(190),
        onTertiary = gray(0),
        tertiaryContainer = gray(40),
        onTertiaryContainer = ink,
        background = gray(0),
        onBackground = ink,
        surface = gray(0),
        onSurface = ink,
        surfaceVariant = gray(30),
        onSurfaceVariant = muted,
        surfaceTint = gray(0),
        inverseSurface = gray(230),
        inverseOnSurface = gray(20),
        error = gray(255),
        onError = gray(0),
        errorContainer = gray(50),
        onErrorContainer = gray(255),
        outline = if (highContrast) gray(200) else gray(110),
        outlineVariant = if (highContrast) gray(130) else gray(50),
        scrim = gray(0),
        surfaceBright = gray(40),
        surfaceContainer = gray(16),
        surfaceContainerHigh = gray(24),
        surfaceContainerHighest = gray(32),
        surfaceContainerLow = gray(10),
        surfaceContainerLowest = gray(0),
        surfaceDim = gray(0),
    )
}

/** Material 3 "fixed" roles default to the baseline purple palette; neutralize them too. */
private fun ColorScheme.withNeutralFixedRoles(dark: Boolean): ColorScheme {
    val fixed = if (dark) gray(48) else gray(232)
    val fixedDim = if (dark) gray(36) else gray(214)
    val onFixed = if (dark) gray(235) else gray(17)
    val onFixedVariant = if (dark) gray(190) else gray(70)
    return copy(
        primaryFixed = fixed, primaryFixedDim = fixedDim, onPrimaryFixed = onFixed, onPrimaryFixedVariant = onFixedVariant,
        secondaryFixed = fixed, secondaryFixedDim = fixedDim, onSecondaryFixed = onFixed, onSecondaryFixedVariant = onFixedVariant,
        tertiaryFixed = fixed, tertiaryFixedDim = fixedDim, onTertiaryFixed = onFixed, onTertiaryFixedVariant = onFixedVariant,
    )
}

@Composable
fun KReaderTheme(
    dark: Boolean,
    highContrast: Boolean,
    content: @Composable () -> Unit,
) {
    val scheme = (if (dark) darkScheme(highContrast) else lightScheme(highContrast)).withNeutralFixedRoles(dark)
    val readerColors = if (dark) {
        ReaderColors(
            paper = gray(0),
            ink = if (highContrast) gray(255) else gray(222),
            secondaryInk = if (highContrast) gray(200) else gray(130),
            hairline = gray(48),
            scrim = Color.White.copy(alpha = 0.05f),
            isDark = true,
            raised = gray(28),
        )
    } else {
        ReaderColors(
            paper = gray(255),
            ink = if (highContrast) gray(0) else gray(17),
            secondaryInk = if (highContrast) gray(50) else gray(110),
            hairline = gray(222),
            scrim = Color.Black.copy(alpha = 0.04f),
            isDark = false,
        )
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalReaderColors provides readerColors) {
        MaterialTheme(colorScheme = scheme, typography = KReaderTypography, content = content)
    }
}
