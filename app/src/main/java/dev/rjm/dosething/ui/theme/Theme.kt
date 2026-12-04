package dev.rjm.dosething.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The instrument panel: a fixed palette, dark on purpose.
 *
 * The app used to follow `isSystemInDarkTheme()`, which gave the light half of the day a light
 * reskin of the same teal. There is one look now: near-black ground, hairline rules, and colour
 * carried only by the clock state. Nothing here is chosen by the system.
 */
object Panel {
    /** Behind everything. */
    val Ground = Color(0xFF0A0C0D)

    /** Raised blocks: dials, sheets, the nav rail. */
    val Panel = Color(0xFF12171A)

    /** One step up from [Panel], for wells and chips. */
    val Well = Color(0xFF182024)

    /** Rules and dial tracks. Deliberately barely visible. */
    val Hairline = Color(0xFF232B30)

    /** Primary text. */
    val Ink = Color(0xFFF2F6F7)

    /** Secondary text, units, reasons. */
    val Dim = Color(0xFF8FA0A8)

    /** Clear — nothing active. */
    val Green = Color(0xFF37E08B)

    /** Open — you may go now. */
    val Amber = Color(0xFFFFB020)

    /** Past the window. */
    val Red = Color(0xFFFF5A3C)

    /** Stacked — still climbing. */
    val Violet = Color(0xFFA98BFF)

    /** Waiting — too soon. */
    val Cyan = Color(0xFF4FD8E8)
}

/** Times and amounts: monospace, tabular, so digits do not reflow while the clock ticks. */
val Tabular: TextStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum",
)

fun TextStyle.tabular(): TextStyle = copy(
    fontFamily = FontFamily.Monospace,
    fontFeatureSettings = "tnum",
)

private val Scheme = darkColorScheme(
    primary = Panel.Green,
    onPrimary = Panel.Ground,
    primaryContainer = Panel.Well,
    onPrimaryContainer = Panel.Green,
    secondary = Panel.Cyan,
    onSecondary = Panel.Ground,
    secondaryContainer = Panel.Well,
    onSecondaryContainer = Panel.Cyan,
    tertiary = Panel.Violet,
    onTertiary = Panel.Ground,
    error = Panel.Red,
    onError = Panel.Ground,
    errorContainer = Panel.Well,
    onErrorContainer = Panel.Red,
    background = Panel.Ground,
    onBackground = Panel.Ink,
    surface = Panel.Panel,
    onSurface = Panel.Ink,
    surfaceVariant = Panel.Well,
    onSurfaceVariant = Panel.Dim,
    surfaceContainerLowest = Panel.Ground,
    surfaceContainerLow = Panel.Panel,
    surfaceContainer = Panel.Panel,
    surfaceContainerHigh = Panel.Well,
    surfaceContainerHighest = Panel.Well,
    inverseSurface = Panel.Ink,
    inverseOnSurface = Panel.Ground,
    outline = Panel.Hairline,
    outlineVariant = Panel.Hairline,
    scrim = Color.Black,
)

/**
 * Numerals and labels are monospace; prose stays in the platform face. Labels are tracked out
 * and upper case, the way a labelled panel would be.
 */
private val PanelTypography = Typography().run {
    copy(
        displayLarge = displayLarge.tabular().copy(fontWeight = FontWeight.Medium, letterSpacing = (-2).sp),
        displayMedium = displayMedium.tabular().copy(fontWeight = FontWeight.Medium, letterSpacing = (-1).sp),
        displaySmall = displaySmall.tabular().copy(fontWeight = FontWeight.Medium),
        headlineLarge = headlineLarge.tabular().copy(fontWeight = FontWeight.Medium),
        headlineMedium = headlineMedium.tabular().copy(fontWeight = FontWeight.Medium),
        headlineSmall = headlineSmall.tabular().copy(fontWeight = FontWeight.Medium),
        titleLarge = titleLarge.tabular(),
        titleMedium = titleMedium.tabular(),
        titleSmall = titleSmall.tabular(),
        labelLarge = labelLarge.tabular().copy(letterSpacing = 1.2.sp, fontWeight = FontWeight.Medium),
        labelMedium = labelMedium.tabular().copy(letterSpacing = 1.2.sp),
        labelSmall = labelSmall.tabular().copy(letterSpacing = 1.sp),
    )
}

@Composable
fun DoseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = Scheme,
        typography = PanelTypography,
        content = content,
    )
}
