package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import com.example.platform.preferences.StudioThemeMode

val LocalStudioColors = staticCompositionLocalOf { CrispLightExtended }

val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun PocketForgeTheme(
    themeMode: StudioThemeMode = StudioThemeMode.CRISP_LIGHT,
    content: @Composable () -> Unit
) {
    val (colorScheme, extendedColors) = when (themeMode) {
        StudioThemeMode.CRISP_LIGHT -> CrispLightScheme to CrispLightExtended
        StudioThemeMode.GEEK_DARK -> GeekDarkScheme to GeekDarkExtended
        StudioThemeMode.MIDNIGHT_BLUE -> MidnightBlueScheme to MidnightBlueExtended
    }

    CompositionLocalProvider(LocalStudioColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = StudioTypography,
            shapes = StudioShapes,
            content = content
        )
    }
}
