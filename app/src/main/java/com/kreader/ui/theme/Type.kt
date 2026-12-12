package com.kreader.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Serif for titles (bookish feel), the system sans for small UI labels (legibility). */
val SerifFamily = FontFamily.Serif

private val base = Typography()

val KReaderTypography = Typography(
    displaySmall = base.displaySmall.copy(fontFamily = SerifFamily, fontWeight = FontWeight.Normal),
    headlineLarge = base.headlineLarge.copy(fontFamily = SerifFamily, fontWeight = FontWeight.Normal),
    headlineMedium = base.headlineMedium.copy(fontFamily = SerifFamily, fontWeight = FontWeight.Normal),
    headlineSmall = base.headlineSmall.copy(fontFamily = SerifFamily, fontWeight = FontWeight.Normal),
    titleLarge = base.titleLarge.copy(fontFamily = SerifFamily, fontWeight = FontWeight.Normal),
    titleMedium = base.titleMedium.copy(fontFamily = SerifFamily, fontWeight = FontWeight.Medium),
    titleSmall = base.titleSmall,
    bodyLarge = base.bodyLarge.copy(fontFamily = SerifFamily, fontSize = 17.sp, lineHeight = 26.sp),
    bodyMedium = base.bodyMedium,
    bodySmall = base.bodySmall,
    labelLarge = base.labelLarge.copy(letterSpacing = 0.3.sp),
    labelMedium = base.labelMedium.copy(letterSpacing = 0.6.sp),
    labelSmall = base.labelSmall.copy(letterSpacing = 0.8.sp),
)

val PageNumberStyle = TextStyle(fontSize = 12.sp, letterSpacing = 0.5.sp)
