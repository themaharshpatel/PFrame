package dev.maharshpatel.pframe.images

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import coil3.size.Size
import coil3.transform.Transformation
import dev.maharshpatel.pframe.core.model.BlurStrength

/**
 * Coil [Transformation] that blurs and darkens the small background bitmap (F04 sections 2
 * and 3). Runs on Coil's decoder dispatcher. The [cacheKey] holds the radius and dim factor,
 * so each strength has its own memory cache entry, separate from the sharp photo.
 *
 * @param radius blur radius in pixels of the 64 px wide input; 0 only darkens.
 * @param dim factor the RGB channels are multiplied by after the blur.
 */
class BlurTransformation(
    private val radius: Int,
    private val dim: Float = DIM,
) : Transformation() {

    override val cacheKey: String = "pframe.blur(radius=$radius,dim=$dim)"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val width = input.width
        val height = input.height
        val pixels = IntArray(width * height)
        val software = if (input.config == Bitmap.Config.HARDWARE) {
            input.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            input
        }
        software.getPixels(pixels, 0, width, 0, 0, width, height)
        val blurred = StackBlur.blur(pixels, width, height, radius)
        StackBlur.darken(blurred, dim)
        val out = createBitmap(width, height)
        out.setPixels(blurred, 0, width, 0, 0, width, height)
        return out
    }

    companion object {
        /** Background darkening: RGB times 0.75 (F04 section 2 step 4). */
        const val DIM = 0.75f

        /** Blur radius in pixels at 64 px width: Light 4, Medium 8, Strong 14. */
        fun radiusFor(strength: BlurStrength): Int = when (strength) {
            BlurStrength.Light -> 4
            BlurStrength.Medium -> 8
            BlurStrength.Strong -> 14
        }
    }
}
