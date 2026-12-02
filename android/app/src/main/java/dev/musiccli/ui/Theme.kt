package dev.musiccli.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFF7CF5C2)
val Accent2 = Color(0xFFB18CFF)
val Background = Color(0xFF0B0D10)
val Surface = Color(0xFF15181D)
val SurfaceHigh = Color(0xFF1E2229)
val Muted = Color(0xFF8A93A0)

@Composable
fun MusicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color(0xFF00382A),
            secondary = Accent2,
            background = Background,
            onBackground = Color(0xFFE8ECF1),
            surface = Surface,
            onSurface = Color(0xFFE8ECF1),
            surfaceVariant = SurfaceHigh,
            onSurfaceVariant = Muted,
            surfaceContainer = Surface,
            surfaceContainerHigh = SurfaceHigh,
            surfaceContainerHighest = SurfaceHigh,
        ),
        content = content,
    )
}
