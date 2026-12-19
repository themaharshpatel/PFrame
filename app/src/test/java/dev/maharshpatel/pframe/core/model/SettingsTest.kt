package dev.maharshpatel.pframe.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class SettingsTest {

    private val json = Json { encodeDefaults = true }

    @Test
    fun defaultsMatchTheCatalog() {
        val s = Settings()
        assertEquals("", s.server.url)
        assertFalse(s.server.isConfigured)
        assertTrue(s.photos.useAllPhotos)
        assertEquals(MemoriesMode.MixIn, s.photos.memories)
        assertEquals(12, s.photos.refreshHours)
        assertEquals(45, s.slideshow.intervalSec)
        assertEquals(2000, s.slideshow.transitionMs)
        assertEquals(Transition.Crossfade, s.slideshow.transition)
        assertEquals("EEE, d MMM", s.overlays.datePattern)
        assertFalse(s.overlays.photoPeople)
        assertEquals(Corner.BottomLeft, s.overlays.clockCorner)
        assertEquals(Corner.BottomRight, s.overlays.infoCorner)
        assertEquals(OverlayStyle.Blur, s.overlays.style)
        assertNull(s.weather.place)
        assertEquals("https://api.open-meteo.com/v1/forecast", s.weather.apiUrl)
        assertFalse(s.schedule.enabled)
        assertEquals(7, s.schedule.days.size)
        assertEquals(ActiveWindow(LocalTime.of(7, 0), LocalTime.of(22, 0)), s.schedule.days[DayOfWeek.MONDAY])
        assertEquals(0.05f, s.schedule.dimLevel)
        assertEquals(Brightness.System, s.display.brightness)
        assertTrue(s.system.startOnBoot)
        assertEquals(5, s.system.bootDelaySec)
        assertEquals(500, s.system.cacheMb)
        assertTrue(45 in SettingsLimits.INTERVAL_SEC)
    }

    @Test
    fun nonDefaultSettingsRoundTripThroughJson() {
        val s = Settings(
            server = Settings.Server("https://immich.test", listOf(HeaderPair("X-Gate", "v")), "test-key", true),
            photos = Settings.Photos(
                useAllPhotos = false, albumIds = setOf("a"), dateFilter = DateFilter.Between(LocalDate.of(2020, 1, 2), null),
                minRating = 4, memories = MemoriesMode.First,
            ),
            weather = Settings.Weather(place = Place("Lisbon", null, "Portugal", 38.7, -9.1, "Europe/Lisbon"), units = Units.Imperial),
            schedule = Settings.Schedule(
                enabled = true,
                days = Settings.Schedule.DEFAULT_DAYS + (DayOfWeek.SUNDAY to null) +
                    (DayOfWeek.SATURDAY to ActiveWindow(LocalTime.of(22, 0), LocalTime.of(6, 30))),
            ),
            display = Settings.Display(Brightness.Manual(0.4f)),
        )
        val text = json.encodeToString(Settings.serializer(), s)
        assertEquals(s, json.decodeFromString(Settings.serializer(), text))
        assertTrue(text.contains("\"22:00\""))
    }

    @Test
    fun toStringMasksSecrets() {
        val s = Settings(server = Settings.Server("https://immich.test", listOf(HeaderPair("X-Gate", "gate-secret")), "test-key"))
        val text = s.toString()
        assertFalse(text.contains("test-key"))
        assertFalse(text.contains("gate-secret"))
        assertTrue(text.contains("X-Gate"))
    }

    @Test
    fun yearsAgoOnlyForMemoriesWithDates() {
        val today = LocalDate.of(2026, 12, 19)
        val taken = LocalDateTime.of(2016, 12, 19, 10, 0)
        assertEquals(10, yearsAgo(PhotoRef("a", 1, 1, taken, isMemory = true), today))
        assertNull(yearsAgo(PhotoRef("a", 1, 1, taken, isMemory = false), today))
        assertNull(yearsAgo(PhotoRef("a", 1, 1, null, isMemory = true), today))
    }

    @Test
    fun weatherNowRoundTrips() {
        val w = WeatherNow(1.0, 2.0, 0.5, Units.Metric, 3, false, Instant.parse("2026-12-19T09:00:00Z"))
        assertEquals(w, json.decodeFromString(WeatherNow.serializer(), json.encodeToString(WeatherNow.serializer(), w)))
    }
}
