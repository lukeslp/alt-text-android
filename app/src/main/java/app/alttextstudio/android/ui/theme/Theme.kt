package app.alttextstudio.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Palette {
    val PaperLight = Color(0xFFF2F2F7)
    val SurfaceLight = Color(0xFFFFFFFF)
    val InkLight = Color(0xFF1C1C1E)
    val InkDimLight = Color(0xFF54545A)
    val AccentLight = Color(0xFFB81438)
    val HeuristicLight = Color(0xFFFF8A3D)
    val Sage = Color(0xFF34C759)

    val PaperDark = Color(0xFF000000)
    val SurfaceDark = Color(0xFF1C1C1E)
    val InkDark = Color(0xFFF2F2F7)
    val InkDimDark = Color(0xFFAEAEB2)
    val AccentDark = Color(0xFFFF8AA0)
    val HeuristicDark = Color(0xFFFFAA6B)
}

private val LightColors = lightColorScheme(
    primary = Palette.AccentLight,
    onPrimary = Color.White,
    secondary = Palette.HeuristicLight,
    background = Palette.PaperLight,
    surface = Palette.SurfaceLight,
    onBackground = Palette.InkLight,
    onSurface = Palette.InkLight,
    onSurfaceVariant = Palette.InkDimLight,
)

private val DarkColors = darkColorScheme(
    primary = Palette.AccentDark,
    onPrimary = Color.White,
    secondary = Palette.HeuristicDark,
    background = Palette.PaperDark,
    surface = Palette.SurfaceDark,
    onBackground = Palette.InkDark,
    onSurface = Palette.InkDark,
    onSurfaceVariant = Palette.InkDimDark,
)

@Composable
fun AltTextTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content,
    )
}
