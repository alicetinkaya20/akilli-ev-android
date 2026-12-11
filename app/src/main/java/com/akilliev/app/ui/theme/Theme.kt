package com.akilliev.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.akilliev.app.model.ThemeMode
import java.util.Calendar

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4FA3FF),
    onPrimary = Color(0xFF061A30),
    primaryContainer = Color(0xFF153457),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFF7BE0B0),
    onSecondary = Color(0xFF07261A),
    secondaryContainer = Color(0xFF163D2E),
    onSecondaryContainer = Color(0xFFD2F8E4),
    tertiary = Color(0xFF8AB4F8),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFECEFF4),
    surface = Color(0xFF151820),
    onSurface = Color(0xFFECEFF4),
    surfaceVariant = Color(0xFF1E232D),
    onSurfaceVariant = Color(0xFFA7B1C2),
    outline = Color(0xFF323A4A),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0707),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1A73E8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6E9FF),
    onPrimaryContainer = Color(0xFF061A30),
    secondary = Color(0xFF1E8E68),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD2F8E4),
    onSecondaryContainer = Color(0xFF07261A),
    background = Color(0xFFF4F7FB),
    onBackground = Color(0xFF141820),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141820),
    surfaceVariant = Color(0xFFE7EDF6),
    onSurfaceVariant = Color(0xFF4A5568),
    outline = Color(0xFFC4CFDF),
    error = Color(0xFFD93025),
    onError = Color(0xFFFFFFFF),
)

@Composable
fun AkilliEvTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO_NIGHT -> {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            hour >= 20 || hour < 7
        }
    }
    MaterialTheme(colorScheme = if (useDark) DarkColors else LightColors, content = content)
}
