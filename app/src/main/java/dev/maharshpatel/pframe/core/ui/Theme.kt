package dev.maharshpatel.pframe.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** PFrame colours: dark only, the frame hangs on a wall and must not glow. */
object PFrameColors {
    /** Accent. */
    val Primary = Color(0xFF8AB4F8)

    /** Text on [Primary]. */
    val OnPrimary = Color(0xFF0B1E3A)

    /** Screen background. */
    val Background = Color(0xFF000000)

    /** Panels and cards. */
    val Surface = Color(0xFF121212)

    /** Raised panels. */
    val SurfaceVariant = Color(0xFF242424)

    /** Main text. */
    val OnSurface = Color(0xFFEDEDED)

    /** Secondary text. */
    val OnSurfaceVariant = Color(0xFFB0B0B0)

    /** Warnings such as "No photos match" (F10). */
    val Amber = Color(0xFFFFB300)

    /** Errors. */
    val Error = Color(0xFFFF6E6E)
}

private val colorScheme = darkColorScheme(
    primary = PFrameColors.Primary,
    onPrimary = PFrameColors.OnPrimary,
    background = PFrameColors.Background,
    onBackground = PFrameColors.OnSurface,
    surface = PFrameColors.Surface,
    onSurface = PFrameColors.OnSurface,
    surfaceVariant = PFrameColors.SurfaceVariant,
    onSurfaceVariant = PFrameColors.OnSurfaceVariant,
    error = PFrameColors.Error,
)

/**
 * Typography for a 1280x800 screen at 180 dpi (about 1138x711 dp), read from a few metres
 * away: used when the window is Expanded (the frame, tablets on their side). Body text is at
 * least 20 sp on settings screens (F00 section 8). Overlay sizes are set by F06, not here.
 */
val PFrameTypography = Typography(
    displayLarge = TextStyle(fontSize = 64.sp, lineHeight = 72.sp, fontWeight = FontWeight.Light),
    headlineLarge = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Normal),
    headlineMedium = TextStyle(fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.Normal),
    headlineSmall = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Normal),
    titleLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 22.sp, lineHeight = 30.sp),
    bodyMedium = TextStyle(fontSize = 20.sp, lineHeight = 28.sp),
    bodySmall = TextStyle(fontSize = 18.sp, lineHeight = 24.sp),
    labelLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
)

/** Typography for Medium windows (upright tablets, large phones on their side). */
val PFrameTypographyMedium = Typography(
    displayLarge = TextStyle(fontSize = 56.sp, lineHeight = 64.sp, fontWeight = FontWeight.Light),
    headlineLarge = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Normal),
    headlineMedium = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Normal),
    headlineSmall = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Normal),
    titleLarge = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp),
    bodyMedium = TextStyle(fontSize = 18.sp, lineHeight = 26.sp),
    bodySmall = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
)

/** Typography for Compact or short windows (phones). Settings body text is at least 16 sp. */
val PFrameTypographyCompact = Typography(
    displayLarge = TextStyle(fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.Light),
    headlineLarge = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Normal),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Normal),
    headlineSmall = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.Normal),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

/** Typography for [WindowSize.textClass]. */
fun typographyFor(windowSize: WindowSize): Typography = when (windowSize.textClass) {
    WindowWidth.Compact -> PFrameTypographyCompact
    WindowWidth.Medium -> PFrameTypographyMedium
    WindowWidth.Expanded -> PFrameTypography
}

/**
 * PFrame's Material 3 theme. Wrap every screen and preview in it. Provides [LocalWindowSize]
 * and picks the typography by window size; on the frame (Expanded) it is [PFrameTypography].
 *
 * @param windowSize defaults to the current window's size.
 */
@Composable
fun PFrameTheme(windowSize: WindowSize = currentWindowSize(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalWindowSize provides windowSize) {
        MaterialTheme(colorScheme = colorScheme, typography = typographyFor(windowSize), content = content)
    }
}
