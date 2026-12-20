package dev.maharshpatel.pframe.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Window size classes and the typography they pick (phones and tablets, 2026-12-20). */
@RunWith(RobolectricTestRunner::class)
class WindowSizeTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun breakpoints() {
        assertEquals(WindowWidth.Compact, WindowSize.of(411, 891).width)
        assertEquals(WindowWidth.Compact, WindowSize.of(599, 900).width)
        assertEquals(WindowWidth.Medium, WindowSize.of(600, 900).width)
        assertEquals(WindowWidth.Medium, WindowSize.of(800, 1280).width)
        assertEquals(WindowWidth.Expanded, WindowSize.of(840, 600).width)
        assertTrue(WindowSize.of(411, 891).isPortrait)
        assertFalse(WindowSize.of(891, 411).isPortrait)
    }

    @Test
    fun theFrameIsExpandedAndKeepsTheFrameTypography() {
        val frame = WindowSize.of(1138, 711)
        assertEquals(WindowSize.Frame, frame)
        assertEquals(WindowWidth.Expanded, frame.textClass)
        assertEquals(PFrameTypography, typographyFor(frame))
    }

    @Test
    fun aPhoneOnItsSideIsWideButUsesCompactText() {
        val size = WindowSize.of(891, 411)
        assertEquals(WindowWidth.Expanded, size.width)
        assertTrue(size.isShort)
        assertEquals(PFrameTypographyCompact, typographyFor(size))
    }

    @Test
    fun settingsBodyTextIsAtLeast16spOnPhonesAnd20spOnTheFrame() {
        assertTrue(PFrameTypographyCompact.bodyMedium.fontSize.value >= 16f)
        assertTrue(PFrameTypographyMedium.bodyMedium.fontSize.value >= 16f)
        assertTrue(PFrameTypography.bodyMedium.fontSize.value >= 20f)
    }

    @Test
    fun themeOnTheDefaultTestScreenIsTheFrame() {
        var size: WindowSize? = null
        var body = 0f
        compose.setContent {
            PFrameTheme {
                size = LocalWindowSize.current
                body = MaterialTheme.typography.bodyMedium.fontSize.value
            }
        }
        compose.waitForIdle()
        assertEquals(WindowSize.Frame, size)
        assertEquals(PFrameTypography.bodyMedium.fontSize.value, body)
    }

    @Test
    @Config(qualifiers = PHONE_QUALIFIERS)
    fun themeOnAPhoneIsCompact() {
        var size: WindowSize? = null
        var body = 0f
        compose.setContent {
            PFrameTheme {
                size = LocalWindowSize.current
                body = MaterialTheme.typography.bodyMedium.fontSize.value
            }
        }
        compose.waitForIdle()
        assertEquals(WindowWidth.Compact, size?.width)
        assertEquals(true, size?.isPortrait)
        assertEquals(PFrameTypographyCompact.bodyMedium.fontSize.value, body)
    }
}
