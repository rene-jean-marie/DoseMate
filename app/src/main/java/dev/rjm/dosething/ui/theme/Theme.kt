package dev.rjm.dosething.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Dark = darkColorScheme(
    background = Color(0xFF0E1113),
    surface = Color(0xFF16191C),
    surfaceVariant = Color(0xFF1F2428),
    onBackground = Color(0xFFE8ECEE),
    onSurface = Color(0xFFE8ECEE),
    onSurfaceVariant = Color(0xFFA9B4BA),
    primary = Color(0xFF5FD3C6),
    onPrimary = Color(0xFF04211E),
    outline = Color(0xFF354046),
)

private val Light = lightColorScheme(
    background = Color(0xFFF6F8F8),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEDF1F2),
    onBackground = Color(0xFF11181B),
    onSurface = Color(0xFF11181B),
    onSurfaceVariant = Color(0xFF48585E),
    primary = Color(0xFF0F7C71),
    onPrimary = Color(0xFFFFFFFF),
    outline = Color(0xFFC3CED1),
)

@Composable
fun DoseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        content = content,
    )
}
