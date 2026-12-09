package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = MuCrimson,
    onPrimary = Color.White,
    primaryContainer = MuCrimsonContainerDark,
    onPrimaryContainer = MuOnCrimsonContainerDark,
    secondary = MuFocusTeal,
    onSecondary = Color(0xFF00201C),
    secondaryContainer = MuFocusTealContainerDark,
    onSecondaryContainer = MuOnFocusTealContainerDark,
    tertiary = MuAmberGold,
    onTertiary = Color(0xFF281800),
    background = MuObsidian,
    onBackground = MuTextPrimaryDark,
    surface = MuSurfaceDark,
    onSurface = MuTextPrimaryDark,
    surfaceVariant = MuSurfaceElevatedDark,
    onSurfaceVariant = MuTextSecondaryDark,
    surfaceContainerLow = MuSurfaceDark,
    surfaceContainer = MuSurfaceElevatedDark,
    surfaceContainerHigh = MuSurfaceHighestDark,
    outline = MuOutlineDark,
    outlineVariant = MuOutlineDark
)

private val LightColorScheme = lightColorScheme(
    primary = MuCrimson,
    onPrimary = Color.White,
    primaryContainer = MuCrimsonContainerLight,
    onPrimaryContainer = MuOnCrimsonContainerLight,
    secondary = Color(0xFF00897B),
    onSecondary = Color.White,
    secondaryContainer = MuFocusTealContainerLight,
    onSecondaryContainer = MuOnFocusTealContainerLight,
    tertiary = Color(0xFFB26A00),
    onTertiary = Color.White,
    background = MuPorcelain,
    onBackground = MuTextPrimaryLight,
    surface = MuSurfaceLight,
    onSurface = MuTextPrimaryLight,
    surfaceVariant = MuSurfaceElevatedLight,
    onSurfaceVariant = MuTextSecondaryLight,
    surfaceContainerLow = MuSurfaceLight,
    surfaceContainer = MuSurfaceElevatedLight,
    surfaceContainerHigh = Color(0xFFE7EAF2),
    outline = MuOutlineLight,
    outlineVariant = MuOutlineLight
)

val MuShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MuTubeTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = MuShapes,
        content = content
    )
}
