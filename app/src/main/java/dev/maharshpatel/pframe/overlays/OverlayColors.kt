package dev.maharshpatel.pframe.overlays

import dev.maharshpatel.pframe.core.model.OverlayStyle
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * An sRGB colour with channels in 0..1. Plain floats so the colour rules below stay pure and
 * JVM tested; the composables turn it into a Compose `Color`.
 */
data class Rgb(val r: Float, val g: Float, val b: Float) {

    /** Packed opaque ARGB. */
    fun toArgb(): Int =
        (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)

    /** Each channel times [factor], clamped to 0..1. */
    fun scaled(factor: Float): Rgb =
        Rgb((r * factor).coerceIn(0f, 1f), (g * factor).coerceIn(0f, 1f), (b * factor).coerceIn(0f, 1f))

    companion object {
        /** White. */
        val White = Rgb(1f, 1f, 1f)

        /** Pure black, the last fallback on bright areas. */
        val Black = Rgb(0f, 0f, 0f)

        /** Near-black (#141414), the fallback on bright areas before pure black. */
        val NearBlack = fromArgb(0xFF141414.toInt())

        /** From packed ARGB; alpha is ignored. */
        fun fromArgb(argb: Int): Rgb = Rgb(
            ((argb shr 16) and 0xFF) / 255f,
            ((argb shr 8) and 0xFF) / 255f,
            (argb and 0xFF) / 255f,
        )

        private fun channel(v: Float): Int = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    }
}

/**
 * The colour of an area of the photo.
 *
 * @property mean average colour.
 * @property hue main hue in degrees 0..360, chroma weighted; meaningless when [chroma] is ~0.
 * @property chroma how colourful the area is, 0 (grey) to 1.
 */
data class AreaColor(val mean: Rgb, val hue: Float, val chroma: Float)

/**
 * Overlay ink: text (and icon) colour plus the colour of its shadow layers.
 *
 * @property text text and icon colour.
 * @property shadow shadow colour; the layers multiply its alpha by their own.
 * @property shadowAlpha alpha of [shadow] before the layers' own alpha.
 */
data class OverlayInk(val text: Rgb, val shadow: Rgb, val shadowAlpha: Float) {
    companion object {
        /** White text, dark shadow: the White setting, and Auto without a background. */
        val White = OverlayInk(Rgb.White, Rgb.Black, 1f)
    }
}

/**
 * Pure colour rules of Auto text colour (cosmetic pass, 2026-12-20): sample the blurred
 * background under a block, then pick a pastel of its hue that keeps [MIN_CONTRAST].
 */
object OverlayColors {

    /** WCAG AA contrast for normal text. */
    const val MIN_CONTRAST = 4.5f

    /** F04 darkens the background bitmap by this (`BlurTransformation.DIM`). */
    const val BACKGROUND_DIM = 0.75f

    /** Solid panel: black at 45 % alpha, so the photo shows at 55 %. */
    const val SOLID_PANEL_KEEP = 0.55f

    /** Blur panel: black at 30 % alpha over the (already dimmed) blurred bitmap. */
    const val BLUR_PANEL_KEEP = 0.7f

    /** Below this chroma the area is treated as grey and the pastel is neutral. */
    private const val GREY_CHROMA = 0.06f

    /** Shadow alpha of the light shadow behind deep text on bright areas. */
    private const val LIGHT_SHADOW_ALPHA = 0.75f

    /** WCAG relative luminance of [c]. */
    fun luminance(c: Rgb): Float {
        fun lin(v: Float): Double = if (v <= 0.04045f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return (0.2126 * lin(c.r) + 0.7152 * lin(c.g) + 0.0722 * lin(c.b)).toFloat()
    }

    /** WCAG contrast ratio of [a] and [b], 1 to 21. */
    fun contrast(a: Rgb, b: Rgb): Float {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
    }

    /**
     * Average colour and main hue of [pixels] (packed ARGB, alpha ignored). The hue is the
     * chroma-weighted circular mean, so a few grey pixels do not pull it around. An empty
     * array is black.
     */
    fun areaColor(pixels: IntArray): AreaColor {
        if (pixels.isEmpty()) return AreaColor(Rgb.Black, 0f, 0f)
        var r = 0.0
        var g = 0.0
        var b = 0.0
        var hx = 0.0
        var hy = 0.0
        for (p in pixels) {
            val c = Rgb.fromArgb(p)
            r += c.r
            g += c.g
            b += c.b
            val hsl = toHsl(c)
            val weight = chroma(c).toDouble()
            val rad = Math.toRadians(hsl[0].toDouble())
            hx += cos(rad) * weight
            hy += sin(rad) * weight
        }
        val n = pixels.size
        val mean = Rgb((r / n).toFloat(), (g / n).toFloat(), (b / n).toFloat())
        val hue = ((Math.toDegrees(atan2(hy, hx)) + 360.0) % 360.0).toFloat()
        val strength = (hypot(hx, hy) / n).toFloat()
        return AreaColor(mean, hue, minOf(strength, chroma(mean)).coerceIn(0f, 1f))
    }

    /**
     * [areaColor] of the [rect] part of a bitmap whose pixels are [pixels] (row-major ARGB,
     * [imageWidth] wide). The rect is clamped to the bitmap.
     */
    fun areaColor(pixels: IntArray, imageWidth: Int, rect: SourceRect): AreaColor {
        if (imageWidth <= 0 || pixels.isEmpty()) return areaColor(IntArray(0))
        val imageHeight = pixels.size / imageWidth
        val left = rect.left.coerceIn(0, imageWidth)
        val top = rect.top.coerceIn(0, imageHeight)
        val right = (rect.left + rect.width).coerceIn(left, imageWidth)
        val bottom = (rect.top + rect.height).coerceIn(top, imageHeight)
        val out = IntArray((right - left) * (bottom - top))
        var i = 0
        for (y in top until bottom) {
            for (x in left until right) out[i++] = pixels[y * imageWidth + x]
        }
        return areaColor(out)
    }

    /**
     * What the text really sits on: [sampled] is a colour of F04's background bitmap (dimmed
     * by [BACKGROUND_DIM]). Without a panel the text is over the sharp photo, so the dimming
     * is undone; a Solid panel darkens the photo; a Blur panel draws the dimmed bitmap plus
     * black at 30 %.
     */
    fun effectiveBackground(sampled: Rgb, style: OverlayStyle): Rgb = when (style) {
        OverlayStyle.None -> sampled.scaled(1f / BACKGROUND_DIM)
        OverlayStyle.Solid -> sampled.scaled(SOLID_PANEL_KEEP / BACKGROUND_DIM)
        OverlayStyle.Blur -> sampled.scaled(BLUR_PANEL_KEEP)
    }

    /**
     * The ink for text over [area] seen through [style]. Dark areas get a light pastel of
     * the area's hue with a dark shadow; bright areas a deep muted tone with a light shadow.
     * The text keeps at least [MIN_CONTRAST] against the background, falling back to white or
     * near-black (then black) when the pastel cannot.
     */
    fun autoInk(area: AreaColor, style: OverlayStyle): OverlayInk {
        val bg = effectiveBackground(area.mean, style)
        val hue = area.hue
        val saturation = if (area.chroma < GREY_CHROMA) 0f else 0.25f + 0.35f * area.chroma.coerceIn(0f, 1f)
        val darkArea = contrast(Rgb.White, bg) >= contrast(Rgb.Black, bg)
        return if (darkArea) {
            val text = firstPassing(bg, listOf(0.86f, 0.9f, 0.94f).map { fromHsl(hue, saturation, it) }, Rgb.White)
            OverlayInk(text, Rgb.Black, 1f)
        } else {
            val tones = listOf(0.22f, 0.16f, 0.1f).map { fromHsl(hue, saturation, it) } + Rgb.NearBlack
            val text = firstPassing(bg, tones, Rgb.Black)
            OverlayInk(text, Rgb.White, LIGHT_SHADOW_ALPHA)
        }
    }

    private fun firstPassing(bg: Rgb, candidates: List<Rgb>, fallback: Rgb): Rgb =
        candidates.firstOrNull { contrast(it, bg) >= MIN_CONTRAST } ?: fallback

    private fun chroma(c: Rgb): Float = maxOf(c.r, c.g, c.b) - minOf(c.r, c.g, c.b)

    /** Hue (degrees), saturation and lightness of [c]. */
    fun toHsl(c: Rgb): FloatArray {
        val max = maxOf(c.r, c.g, c.b)
        val min = minOf(c.r, c.g, c.b)
        val l = (max + min) / 2f
        val d = max - min
        if (d == 0f) return floatArrayOf(0f, 0f, l)
        val s = d / (1f - abs(2f * l - 1f))
        val h = when (max) {
            c.r -> 60f * (((c.g - c.b) / d).mod(6f))
            c.g -> 60f * ((c.b - c.r) / d + 2f)
            else -> 60f * ((c.r - c.g) / d + 4f)
        }
        return floatArrayOf(h, s.coerceIn(0f, 1f), l)
    }

    /** sRGB from [hue] (degrees), [saturation] and [lightness] (0..1). */
    fun fromHsl(hue: Float, saturation: Float, lightness: Float): Rgb {
        val c = (1f - abs(2f * lightness - 1f)) * saturation
        val hp = (hue.mod(360f)) / 60f
        val x = c * (1f - abs(hp.mod(2f) - 1f))
        val (r1, g1, b1) = when {
            hp < 1f -> Triple(c, x, 0f)
            hp < 2f -> Triple(x, c, 0f)
            hp < 3f -> Triple(0f, c, x)
            hp < 4f -> Triple(0f, x, c)
            hp < 5f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val m = lightness - c / 2f
        return Rgb((r1 + m).coerceIn(0f, 1f), (g1 + m).coerceIn(0f, 1f), (b1 + m).coerceIn(0f, 1f))
    }
}
