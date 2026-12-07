package io.github.sophanitkeo.editingapp.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sophanitkeo.editingapp.core.model.Rgba

/** Brand colors, shared with the core's defaults so overlays and the UI match. */
object BrandColors {
    val Volt = Rgba.VOLT.toColor()
    val SignalOrange = Rgba.SIGNAL_ORANGE.toColor()
    val CourtBlue = Rgba.COURT_BLUE.toColor()
    val Night = Rgba.NIGHT.toColor()
}

fun Rgba.toColor(): Color = Color(argb)

fun Color.toRgba(): Rgba = Rgba(
    (alpha * 255 + 0.5f).toInt() shl 24 or
        ((red * 255 + 0.5f).toInt() shl 16) or
        ((green * 255 + 0.5f).toInt() shl 8) or
        (blue * 255 + 0.5f).toInt(),
)

// A dark "broadcast" palette: night-blue surfaces, volt-green actions, signal-orange highlights.
private val BroadcastColors = darkColorScheme(
    primary = BrandColors.Volt,
    onPrimary = Color(0xFF151C02),
    primaryContainer = Color(0xFF2E3D0A),
    onPrimaryContainer = Color(0xFFE3FFA0),
    inversePrimary = Color(0xFF4B6400),
    secondary = BrandColors.SignalOrange,
    onSecondary = Color(0xFF2B0E00),
    secondaryContainer = Color(0xFF5A2408),
    onSecondaryContainer = Color(0xFFFFDBCC),
    tertiary = Color(0xFF7DB2FF),
    onTertiary = Color(0xFF002F65),
    tertiaryContainer = Color(0xFF0D3F80),
    onTertiaryContainer = Color(0xFFD6E3FF),
    background = BrandColors.Night,
    onBackground = Color(0xFFE6E8EC),
    surface = BrandColors.Night,
    onSurface = Color(0xFFE6E8EC),
    surfaceVariant = Color(0xFF242B35),
    onSurfaceVariant = Color(0xFFA9B2BE),
    surfaceTint = BrandColors.Volt,
    inverseSurface = Color(0xFFE6E8EC),
    inverseOnSurface = Color(0xFF1A1F26),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3B0006),
    errorContainer = Color(0xFF6E0E16),
    onErrorContainer = Color(0xFFFFDAD8),
    outline = Color(0xFF46505D),
    outlineVariant = Color(0xFF2B323C),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF2C333D),
    surfaceDim = BrandColors.Night,
    surfaceContainerLowest = Color(0xFF090B0F),
    surfaceContainerLow = Color(0xFF12161C),
    surfaceContainer = Color(0xFF161B22),
    surfaceContainerHigh = Color(0xFF1C222A),
    surfaceContainerHighest = Color(0xFF242B35),
)

private val BaseTypography = Typography()

private val BroadcastTypography = BaseTypography.copy(
    displaySmall = BaseTypography.displaySmall.copy(fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
    headlineLarge = BaseTypography.headlineLarge.copy(fontWeight = FontWeight.Black),
    headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmall = BaseTypography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.Bold),
    labelLarge = BaseTypography.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
)

private val BroadcastShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** The app is always dark: footage looks best on dark surroundings, like in a broadcast truck. */
@Composable
fun EditingAppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BroadcastColors,
        typography = BroadcastTypography,
        shapes = BroadcastShapes,
        content = content,
    )
}
