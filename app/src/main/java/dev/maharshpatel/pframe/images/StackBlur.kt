package dev.maharshpatel.pframe.images

/**
 * Pure Kotlin blur on ARGB pixels (F04 section 3). `RenderEffect` needs API 31 and
 * RenderScript is deprecated, so the small background bitmap is blurred here.
 *
 * Stack blur: a separable filter with triangular weights (`radius + 1 - |offset|`), run
 * horizontally then vertically, edges clamped. Every channel (alpha too) is blurred.
 * At 64×40 with radius 14 this is well under 1 ms; it is never used on screen-size bitmaps.
 */
object StackBlur {

    /**
     * Returns a blurred copy of [pixels] (`width * height` ARGB ints, row by row).
     * [radius] 0 or less returns [pixels] itself.
     */
    fun blur(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
        require(width > 0 && height > 0 && pixels.size == width * height) {
            "pixels must be width * height"
        }
        if (radius <= 0) return pixels
        val weights = IntArray(2 * radius + 1) { radius + 1 - kotlin.math.abs(it - radius) }
        val total = (radius + 1) * (radius + 1)
        val horizontal = IntArray(pixels.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                horizontal[row + x] = weighted(weights, total, radius) { offset ->
                    pixels[row + (x + offset).coerceIn(0, width - 1)]
                }
            }
        }
        val out = IntArray(pixels.size)
        for (x in 0 until width) {
            for (y in 0 until height) {
                out[y * width + x] = weighted(weights, total, radius) { offset ->
                    horizontal[(y + offset).coerceIn(0, height - 1) * width + x]
                }
            }
        }
        return out
    }

    /**
     * Multiplies the RGB channels of every pixel by [factor] (0..1) in place, keeping alpha.
     * F04 darkens the background by 0.75 so the sharp photo stands out.
     */
    fun darken(pixels: IntArray, factor: Float) {
        if (factor >= 1f) return
        val f = factor.coerceIn(0f, 1f)
        for (i in pixels.indices) {
            val c = pixels[i]
            val r = ((c shr 16 and 0xFF) * f + 0.5f).toInt()
            val g = ((c shr 8 and 0xFF) * f + 0.5f).toInt()
            val b = ((c and 0xFF) * f + 0.5f).toInt()
            pixels[i] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
    }

    private inline fun weighted(weights: IntArray, total: Int, radius: Int, pixelAt: (Int) -> Int): Int {
        var a = 0
        var r = 0
        var g = 0
        var b = 0
        for (i in weights.indices) {
            val c = pixelAt(i - radius)
            val w = weights[i]
            a += (c ushr 24) * w
            r += (c shr 16 and 0xFF) * w
            g += (c shr 8 and 0xFF) * w
            b += (c and 0xFF) * w
        }
        val half = total / 2
        return ((a + half) / total shl 24) or
            ((r + half) / total shl 16) or
            ((g + half) / total shl 8) or
            ((b + half) / total)
    }
}
