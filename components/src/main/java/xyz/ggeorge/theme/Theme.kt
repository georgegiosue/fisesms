package xyz.ggeorge.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = SignalColors.Flame,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE4FF),
    onPrimaryContainer = Color(0xFF0A1E66),
    secondary = Color(0xFF3F4B6B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE4FF),
    onSecondaryContainer = Color(0xFF0A1E66),
    tertiary = SignalColors.Caution,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE6A3),
    onTertiaryContainer = Color(0xFF2E1B00),
    error = SignalColors.Stop,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF7F9FC),
    onBackground = SignalColors.Ink,
    surface = Color(0xFFF7F9FC),
    onSurface = SignalColors.Ink,
    surfaceVariant = Color(0xFFE3E8F1),
    onSurfaceVariant = Color(0xFF465069),
    outline = Color(0xFF6E7890),
    outlineVariant = Color(0xFFC9D0DD),
    inverseSurface = Color(0xFF262D42),
    inverseOnSurface = Color(0xFFEFF2F8),
    inversePrimary = Color(0xFF9DB4FF),
    surfaceTint = SignalColors.Flame,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF2F5FA),
    surfaceContainer = Color(0xFFEDF1F7),
    surfaceContainerHigh = Color(0xFFE6EBF3),
    surfaceContainerHighest = Color(0xFFDFE5EE),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DB4FF),
    onPrimary = Color(0xFF0A1E66),
    primaryContainer = Color(0xFF2A44A0),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFFB9C3DA),
    onSecondary = Color(0xFF1F2A44),
    secondaryContainer = Color(0xFF2A44A0),
    onSecondaryContainer = Color(0xFFDCE4FF),
    tertiary = SignalColors.CautionOnDark,
    onTertiary = Color(0xFF2E1B00),
    tertiaryContainer = Color(0xFF5C3A00),
    onTertiaryContainer = Color(0xFFFFE6A3),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF101729),
    onBackground = Color(0xFFE8ECF6),
    surface = Color(0xFF101729),
    onSurface = Color(0xFFE8ECF6),
    surfaceVariant = Color(0xFF2A3450),
    onSurfaceVariant = Color(0xFFB9C3DA),
    outline = Color(0xFF8390AD),
    outlineVariant = Color(0xFF35405E),
    inverseSurface = Color(0xFFE8ECF6),
    inverseOnSurface = Color(0xFF1F2A44),
    inversePrimary = SignalColors.Flame,
    surfaceTint = Color(0xFF9DB4FF),
    surfaceContainerLowest = Color(0xFF0B111F),
    surfaceContainerLow = Color(0xFF131B2F),
    surfaceContainer = Color(0xFF172036),
    surfaceContainerHigh = Color(0xFF1F2A44),
    surfaceContainerHighest = Color(0xFF283453),
)

/** Sin colores dinámicos: aquí el color informa, y no debe depender del fondo de pantalla. */
@Composable
fun FisesmsTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content
    )
}
