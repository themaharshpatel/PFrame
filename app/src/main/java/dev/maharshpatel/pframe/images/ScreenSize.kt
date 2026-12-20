package dev.maharshpatel.pframe.images

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager

/**
 * A size in pixels.
 *
 * @property width width in px.
 * @property height height in px.
 */
data class PixelSize(val width: Int, val height: Int) {
    override fun toString(): String = "${width}x$height"
}

/**
 * The screen size in pixels in the current orientation (phones and tablets, 2026-12-20): the
 * slideshow is full-bleed, so this is the largest the sharp photo is ever drawn, and F04
 * never decodes it larger (NFR-3). Read on every request, so a rotation loads at the new
 * size. On the frame it is 1280x800.
 *
 * Android 11+: the window manager's maximum window bounds (the display area of the app).
 * Android 10 (the frame): the default display's real size, bars included.
 */
class DisplayScreenSize(context: Context) : () -> PixelSize {
    private val app = context.applicationContext

    override fun invoke(): PixelSize {
        val size = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = app.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            PixelSize(bounds.width(), bounds.height())
        } else {
            realSizeBefore30()
        }
        return if (size.width > 0 && size.height > 0) size else FALLBACK
    }

    @Suppress("DEPRECATION")
    private fun realSizeBefore30(): PixelSize {
        val display = app.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
            ?: return FALLBACK
        val metrics = DisplayMetrics()
        display.getRealMetrics(metrics)
        return PixelSize(metrics.widthPixels, metrics.heightPixels)
    }

    /** Fallback. */
    companion object {
        /** The frame's screen, used if the display cannot be read. */
        val FALLBACK = PixelSize(1280, 800)
    }
}
