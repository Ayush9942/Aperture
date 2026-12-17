package com.aperture.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object ApertureColors {
    val PureBlack = Color(0xFF000000)
    val SurfaceDark = Color(0xFF0A0A0A)
    val Charcoal = Color(0xFF141416)
    val CharcoalElevated = Color(0xFF1C1C1F)
    val GlassSurface = Color(0xCC111113)
    val GlassBorder = Color(0x1FFFFFFF)
    val GlassBorderSubtle = Color(0x14FFFFFF)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFFA1A1AA)
    val TextTertiary = Color(0xFF71717A)
    val AccentWhite = Color(0xFFF5F5F7)
    val ErrorRed = Color(0xFFE5484D)
    val RatingGold = Color(0xFFE5B84B)
}

private val ApertureDarkColorScheme = darkColorScheme(
    primary = ApertureColors.AccentWhite,
    onPrimary = ApertureColors.PureBlack,
    primaryContainer = ApertureColors.CharcoalElevated,
    onPrimaryContainer = ApertureColors.TextPrimary,
    secondary = Color(0xFFD4D4D8),
    onSecondary = ApertureColors.PureBlack,
    secondaryContainer = ApertureColors.Charcoal,
    onSecondaryContainer = ApertureColors.TextPrimary,
    background = ApertureColors.PureBlack,
    onBackground = ApertureColors.TextPrimary,
    surface = ApertureColors.SurfaceDark,
    onSurface = ApertureColors.TextPrimary,
    surfaceVariant = ApertureColors.Charcoal,
    onSurfaceVariant = ApertureColors.TextSecondary,
    outline = ApertureColors.GlassBorder,
    outlineVariant = ApertureColors.GlassBorderSubtle,
    error = ApertureColors.ErrorRed,
    onError = ApertureColors.TextPrimary,
)

private val ApertureTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 14.sp,
    ),
)

private val ApertureShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun ApertureTheme(
    amoledBlack: Boolean = true,
    content: @Composable () -> Unit,
) {
    val scheme = if (amoledBlack) {
        ApertureDarkColorScheme
    } else {
        ApertureDarkColorScheme.copy(
            background = Color(0xFF0A0A0C),
            surface = Color(0xFF121215),
        )
    }
    MaterialTheme(
        colorScheme = scheme,
        typography = ApertureTypography,
        shapes = ApertureShapes,
        content = content,
    )
}
