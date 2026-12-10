package cl.pagosaldia.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Claro = lightColorScheme(
    primary = Color(0xFF1E6B5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5ECE5),
    onPrimaryContainer = Color(0xFF0B3A31),
    secondary = Color(0xFF4D635C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3ECE8),
    onSecondaryContainer = Color(0xFF1C2B27),
    tertiary = Color(0xFF9A5B13),
    background = Color(0xFFFAFAF8),
    onBackground = Color(0xFF1B1F1D),
    surface = Color(0xFFFAFAF8),
    onSurface = Color(0xFF1B1F1D),
    surfaceVariant = Color(0xFFEEF0ED),
    onSurfaceVariant = Color(0xFF5B625F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF3F4F1),
    surfaceContainer = Color(0xFFEEF0ED),
    surfaceContainerHigh = Color(0xFFE8EAE7),
    surfaceContainerHighest = Color(0xFFE2E4E1),
    outline = Color(0xFFBFC5C2),
    outlineVariant = Color(0xFFDDE1DE)
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFF8AD5C2),
    onPrimary = Color(0xFF003829),
    primaryContainer = Color(0xFF1E4F45),
    onPrimaryContainer = Color(0xFFD5ECE5),
    secondary = Color(0xFFB3CCC3),
    secondaryContainer = Color(0xFF2E3B37),
    onSecondaryContainer = Color(0xFFDDE8E3),
    tertiary = Color(0xFFF0B978),
    background = Color(0xFF121413),
    onBackground = Color(0xFFE1E3E0),
    surface = Color(0xFF121413),
    onSurface = Color(0xFFE1E3E0),
    surfaceVariant = Color(0xFF2A2E2C),
    onSurfaceVariant = Color(0xFFBEC6C2),
    surfaceContainerLowest = Color(0xFF0D0F0E),
    surfaceContainerLow = Color(0xFF1A1D1B),
    surfaceContainer = Color(0xFF1E2120),
    surfaceContainerHigh = Color(0xFF282B2A),
    surfaceContainerHighest = Color(0xFF333634),
    outline = Color(0xFF5E6663),
    outlineVariant = Color(0xFF3A3F3D)
)

@Composable
fun TemaPagos(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Oscuro else Claro,
        content = content
    )
}
