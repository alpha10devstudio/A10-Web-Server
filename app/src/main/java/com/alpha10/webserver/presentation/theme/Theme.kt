package com.alpha10.webserver.presentation.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.alpha10.webserver.domain.model.AppThemeMode

val A10BgDeep = Color(0xFF090E1A)
val A10NavContainer = Color(0xFF121A2C)
val A10NavActivePill = Color(0xFFE2E8F0)
val A10PrimaryBlue = Color(0xFF2563EB)
val A10AccentBlue = Color(0xFF3B82F6)
val A10SecondarySlate = A10BgDeep
val A10SurfaceSlate = Color(0xFF131C30)
val A10SurfaceElevated = Color(0xFF18243D)
val A10SurfaceBorder = Color(0xFF22304D)
val A10TextPrimary = Color(0xFFF8FAFC)
val A10TextSecondary = Color(0xFF94A3B8)
val A10SuccessGreen = Color(0xFF10B981)
val A10WarningAmber = Color(0xFFF59E0B)
val A10ErrorRed = Color(0xFFF43F5E)

private val A10DarkColorScheme = darkColorScheme(
    primary = A10PrimaryBlue,
    onPrimary = Color.White,
    secondary = A10AccentBlue,
    onSecondary = Color.White,
    background = A10BgDeep,
    onBackground = A10TextPrimary,
    surface = A10SurfaceSlate,
    onSurface = A10TextPrimary,
    surfaceVariant = A10SurfaceElevated,
    onSurfaceVariant = A10TextSecondary,
    outline = A10SurfaceBorder,
    error = A10ErrorRed,
    onError = Color.White
)

private val A10LightColorScheme = lightColorScheme(
    primary = A10PrimaryBlue,
    onPrimary = Color.White,
    secondary = A10AccentBlue,
    onSecondary = Color.White,
    background = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = A10ErrorRed,
    onError = Color.White
)

private val A10Typography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun A10WebServerTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) A10DarkColorScheme else A10LightColorScheme,
        typography = A10Typography,
        content = content
    )
}
