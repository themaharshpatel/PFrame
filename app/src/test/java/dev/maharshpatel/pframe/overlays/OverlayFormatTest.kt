package dev.maharshpatel.pframe.overlays

import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.TextSize
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import dev.maharshpatel.pframe.core.ui.WindowWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** Pure formatting rules of F06 section 3 and 4. */
class OverlayFormatTest {

    private val locale = Locale.UK
    private val zone = ZoneId.of("Europe/Lisbon")
    private val afternoon = ZonedDateTime.of(2026, 12, 19, 15, 7, 0, 0, zone)
    private val morning = ZonedDateTime.of(2026, 12, 19, 9, 5, 0, 0, zone)

    @Test
    fun twelveHourClockHasSeparateMarker() {
        val pm = OverlayFormat.time(afternoon, use24h = false, Locale.US)
        assertEquals("3:07", pm.time)
        assertEquals("PM", pm.marker)
        val am = OverlayFormat.time(morning, use24h = false, Locale.US)
        assertEquals("9:05", am.time)
        assertEquals("AM", am.marker)
    }

    @Test
    fun twentyFourHourClockHasNoMarker() {
        assertEquals(ClockText("15:07", null), OverlayFormat.time(afternoon, use24h = true, locale))
        assertEquals(ClockText("09:05", null), OverlayFormat.time(morning, use24h = true, locale))
    }

    @Test
    fun midnightAndNoonIn12Hour() {
        assertEquals("12:00", OverlayFormat.time(afternoon.withHour(0).withMinute(0), false, Locale.US).time)
        assertEquals("12:00", OverlayFormat.time(afternoon.withHour(12).withMinute(0), false, Locale.US).time)
    }

    @Test
    fun datePatternIsUsed() {
        assertEquals("Sat, 19 Dec", OverlayFormat.date(afternoon, "EEE, d MMM", locale))
        assertEquals("2026-12-19", OverlayFormat.date(afternoon, "yyyy-MM-dd", locale))
    }

    @Test
    fun badDatePatternFallsBack() {
        val fallback = "Sat, 19 Dec"
        assertEquals(fallback, OverlayFormat.date(afternoon, "EEE, d MMM {{", locale))
        assertEquals(fallback, OverlayFormat.date(afternoon, "qqqqqqqq", locale))
        assertEquals(fallback, OverlayFormat.date(afternoon, "", locale))
        assertEquals(fallback, OverlayFormat.date(afternoon, "   ", locale))
    }

    @Test
    fun photoDate() {
        assertEquals("3 Jun 2019", OverlayFormat.photoDate(LocalDateTime.of(2019, 6, 3, 10, 0), locale))
        assertNull(OverlayFormat.photoDate(null, locale))
    }

    @Test
    fun placeSkipsEmptyParts() {
        assertEquals("Lisbon, Lisboa, Portugal", OverlayFormat.place("Lisbon", "Lisboa", "Portugal"))
        assertEquals("Lisbon, Portugal", OverlayFormat.place("Lisbon", null, "Portugal"))
        assertEquals("Lisbon, Portugal", OverlayFormat.place("Lisbon", "  ", "Portugal"))
        assertEquals("Portugal", OverlayFormat.place(null, "", "Portugal"))
        assertNull(OverlayFormat.place(null, null, null))
        assertNull(OverlayFormat.place("", " ", null))
    }

    @Test
    fun peopleCappedWithPlusN() {
        assertNull(OverlayFormat.people(emptyList(), 4))
        assertNull(OverlayFormat.people(listOf("", " "), 4))
        assertEquals("Alex", OverlayFormat.people(listOf("Alex"), 4))
        assertEquals("A, B, C, D", OverlayFormat.people(listOf("A", "B", "C", "D"), 4))
        assertEquals("A, B, C, D +2", OverlayFormat.people(listOf("A", "B", "C", "D", "E", "F"), 4))
        assertEquals("A, B, C +1", OverlayFormat.people(listOf("A", "B", "C", "D"), 3))
        assertEquals("A, C", OverlayFormat.people(listOf("A", "", "C"), 4))
    }

    @Test
    fun temperaturesInCelsiusAndFahrenheit() {
        assertEquals("18°C", OverlayFormat.currentTemp(18.4, Units.Metric))
        assertEquals("19°C", OverlayFormat.currentTemp(18.5, Units.Metric))
        assertEquals("65°F", OverlayFormat.currentTemp(65.2, Units.Imperial))
        assertEquals("-3°C", OverlayFormat.currentTemp(-2.6, Units.Metric))
        assertEquals("0°C", OverlayFormat.currentTemp(-0.4, Units.Metric))
        assertEquals("H 12° L 4°", OverlayFormat.highLow(11.6, 4.2))
        assertEquals("H 70° L 51°", OverlayFormat.highLow(70.0, 50.9))
    }

    @Test
    fun weatherCodeTable() {
        val table = mapOf(
            listOf(0) to (WeatherKind.ClearDay to WeatherKind.ClearNight),
            listOf(1, 2) to (WeatherKind.PartlyDay to WeatherKind.PartlyNight),
            listOf(3) to (WeatherKind.Cloudy to WeatherKind.Cloudy),
            listOf(45, 48) to (WeatherKind.Fog to WeatherKind.Fog),
            listOf(51, 53, 55, 56, 57) to (WeatherKind.Drizzle to WeatherKind.Drizzle),
            listOf(61, 63, 65, 66, 67, 80, 81, 82) to (WeatherKind.Rain to WeatherKind.Rain),
            listOf(71, 73, 75, 77, 85, 86) to (WeatherKind.Snow to WeatherKind.Snow),
            listOf(95, 96, 97, 99) to (WeatherKind.Thunderstorm to WeatherKind.Thunderstorm),
        )
        for ((codes, kinds) in table) {
            for (code in codes) {
                assertEquals("code $code day", kinds.first, OverlayFormat.weatherKind(code, isDay = true))
                assertEquals("code $code night", kinds.second, OverlayFormat.weatherKind(code, isDay = false))
            }
        }
        val known = table.keys.flatten().toSet()
        for (code in (-1..100).filterNot { it in known }) {
            assertEquals("code $code", WeatherKind.Unknown, OverlayFormat.weatherKind(code, isDay = true))
        }
        assertNull(WeatherKind.Unknown.text)
        assertEquals(WeatherKind.Cloudy.icon, WeatherKind.Unknown.icon)
    }

    @Test
    fun staleOrMissingWeatherHidden() {
        val fetched = Instant.parse("2026-12-19T09:00:00Z")
        val weather = WeatherNow(18.4, 21.0, 11.5, Units.Metric, 1, true, fetched)
        assertFalse(OverlayFormat.isWeatherShown(null, Units.Metric, fetched))
        assertTrue(OverlayFormat.isWeatherShown(weather, Units.Metric, fetched))
        assertTrue(OverlayFormat.isWeatherShown(weather, Units.Metric, fetched.plusSeconds(7200)))
        assertFalse(OverlayFormat.isWeatherShown(weather, Units.Metric, fetched.plusSeconds(7201)))
        // Fetched in another unit than the setting asks for.
        assertFalse(OverlayFormat.isWeatherShown(weather, Units.Imperial, fetched))
    }

    @Test
    fun memoryLabelHiddenForZeroOrNull() {
        assertNull(OverlayFormat.memoryYears(null))
        assertNull(OverlayFormat.memoryYears(0))
        assertEquals(1, OverlayFormat.memoryYears(1))
        assertEquals(7, OverlayFormat.memoryYears(7))
    }

    @Test
    fun infoLinesFollowSwitches() {
        val detail = PhotoDetail(
            id = "a",
            takenAt = LocalDateTime.of(2019, 6, 3, 10, 0),
            city = "Lisbon",
            country = "Portugal",
            description = "Line one\nline two",
            people = listOf("A", "B", "C", "D", "E"),
        )
        val defaults = OverlayFormat.infoLines(detail, null, Settings.Overlays(), 4, locale)
        assertEquals(InfoLines(null, "3 Jun 2019", "Lisbon, Portugal", null, null), defaults)

        val all = Settings.Overlays(photoPeople = true, photoDescription = true)
        assertEquals(
            InfoLines(2, "3 Jun 2019", "Lisbon, Portugal", "A, B, C +2", "Line one line two"),
            OverlayFormat.infoLines(detail, 2, all, 3, locale),
        )

        // Memory label shows even with the photo date switch off.
        val off = Settings.Overlays(photoDate = false, photoPlace = false)
        val memoryOnly = OverlayFormat.infoLines(detail, 5, off, 4, locale)
        assertEquals(InfoLines(5, null, null, null, null), memoryOnly)
        assertFalse(memoryOnly.isEmpty)

        assertTrue(OverlayFormat.infoLines(null, null, all, 4, locale).isEmpty)
        assertTrue(OverlayFormat.infoLines(detail.copy(description = "  "), 0, off, 4, locale).isEmpty)
    }

    @Test
    fun textSizesTable() {
        assertEquals(OverlayTextSizes(64f, 22f, 16f), OverlayFormat.textSizes(TextSize.Small))
        assertEquals(OverlayTextSizes(88f, 28f, 20f), OverlayFormat.textSizes(TextSize.Medium))
        assertEquals(OverlayTextSizes(112f, 34f, 24f), OverlayFormat.textSizes(TextSize.Large))
    }

    @Test
    fun windowClassScalesSizes() {
        for (size in TextSize.entries) {
            val base = OverlayFormat.textSizes(size)
            assertEquals("the frame is unchanged", base, OverlayFormat.textSizes(size, WindowWidth.Expanded))
            val medium = OverlayFormat.textSizes(size, WindowWidth.Medium)
            val compact = OverlayFormat.textSizes(size, WindowWidth.Compact)
            assertTrue(compact.time < medium.time && medium.time < base.time)
            assertTrue(compact.date < medium.date && medium.date < base.date)
            assertTrue(compact.info < medium.info && medium.info < base.info)
        }
        // The setting still matters on a phone.
        assertTrue(
            OverlayFormat.textSizes(TextSize.Large, WindowWidth.Compact).time >
                OverlayFormat.textSizes(TextSize.Small, WindowWidth.Compact).time,
        )
        assertEquals(52.8f, OverlayFormat.textSizes(TextSize.Medium, WindowWidth.Compact).time, 0.01f)
    }

    @Test
    fun markerAndWeatherSizesScale() {
        val medium = OverlayFormat.textSizes(TextSize.Medium)
        val large = OverlayFormat.textSizes(TextSize.Large)
        assertEquals(medium.time * 0.36f, medium.marker, 0.001f)
        assertTrue(large.marker > medium.marker)
        assertEquals(medium.date * 1.4f, medium.weatherNow, 0.001f)
    }

    @Test
    fun weatherDetailJoinsConditionAndRange() {
        assertEquals("Rain · H 12° L 4°", OverlayFormat.weatherDetail("Rain", 12.2, 3.6))
        assertEquals("H 12° L 4°", OverlayFormat.weatherDetail(null, 12.0, 4.0))
        assertEquals("H 12° L 4°", OverlayFormat.weatherDetail(" ", 12.0, 4.0))
    }

    @Test
    fun backdropSourceMapsPanelIntoCroppedBitmap() {
        // 64x40 bitmap over a 1280x800 area: scale 20, no crop.
        assertEquals(
            SourceRect(48, 30, 8, 5),
            OverlayFormat.backdropSource(64, 40, 1280f, 800f, 960f, 600f, 160f, 100f),
        )
        // 40x40 bitmap over 1280x800: scale 32, 240 px cropped at top and bottom.
        assertEquals(
            SourceRect(0, 8, 10, 5),
            OverlayFormat.backdropSource(40, 40, 1280f, 800f, 0f, 0f, 320f, 160f),
        )
        // Clamped to the bitmap.
        assertEquals(
            SourceRect(63, 39, 1, 1),
            OverlayFormat.backdropSource(64, 40, 1280f, 800f, 2000f, 2000f, 100f, 100f),
        )
    }
}
