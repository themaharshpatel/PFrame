package dev.maharshpatel.pframe.overlays

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.maharshpatel.pframe.core.contracts.fakes.SampleData
import dev.maharshpatel.pframe.core.model.Corner
import dev.maharshpatel.pframe.core.model.OverlayStyle
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * Robolectric Compose tests of [OverlayLayer] (F06 section 6). Native graphics so bitmaps and
 * text measuring are real; screen at the frame size in dp.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w1138dp-h711dp-land")
class OverlayLayerTest {

    @get:Rule
    val compose = createComposeRule()

    private val weather = SampleData.weather
    private val now = ZonedDateTime.ofInstant(weather.fetchedAt.plusSeconds(600), ZoneOffset.UTC)
    private val detail = SampleData.details.getValue(SampleData.photos[0].id)
    private val single = OverlayDetails.Single(OverlayPhoto(detail, yearsAgo = null))

    private fun show(
        weather: WeatherNow?,
        settings: Settings.Overlays = Settings.Overlays(),
        details: OverlayDetails = single,
        units: Units = Units.Metric,
    ) = compose.setContent {
        OverlayLayer(settings, units, now, weather, details)
    }

    @Test
    fun weatherRowAbsentWhenWeatherIsNull() {
        show(weather = null)
        compose.onNodeWithTag(OverlayTags.CLOCK_BLOCK).assertExists()
        compose.onNodeWithTag(OverlayTags.TIME).assertExists()
        compose.onNodeWithTag(OverlayTags.WEATHER_ROW).assertDoesNotExist()
    }

    @Test
    fun weatherRowShownWhenFresh() {
        show(weather = weather)
        compose.onNodeWithTag(OverlayTags.WEATHER_ROW).assertExists()
        compose.onNodeWithText("18°C").assertExists()
        compose.onNodeWithText("Partly cloudy").assertExists()
        compose.onNodeWithText("H 21° L 12°").assertExists()
    }

    @Test
    fun weatherRowAbsentWhenStale() {
        show(weather = weather.copy(fetchedAt = now.toInstant().minusSeconds(3 * 3600)))
        compose.onNodeWithTag(OverlayTags.WEATHER_ROW).assertDoesNotExist()
    }

    @Test
    fun weatherRowAbsentInOtherUnit() {
        show(weather = weather, units = Units.Imperial)
        compose.onNodeWithTag(OverlayTags.WEATHER_ROW).assertDoesNotExist()
    }

    @Test
    fun weatherRowAbsentWhenSwitchedOff() {
        show(weather = weather, settings = Settings.Overlays(weather = false))
        compose.onNodeWithTag(OverlayTags.WEATHER_ROW).assertDoesNotExist()
    }

    @Test
    fun infoBlockShowsDateAndPlace() {
        show(weather = null)
        compose.onNodeWithTag(OverlayTags.INFO_BLOCK).assertExists()
        compose.onNodeWithText("Lisbon, Portugal").assertExists()
        compose.onNodeWithText("Sample photo asset-00").assertDoesNotExist()
    }

    @Test
    fun infoBlockAbsentUntilDetailArrives() {
        var photo by mutableStateOf(OverlayPhoto(null, null))
        compose.setContent {
            OverlayLayer(Settings.Overlays(), Units.Metric, now, null, OverlayDetails.Single(photo))
        }
        compose.onNodeWithTag(OverlayTags.INFO_BLOCK).assertDoesNotExist()
        photo = OverlayPhoto(detail, null)
        compose.onNodeWithTag(OverlayTags.INFO_BLOCK).assertExists()
    }

    @Test
    fun memoryLabelShownEvenWithDateOff() {
        val settings = Settings.Overlays(photoDate = false, photoPlace = false)
        show(weather = null, settings = settings, details = OverlayDetails.Single(OverlayPhoto(null, 1)))
        compose.onNodeWithText("1 year ago").assertExists()
    }

    @Test
    fun memoryLabelPlural() {
        show(weather = null, details = OverlayDetails.Single(OverlayPhoto(detail, 4)))
        compose.onNodeWithText("4 years ago").assertExists()
    }

    @Test
    fun splitViewHasTwoInfoBlocksAndOneClock() {
        val right = SampleData.details.getValue(SampleData.photos[2].id)
            .copy(city = "Porto", people = listOf("A", "B", "C", "D", "E"))
        val details = OverlayDetails.Split(OverlayPhoto(detail, null), OverlayPhoto(right, null))
        show(
            weather = weather,
            settings = Settings.Overlays(photoPeople = true, clockCorner = Corner.BottomRight),
            details = details,
        )
        compose.onAllNodesWithTag(OverlayTags.INFO_BLOCK).assertCountEquals(2)
        compose.onAllNodesWithTag(OverlayTags.CLOCK_BLOCK).assertCountEquals(1)
        compose.onNodeWithText("Porto, Portugal").assertExists()
        compose.onNodeWithText("A, B, C +2").assertExists()
    }

    @Test
    fun splitViewHidesLongDescription() {
        val long = PhotoDetail(id = "x", description = "word ".repeat(80).trim())
        val short = PhotoDetail(id = "y", description = "Beach")
        show(
            weather = null,
            settings = Settings.Overlays(photoDate = false, photoPlace = false, photoDescription = true),
            details = OverlayDetails.Split(OverlayPhoto(long, null), OverlayPhoto(short, null)),
        )
        compose.onNodeWithText("Beach").assertExists()
        compose.onNodeWithText(long.description!!).assertDoesNotExist()
    }

    @Test
    fun everyStyleRendersWithAndWithoutBackdrop() {
        val image = ImageBitmap(32, 20)
        var settings by mutableStateOf(Settings.Overlays())
        var photo by mutableStateOf(OverlayPhoto(detail, null))
        compose.setContent {
            OverlayLayer(settings, Units.Metric, now, weather, OverlayDetails.Single(photo))
        }
        for (style in OverlayStyle.entries) {
            for (background in listOf(null, image)) {
                settings = Settings.Overlays(style = style)
                photo = OverlayPhoto(detail, null, background)
                compose.waitForIdle()
                compose.onNodeWithTag(OverlayTags.CLOCK_BLOCK).assertExists()
                compose.onNodeWithTag(OverlayTags.INFO_BLOCK).assertExists()
            }
        }
    }
}
