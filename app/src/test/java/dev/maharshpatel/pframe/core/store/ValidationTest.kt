package dev.maharshpatel.pframe.core.store

import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.DateFilter
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationTest {

    @Test
    fun headerNameTable() {
        val table = listOf(
            "X-Gate-Token" to true,
            "CF-Access-Client-Id" to true,
            "" to false,
            "X Gate" to false,
            "X:Gate" to false,
            "x-api-key" to false,
            "X-API-KEY" to false,
            "Host" to false,
        )
        for ((name, ok) in table) {
            assertEquals("'$name'", ok, HeaderNames.validate(name) is Outcome.Ok)
        }
    }

    @Test
    fun urlNormalisationTable() {
        val table = listOf(
            "photos.example.com" to "https://photos.example.com",
            "https://photos.example.com/" to "https://photos.example.com",
            "https://photos.example.com/api" to "https://photos.example.com",
            "  https://photos.example.com/api/  " to "https://photos.example.com",
            "https://x:2283/sub/" to "https://x:2283/sub",
            "http://x" to null,
            "HTTP://x" to null,
            "ftp://x" to null,
            "" to null,
            "https://" to null,
        )
        for ((input, expected) in table) {
            val r = ServerUrl.normalizeToString(input)
            if (expected == null) {
                assertTrue("'$input' should be refused, got $r", r is Outcome.Err)
            } else {
                assertEquals("'$input'", Outcome.Ok(expected), r)
            }
        }
    }

    @Test
    fun normalizeReturnsHttpUrlWithPort() {
        val url = (ServerUrl.normalize("https://x:2283/sub/") as Outcome.Ok).value
        assertEquals("x", url.host)
        assertEquals(2283, url.port)
    }

    @Test
    fun numbersAreClamped() {
        val s = SettingsRules.clamp(
            Settings(
                photos = Settings.Photos(minRating = 9, refreshHours = 0, dateFilter = DateFilter.LastDays(0)),
                slideshow = Settings.Slideshow(intervalSec = 1, transitionMs = 99_999),
                schedule = Settings.Schedule(dimLevel = 0.9f),
                display = Settings.Display(Brightness.Manual(0f)),
                system = Settings.System(bootDelaySec = 600, cacheMb = 1),
            ),
        )
        assertEquals(5, s.photos.minRating)
        assertEquals(1, s.photos.refreshHours)
        assertEquals(DateFilter.LastDays(1), s.photos.dateFilter)
        assertEquals(10, s.slideshow.intervalSec)
        assertEquals(5000, s.slideshow.transitionMs)
        assertEquals(0.5f, s.schedule.dimLevel)
        assertEquals(Brightness.Manual(0.01f), s.display.brightness)
        assertEquals(60, s.system.bootDelaySec)
        assertEquals(100, s.system.cacheMb)
    }

    @Test
    fun sanitizeUpdateKeepsPreviousOnBadUrlOrHeader() {
        val prev = Settings(server = Settings.Server("https://immich.test", listOf(HeaderPair("X-A", "v")), "test-key"))
        val (s1, r1) = SettingsRules.sanitizeUpdate(prev, prev.copy(server = prev.server.copy(url = "http://immich.test")))
        assertEquals("https://immich.test", s1.server.url)
        assertTrue(r1 != null)
        val (s2, r2) = SettingsRules.sanitizeUpdate(prev, prev.copy(server = prev.server.copy(headers = listOf(HeaderPair("Host", "x")))))
        assertEquals(prev.server.headers, s2.server.headers)
        assertTrue(r2 != null)
        val (s3, r3) = SettingsRules.sanitizeUpdate(prev, prev.copy(server = prev.server.copy(url = "immich.test/api/")))
        assertEquals("https://immich.test", s3.server.url)
        assertEquals(null, r3)
    }
}
