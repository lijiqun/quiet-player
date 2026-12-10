package com.quietplayer.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object QpColors {
    val BgParchment = Color(0xFFF7F3EB)
    val SurfaceIvory = Color(0xFFFFFDF9)
    val ContainerLinen = Color(0xFFEFE9DC)
    val DividerStroke = Color(0xFFE5DDD0)
    val ProgressTrack = Color(0xFFDFD6C7)

    val TextPrimary = Color(0xFF1E2430)
    val TextSecondary = Color(0xFF687082)

    val AccentInkBlue = Color(0xFF26467A)
    val AccentInkBlueDark = Color(0xFF1E2B4D)
    val AccentInkBlueTint = Color(0xFFE4ECF8)

    val AccentAmberGold = Color(0xFFC68B3C)
    val AccentAmberGoldLight = Color(0xFFE6C48A)
    val AccentAmberTint = Color(0xFFF6ECDB)

    val StatusMossGreen = Color(0xFF3E8E6E)
    val StatusCancelRed = Color(0xFFC24D4D)
}

private val QpLightColorScheme = lightColorScheme(
    primary = QpColors.AccentInkBlue,
    onPrimary = QpColors.SurfaceIvory,
    primaryContainer = QpColors.AccentInkBlueTint,
    onPrimaryContainer = QpColors.AccentInkBlue,
    secondary = QpColors.AccentAmberGold,
    onSecondary = QpColors.SurfaceIvory,
    background = QpColors.BgParchment,
    onBackground = QpColors.TextPrimary,
    surface = QpColors.SurfaceIvory,
    onSurface = QpColors.TextPrimary,
    surfaceVariant = QpColors.ContainerLinen,
    onSurfaceVariant = QpColors.TextSecondary,
    outline = QpColors.DividerStroke,
    error = QpColors.StatusCancelRed
)

private val QpTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        color = QpColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 28.sp,
        color = QpColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = QpColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = QpColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = QpColors.TextSecondary
    )
)

@Composable
fun QuietPlayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = QpLightColorScheme,
        typography = QpTypography,
        content = content
    )
}
