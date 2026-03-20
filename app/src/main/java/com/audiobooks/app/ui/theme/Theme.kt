package com.audiobooks.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val AmberLight = Color(0xFFB8860B)
private val AmberDark = Color(0xFFD4A84B)
private val TealLight = Color(0xFF0D7377)
private val TealDark = Color(0xFF14A3A8)
private val Cream = Color(0xFFF5F0E6)
private val WarmGray = Color(0xFF3D3A35)
private val SurfaceLight = Color(0xFFFFFBF7)
private val SurfaceDark = Color(0xFF1A1915)
private val CardLight = Color(0xFFF0EBE0)
private val CardDark = Color(0xFF252320)

private val DarkColorScheme = darkColorScheme(
    primary = AmberDark,
    onPrimary = Color(0xFF2C2800),
    primaryContainer = Color(0xFF4A3F00),
    onPrimaryContainer = Color(0xFFFFE082),
    secondary = TealDark,
    onSecondary = Color(0xFF003738),
    secondaryContainer = Color(0xFF004F51),
    onSecondaryContainer = Color(0xFF6FF7F9),
    tertiary = Color(0xFFE8B86D),
    background = SurfaceDark,
    onBackground = Color(0xFFE8E4DD),
    surface = SurfaceDark,
    onSurface = Color(0xFFE8E4DD),
    surfaceVariant = CardDark,
    onSurfaceVariant = Color(0xFFC9C5BC),
    outline = Color(0xFF939089),
    outlineVariant = Color(0xFF44423C),
)

private val LightColorScheme = lightColorScheme(
    primary = AmberLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE8A8),
    onPrimaryContainer = Color(0xFF2C2800),
    secondary = TealLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFB2EBEC),
    onSecondaryContainer = Color(0xFF002022),
    tertiary = Color(0xFF7A5A00),
    background = Cream,
    onBackground = WarmGray,
    surface = SurfaceLight,
    onSurface = WarmGray,
    surfaceVariant = CardLight,
    onSurfaceVariant = Color(0xFF4A4742),
    outline = Color(0xFF7A776E),
    outlineVariant = Color(0xFFD9D5CA),
)

private val Typography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.5.sp,
    ),
)

@Composable
fun AudiobooksTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
