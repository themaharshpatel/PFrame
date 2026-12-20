package dev.maharshpatel.pframe.core.ui

import android.annotation.SuppressLint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration

/** Width class of the window (Material breakpoints, 600 and 840 dp). */
enum class WindowWidth {
    /** Below 600 dp: phones held upright. */
    Compact,

    /** 600 to 839 dp: phones on their side, small and upright tablets. */
    Medium,

    /** 840 dp and wider: the frame (about 1138 dp), tablets on their side. */
    Expanded,
}

/**
 * Size of the current window, for layouts and type sizes (phones and tablets, 2026-12-20).
 * Read it with [LocalWindowSize]; [PFrameTheme] provides it.
 *
 * @property width width class, for layouts (one column or two panes).
 * @property isPortrait the window is taller than it is wide.
 * @property isShort the window is less than [SHORT_DP] tall (a phone on its side).
 */
@Immutable
data class WindowSize(val width: WindowWidth, val isPortrait: Boolean, val isShort: Boolean = false) {

    /** True below [WindowWidth.Medium]: use one column. */
    val isCompact: Boolean get() = width == WindowWidth.Compact

    /** Class for text and control sizes: [width], but Compact when the window [isShort]. */
    val textClass: WindowWidth get() = if (isShort) WindowWidth.Compact else width

    /** Factories. */
    companion object {
        /** Compact below this width in dp. */
        const val MEDIUM_DP = 600

        /** Expanded from this width in dp. */
        const val EXPANDED_DP = 840

        /** Short below this height in dp (the frame is 711 dp tall). */
        const val SHORT_DP = 480

        /** The frame: 1138x711 dp, landscape. */
        val Frame = WindowSize(WindowWidth.Expanded, isPortrait = false)

        /** The window size for a window of [widthDp] by [heightDp]. */
        fun of(widthDp: Int, heightDp: Int): WindowSize = WindowSize(
            width = when {
                widthDp < MEDIUM_DP -> WindowWidth.Compact
                widthDp < EXPANDED_DP -> WindowWidth.Medium
                else -> WindowWidth.Expanded
            },
            isPortrait = heightDp > widthDp,
            isShort = heightDp < SHORT_DP,
        )
    }
}

/** The current [WindowSize]; [WindowSize.Frame] outside [PFrameTheme]. */
val LocalWindowSize = staticCompositionLocalOf { WindowSize.Frame }

/**
 * Reads the window size from the configuration. It changes on rotation and window resize,
 * and is right on the first frame (unlike the window container size, which starts at 0).
 */
@SuppressLint("ConfigurationScreenWidthHeight")
@Composable
fun currentWindowSize(): WindowSize {
    val configuration = LocalConfiguration.current
    val width = configuration.screenWidthDp
    val height = configuration.screenHeightDp
    return remember(width, height) { WindowSize.of(width, height) }
}
