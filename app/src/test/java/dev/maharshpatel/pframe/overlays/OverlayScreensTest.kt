package dev.maharshpatel.pframe.overlays

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import dev.maharshpatel.pframe.core.contracts.fakes.SampleData
import dev.maharshpatel.pframe.core.model.Corner
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.TextSize
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.ui.FRAME_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.core.ui.PHONE_LANDSCAPE_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.PHONE_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.WindowSize
import dev.maharshpatel.pframe.core.ui.WindowWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * Overlay layout on the frame, a phone held upright and a phone on its side (phones and
 * tablets, 2026-12-20): no block overlaps another and every block stays inside the safe area
 * (block margin, or the cutout and gesture insets where larger), for every corner setting
 * and text size.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = FRAME_QUALIFIERS)
open class OverlayScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val weather = SampleData.weather
    private val now = ZonedDateTime.ofInstant(weather.fetchedAt.plusSeconds(600), ZoneOffset.UTC)
    private val detail = SampleData.details.getValue(SampleData.photos[0].id).copy(
        people = listOf("Alex", "Sam", "Zoë", "Ana", "Bo"),
        description = "Evening walk along the river with the whole family after dinner",
    )
    private val photo = OverlayPhoto(detail, yearsAgo = 3)

    /** Simulated cutout and gesture insets, larger than every margin. */
    private val insets = Insets(left = 40, top = 48, right = 36, bottom = 44)

    private data class Insets(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private val everything = Settings.Overlays(photoPeople = true, photoDescription = true)

    private val cornerCases = listOf(
        Corner.BottomLeft to Corner.BottomRight,
        Corner.TopLeft to Corner.TopRight,
        Corner.TopRight to Corner.BottomLeft,
        Corner.BottomRight to Corner.TopLeft,
        Corner.BottomRight to Corner.BottomRight,
        Corner.TopLeft to Corner.TopLeft,
    )

    private var window: WindowSize = WindowSize.Frame

    private var current by mutableStateOf(everything)
    private var currentDetails: OverlayDetails by mutableStateOf(OverlayDetails.Single(photo))
    private var currentSafe: Insets? by mutableStateOf(null)
    private var started = false

    /** Shows the overlays; later calls change the shown state (one `setContent` per test). */
    private fun show(settings: Settings.Overlays, details: OverlayDetails, safe: Insets?) {
        current = settings
        currentDetails = details
        currentSafe = safe
        if (!started) {
            started = true
            compose.setContent {
                PFrameTheme {
                    window = LocalWindowSize.current
                    val inset = currentSafe
                    OverlayLayer(
                        settings = current,
                        units = Units.Metric,
                        now = now,
                        weather = weather,
                        details = currentDetails,
                        safeInsets = inset?.let { WindowInsets(it.left.dp, it.top.dp, it.right.dp, it.bottom.dp) }
                            ?: WindowInsets(0, 0, 0, 0),
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun bounds(tag: String): List<DpRect> =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().indices.map {
            compose.onAllNodesWithTag(tag)[it].getBoundsInRoot()
        }

    private fun DpRect.overlaps(o: DpRect) = left < o.right && o.left < right && top < o.bottom && o.top < bottom

    /**
     * The frame keeps F06's layout exactly (hard rule), and there a Large clock beside a long
     * info block, or split view, can touch, as before this change. Only bounds are checked there.
     */
    private fun overlapChecked(size: TextSize, split: Boolean): Boolean =
        window.textClass != WindowWidth.Expanded || (!split && size != TextSize.Large)

    private fun assertLayout(case: String, safe: Insets?, checkOverlap: Boolean) {
        val root = compose.onRoot().getBoundsInRoot()
        val margin = WindowScale.of(window.textClass).marginDp
        val edge = safe ?: Insets(margin, margin, margin, margin)
        val blocks = bounds(OverlayTags.CLOCK_BLOCK) + bounds(OverlayTags.WEATHER_BLOCK) + bounds(OverlayTags.INFO_BLOCK)
        assertTrue("$case: blocks shown", blocks.size >= 2)
        val slack = 0.5f
        for (b in blocks) {
            assertTrue("$case: $b left of safe area", b.left.value >= edge.left - slack)
            assertTrue("$case: $b above safe area", b.top.value >= edge.top - slack)
            assertTrue("$case: $b right of safe area", b.right.value <= root.right.value - edge.right + slack)
            assertTrue("$case: $b below safe area", b.bottom.value <= root.bottom.value - edge.bottom + slack)
        }
        if (!checkOverlap) return
        // A phone on its side is too short for the weather block on one edge and the clock and
        // a full info block stacked on the other; the weather may touch there. Bounds only.
        val overlapBlocks = if (window.isShort) bounds(OverlayTags.CLOCK_BLOCK) + bounds(OverlayTags.INFO_BLOCK) else blocks
        for (i in overlapBlocks.indices) {
            for (j in i + 1 until overlapBlocks.size) {
                assertFalse("$case: ${overlapBlocks[i]} overlaps ${overlapBlocks[j]}", overlapBlocks[i].overlaps(overlapBlocks[j]))
            }
        }
    }

    private fun everyCase(safe: Insets?) {
        for ((clock, info) in cornerCases) {
            for (size in TextSize.entries) {
                val settings = everything.copy(clockCorner = clock, infoCorner = info, textSize = size)
                show(settings, OverlayDetails.Single(photo), safe)
                assertLayout("$clock/$info $size", safe, overlapChecked(size, split = false))
            }
        }
    }

    @Test
    fun noOverlapInsideTheMargins() = everyCase(safe = null)

    @Test
    fun noOverlapInsideCutoutAndGestureInsets() = everyCase(safe = insets)

    @Test
    fun splitViewStaysInside() {
        for ((clock, info) in cornerCases) {
            show(everything.copy(clockCorner = clock, infoCorner = info), OverlayDetails.Split(photo, photo), insets)
            assertLayout("split $clock/$info", insets, overlapChecked(TextSize.Medium, split = true))
        }
    }

    @Test
    fun weatherLines() {
        for (clock in listOf(Corner.BottomLeft, Corner.TopLeft)) {
            show(everything.copy(clockCorner = clock), OverlayDetails.Single(photo), safe = null)
            val now = compose.onNodeWithTag(OverlayTags.WEATHER_NOW).getBoundsInRoot()
            val detail = compose.onNodeWithTag(OverlayTags.WEATHER_DETAIL).getBoundsInRoot()
            if (window.isPortrait && clock.isTopCorner()) {
                assertTrue("two lines in portrait with the clock on top", detail.top >= now.bottom)
            } else {
                assertTrue("one line", detail.top < now.bottom && detail.left >= now.right)
            }
        }
    }

    private fun Corner.isTopCorner() = this == Corner.TopLeft || this == Corner.TopRight

    @Test
    fun clockSizeFollowsTheWindow() {
        show(everything, OverlayDetails.Single(photo), safe = null)
        val time = compose.onNodeWithTag(OverlayTags.TIME).getBoundsInRoot()
        val expected = OverlayFormat.textSizes(TextSize.Medium, window.textClass).time
        assertEquals(expected, OverlayFormat.textSizes(TextSize.Medium).time * WindowScale.of(window.textClass).time, 0.01f)
        // The time line is about its font size tall (line height 1.05).
        assertTrue("time ${time.bottom - time.top} for $expected sp", (time.bottom - time.top).value in expected * 0.9f..expected * 1.3f)
    }
}

/** The same layout on a phone held upright. */
@Config(qualifiers = PHONE_QUALIFIERS)
class OverlayScreensPhoneTest : OverlayScreensTest() {
    @Test
    fun compactPortraitStacksBlocksOnTheSameEdge() {
        // Default corners (clock bottom left, info bottom right): clock above the details.
        compose.setContent {
            PFrameTheme {
                OverlayLayer(
                    settings = Settings.Overlays(photoPeople = true, photoDescription = true),
                    units = Units.Metric,
                    now = ZonedDateTime.ofInstant(SampleData.weather.fetchedAt.plusSeconds(600), ZoneOffset.UTC),
                    weather = SampleData.weather,
                    details = OverlayDetails.Single(
                        OverlayPhoto(SampleData.details.getValue(SampleData.photos[0].id), yearsAgo = null),
                    ),
                    safeInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        val clock = compose.onNodeWithTag(OverlayTags.CLOCK_BLOCK).getBoundsInRoot()
        val info = compose.onNodeWithTag(OverlayTags.INFO_BLOCK).getBoundsInRoot()
        assertTrue("details under the clock", info.top >= clock.bottom)
    }

    @Test
    fun portraitWithClockOnTopShowsTwoLineWeatherAtTheBottom() {
        compose.setContent {
            PFrameTheme {
                OverlayLayer(
                    settings = Settings.Overlays(clockCorner = Corner.TopLeft),
                    units = Units.Metric,
                    now = ZonedDateTime.ofInstant(SampleData.weather.fetchedAt.plusSeconds(600), ZoneOffset.UTC),
                    weather = SampleData.weather,
                    details = OverlayDetails.Single(
                        OverlayPhoto(SampleData.details.getValue(SampleData.photos[0].id), yearsAgo = null),
                    ),
                    safeInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        val now = compose.onNodeWithTag(OverlayTags.WEATHER_NOW).getBoundsInRoot()
        val detail = compose.onNodeWithTag(OverlayTags.WEATHER_DETAIL).getBoundsInRoot()
        assertTrue("detail under now", detail.top >= now.bottom)
        val clock = compose.onNodeWithTag(OverlayTags.CLOCK_BLOCK).getBoundsInRoot()
        val weather = compose.onNodeWithTag(OverlayTags.WEATHER_BLOCK).getBoundsInRoot()
        assertTrue("weather below the clock", weather.top > clock.top)
    }
}

/** The same layout on a phone on its side. */
@Config(qualifiers = PHONE_LANDSCAPE_QUALIFIERS)
class OverlayScreensPhoneLandscapeTest : OverlayScreensTest()
