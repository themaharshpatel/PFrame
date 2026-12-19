package dev.maharshpatel.pframe.images

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StackBlurTest {

    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()
    private val w = 64
    private val h = 40

    /** 64×40 black with a white 16×16 square in the middle (x 24..39, y 12..27). */
    private fun square(): IntArray = IntArray(w * h) { i ->
        val x = i % w
        val y = i / w
        if (x in 24..39 && y in 12..27) white else black
    }

    private fun red(c: Int) = c shr 16 and 0xFF

    @Test
    fun `radius 0 returns the input`() {
        val input = square()
        val out = StackBlur.blur(input, w, h, 0)
        assertSame(input, out)
        assertArrayEquals(square(), out)
    }

    @Test
    fun `output size equals input size`() {
        for (r in listOf(1, 4, 8, 14)) {
            assertEquals(w * h, StackBlur.blur(square(), w, h, r).size)
        }
    }

    @Test
    fun `white square on black blurs into a smooth ramp`() {
        val out = StackBlur.blur(square(), w, h, 8)
        val row = 20 // through the middle of the square
        val values = (0 until w).map { red(out[row * w + it]) }

        // Rises without dips up to the middle, then falls without bumps.
        for (x in 1..31) assertTrue("rise at $x: $values", values[x] >= values[x - 1])
        for (x in 32 until w) assertTrue("fall at $x: $values", values[x] <= values[x - 1])
        // Smooth: no step bigger than a small part of the full range.
        for (x in 1 until w) assertTrue("step at $x: $values", abs(values[x] - values[x - 1]) <= 40)
        // The hard edge (x 23 -> 24) became grey on both sides.
        assertTrue(values[23] in 1..254)
        assertTrue(values[24] in 1..254)
        // Far from the square stays black; the centre stays bright.
        assertEquals(0, values[0])
        assertTrue(values[31] > 200)
        // Every channel is blurred alike and alpha stays opaque.
        assertTrue(out.all { it ushr 24 == 0xFF })
        assertTrue(out.all { red(it) == (it shr 8 and 0xFF) && red(it) == (it and 0xFF) })
    }

    @Test
    fun `uniform image stays the same`() {
        val grey = 0xFF808080.toInt()
        val out = StackBlur.blur(IntArray(w * h) { grey }, w, h, 14)
        assertTrue(out.all { it == grey })
    }

    @Test
    fun `darken multiplies rgb by the factor and keeps alpha`() {
        val pixels = intArrayOf(white, 0x80C86432.toInt())
        StackBlur.darken(pixels, 0.75f)
        assertEquals(0xFFBFBFBF.toInt(), pixels[0])
        assertEquals(0x80964B26.toInt(), pixels[1])
    }

    @Test
    fun `radius by strength`() {
        assertEquals(4, BlurTransformation.radiusFor(dev.maharshpatel.pframe.core.model.BlurStrength.Light))
        assertEquals(8, BlurTransformation.radiusFor(dev.maharshpatel.pframe.core.model.BlurStrength.Medium))
        assertEquals(14, BlurTransformation.radiusFor(dev.maharshpatel.pframe.core.model.BlurStrength.Strong))
    }
}
