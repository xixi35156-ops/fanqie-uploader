package com.fanqie.uploader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val LavenderPrimary = Color(0xFF7C5CBF)
val LavenderLight = Color(0xFFEDE7F6)
val LavenderDark = Color(0xFFBFA8F2)
val SkyBlueSecondary = Color(0xFF4A90D9)
val SkyBlueContainer = Color(0xFFE3F2FD)
val MintSuccess = Color(0xFF2E7D5B)
val AmberWarning = Color(0xFFD9822B)
val RoseError = Color(0xFFC64343)

private val LightColors = lightColorScheme(
    primary = LavenderPrimary,
    onPrimary = Color.White,
    primaryContainer = LavenderLight,
    onPrimaryContainer = Color(0xFF3E2672),
    secondary = SkyBlueSecondary,
    onSecondary = Color.White,
    secondaryContainer = SkyBlueContainer,
    onSecondaryContainer = Color(0xFF154373),
    background = Color(0xFFF9F8FD),
    onBackground = Color(0xFF1F1B29),
    surface = Color.White,
    onSurface = Color(0xFF1F1B29),
    surfaceVariant = Color(0xFFF0EDF7),
    onSurfaceVariant = Color(0xFF5D576B),
    outline = Color(0xFFD7D1E6),
    error = RoseError,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = LavenderDark,
    onPrimary = Color(0xFF2A1854),
    primaryContainer = Color(0xFF433070),
    onPrimaryContainer = Color(0xFFEDE7F6),
    secondary = Color(0xFF8ABEF2),
    onSecondary = Color(0xFF0E2F54),
    secondaryContainer = Color(0xFF1E3A5C),
    onSecondaryContainer = Color(0xFFD6E9FC),
    background = Color(0xFF14121C),
    onBackground = Color(0xFFECE8F5),
    surface = Color(0xFF1D1A28),
    onSurface = Color(0xFFECE8F5),
    surfaceVariant = Color(0xFF2A2638),
    onSurfaceVariant = Color(0xFFB8B1C9),
    outline = Color(0xFF453F57),
    error = Color(0xFFF28B82),
    onError = Color(0xFF4A1212)
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun FanqieUploaderTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}
