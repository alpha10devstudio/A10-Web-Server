package com.alpha10.webserver.presentation.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val A10PrimaryBlue = Color(0xFF2563EB)
val A10SecondarySlate = Color(0xFF0F172A)
val A10SurfaceSlate = Color(0xFF1E293B)
val A10SurfaceBorder = Color(0xFF334155)
val A10TextPrimary = Color(0xFFF8FAFC)
val A10TextSecondary = Color(0xFF94A3B8)
val A10SuccessGreen = Color(0xFF22C55E)
val A10WarningAmber = Color(0xFFF59E0B)
val A10ErrorRed = Color(0xFFEF4444)

private val A10DarkColorScheme = darkColorScheme(
    primary = A10PrimaryBlue,
    onPrimary = Color.White,
    secondary = Color(0xFF3B82F6),
    onSecondary = Color.White,
    background = A10SecondarySlate,
    onBackground = A10TextPrimary,
    surface = A10SurfaceSlate,
    onSurface = A10TextPrimary,
    surfaceVariant = Color(0xFF172033),
    onSurfaceVariant = A10TextSecondary,
    outline = A10SurfaceBorder,
    error = A10ErrorRed,
    onError = Color.White
)

private val A10Typography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp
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
fun A10WebServerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = A10DarkColorScheme,
        typography = A10Typography,
        content = content
    )
}
