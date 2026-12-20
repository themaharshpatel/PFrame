package dev.maharshpatel.pframe.overlays

import dev.maharshpatel.pframe.core.model.OverlayStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure colour rules of Auto text colour (cosmetic pass, 2026-12-20). */
class OverlayColorsTest {

    private fun rgb(argb: Long) = Rgb.fromArgb(argb.toInt())

    /** An area of one flat colour as F04 would hand it over (already dimmed by 0.75). */
    private fun flat(photo: Long): AreaColor {
        val dimmed = rgb(photo).scaled(OverlayColors.BACKGROUND_DIM)
        return OverlayColors.areaColor(IntArray(16) { dimmed.toArgb() })
    }

    private fun saturation(c: Rgb) = OverlayColors.toHsl(c)[1]
    private fun lightness(c: Rgb) = OverlayColors.toHsl(c)[2]
    private fun hue(c: Rgb) = OverlayColors.toHsl(c)[0]

    @Test
    fun contrastRatioMatchesWcag() {
        assertEquals(21f, OverlayColors.contrast(Rgb.White, Rgb.Black), 0.01f)
        assertEquals(1f, OverlayColors.contrast(Rgb.White, Rgb.White), 0.001f)
        // #777777 on white is the well known 4.48:1.
        assertEquals(4.48f, OverlayColors.contrast(rgb(0xFF777777), Rgb.White), 0.01f)
        // Symmetric.
        assertEquals(
            OverlayColors.contrast(rgb(0xFF336699), rgb(0xFFEEDDCC)),
            OverlayColors.contrast(rgb(0xFFEEDDCC), rgb(0xFF336699)),
            0.0001f,
        )
    }

    @Test
    fun hslRoundTrips() {
        for (c in listOf(rgb(0xFF336699), rgb(0xFFCC4422), rgb(0xFF88CC44), rgb(0xFF808080))) {
            val hsl = OverlayColors.toHsl(c)
            val back = OverlayColors.fromHsl(hsl[0], hsl[1], hsl[2])
            assertEquals(c.r, back.r, 0.01f)
            assertEquals(c.g, back.g, 0.01f)
            assertEquals(c.b, back.b, 0.01f)
        }
    }

    @Test
    fun areaColorFindsMeanAndHue() {
        val area = OverlayColors.areaColor(IntArray(10) { if (it < 5) 0xFFFF0000.toInt() else 0xFF000000.toInt() })
        assertEquals(0.5f, area.mean.r, 0.01f)
        assertEquals(0f, area.mean.g, 0.01f)
        assertEquals(0f, area.hue, 1f)
        assertTrue(area.chroma > 0.3f)
        val grey = OverlayColors.areaColor(IntArray(4) { 0xFF808080.toInt() })
        assertEquals(0f, grey.chroma, 0.001f)
    }

    @Test
    fun areaColorOfRectReadsOnlyTheRect() {
        // 4x2 image: left half blue, right half yellow.
        val pixels = IntArray(8) { if (it % 4 < 2) 0xFF0000FF.toInt() else 0xFFFFFF00.toInt() }
        val right = OverlayColors.areaColor(pixels, 4, SourceRect(2, 0, 2, 2))
        assertEquals(1f, right.mean.r, 0.01f)
        assertEquals(0f, right.mean.b, 0.01f)
        val clamped = OverlayColors.areaColor(pixels, 4, SourceRect(3, 1, 10, 10))
        assertEquals(1f, clamped.mean.g, 0.01f)
    }

    @Test
    fun effectiveBackgroundUndoesDimAndAppliesPanel() {
        val sampled = Rgb(0.6f, 0.6f, 0.6f)
        assertEquals(0.8f, OverlayColors.effectiveBackground(sampled, OverlayStyle.None).r, 0.001f)
        assertEquals(0.44f, OverlayColors.effectiveBackground(sampled, OverlayStyle.Solid).r, 0.001f)
        assertEquals(0.42f, OverlayColors.effectiveBackground(sampled, OverlayStyle.Blur).r, 0.001f)
    }

    @Test
    fun darkAreaGetsLightPastelOfItsHueWithDarkShadow() {
        val area = flat(0xFF1A2A55) // deep navy photo
        val ink = OverlayColors.autoInk(area, OverlayStyle.None)
        val bg = OverlayColors.effectiveBackground(area.mean, OverlayStyle.None)
        assertTrue(OverlayColors.contrast(ink.text, bg) >= OverlayColors.MIN_CONTRAST)
        assertTrue("light", lightness(ink.text) >= 0.85f)
        assertTrue("pastel, not white", saturation(ink.text) in 0.2f..0.65f)
        assertEquals(hue(OverlayColors.fromHsl(area.hue, 1f, 0.5f)), hue(ink.text), 3f)
        assertEquals(Rgb.Black, ink.shadow)
    }

    @Test
    fun brightAreaGetsDeepMutedToneWithLightShadow() {
        val area = flat(0xFFF2E6C8) // pale sand photo
        val ink = OverlayColors.autoInk(area, OverlayStyle.None)
        val bg = OverlayColors.effectiveBackground(area.mean, OverlayStyle.None)
        assertTrue(OverlayColors.contrast(ink.text, bg) >= OverlayColors.MIN_CONTRAST)
        assertTrue("deep", lightness(ink.text) <= 0.25f)
        assertEquals(Rgb.White, ink.shadow)
    }

    @Test
    fun saturatedAreaKeepsPastelSoft() {
        val area = flat(0xFFE01010) // saturated red photo
        val ink = OverlayColors.autoInk(area, OverlayStyle.None)
        val bg = OverlayColors.effectiveBackground(area.mean, OverlayStyle.None)
        assertTrue(OverlayColors.contrast(ink.text, bg) >= OverlayColors.MIN_CONTRAST)
        assertTrue("muted, not neon", saturation(ink.text) <= 0.65f)
    }

    @Test
    fun greyAreaGetsNeutralInk() {
        val ink = OverlayColors.autoInk(flat(0xFF202020), OverlayStyle.None)
        assertEquals(0f, saturation(ink.text), 0.01f)
    }

    @Test
    fun midGreyFallsBackToBlackWhenPastelCannotReachContrast() {
        // #777777 is the hardest case: white reaches only 4.48:1, near-black 4.4:1.
        val area = flat(0xFF777777)
        val ink = OverlayColors.autoInk(area, OverlayStyle.None)
        val bg = OverlayColors.effectiveBackground(area.mean, OverlayStyle.None)
        assertTrue(OverlayColors.contrast(ink.text, bg) >= OverlayColors.MIN_CONTRAST)
        assertEquals(Rgb.Black, ink.text)
    }

    @Test
    fun darkPanelsMakeBrightPhotosTakeLightInk() {
        // A light grey photo is bright on its own, but a Solid panel over it is dark.
        val area = flat(0xFFB0B0B0)
        assertEquals(Rgb.White, OverlayColors.autoInk(area, OverlayStyle.None).shadow)
        val solid = OverlayColors.autoInk(area, OverlayStyle.Solid)
        assertEquals(Rgb.Black, solid.shadow)
        val bg = OverlayColors.effectiveBackground(area.mean, OverlayStyle.Solid)
        assertTrue(OverlayColors.contrast(solid.text, bg) >= OverlayColors.MIN_CONTRAST)
    }

    @Test
    fun everyGreyLevelKeepsContrastInEveryStyle() {
        for (level in 0..255 step 5) {
            val argb = 0xFF000000 or (level.toLong() * 0x010101L)
            for (style in OverlayStyle.entries) {
                val area = flat(argb)
                val ink = OverlayColors.autoInk(area, style)
                val bg = OverlayColors.effectiveBackground(area.mean, style)
                assertTrue("level $level $style", OverlayColors.contrast(ink.text, bg) >= OverlayColors.MIN_CONTRAST)
            }
        }
    }
}
