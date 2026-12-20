package dev.maharshpatel.pframe.settings

import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.SettingsLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** Pure rules: catalog lists, date patterns, slider steps, server draft rules, import merge, formats. */
class SettingsRulesTest {

    private val server = Settings.Server(url = "https://immich.test", apiKey = "test-key", headers = listOf(HeaderPair("X-A", "1")))

    @Test
    fun datePatternListOnlyHoldsPatternsThatFormat() {
        val times = listOf(
            ZonedDateTime.of(2026, 12, 20, 9, 5, 0, 0, ZoneId.of("Europe/London")),
            ZonedDateTime.of(2024, 2, 29, 23, 59, 0, 0, ZoneId.of("America/New_York")),
        )
        for (locale in listOf(Locale.UK, Locale.US, Locale.GERMANY, Locale.JAPAN)) {
            for (pattern in SettingsCatalog.DATE_PATTERNS) {
                for (t in times) assertNotNull("$pattern in $locale", SettingsFormat.datePattern(pattern, t, locale))
            }
        }
        assertEquals(5, SettingsCatalog.DATE_PATTERNS.size)
        assertTrue(Settings.Overlays.DEFAULT_DATE_PATTERN in SettingsCatalog.DATE_PATTERNS)
        assertNull(SettingsFormat.datePattern("EEE, d MMM {", times[0], Locale.UK))
        assertEquals("Sun, 20 Dec", SettingsFormat.datePattern("EEE, d MMM", times[0], Locale.UK))
    }

    @Test
    fun catalogCoversEveryGroupInOrderWithUniqueIds() {
        assertEquals(
            listOf("Server", "Photos", "Slideshow", "Overlays", "Weather", "Schedule", "System", "About"),
            SettingsGroup.entries.map { it.name },
        )
        val ids = SettingsCatalog.rows.map { it.id }
        assertEquals(ids.toSet().size, ids.size)
        SettingsGroup.entries.forEach { assertTrue(it.name, SettingsCatalog.rowsOf(it).isNotEmpty()) }
        assertEquals(SettingsCatalog.rows, SettingsCatalog.rows.sortedBy { it.group.ordinal })
    }

    @Test
    fun sliderStepsStayInsideTheLimits() {
        assertEquals(listOf(10, 15, 20, 30, 45, 60, 120, 180, 300, 600), SettingsCatalog.INTERVAL_STEPS)
        assertTrue(SettingsCatalog.INTERVAL_STEPS.all { it in SettingsLimits.INTERVAL_SEC })
        assertTrue(SettingsCatalog.CACHE_STEPS.all { it in SettingsLimits.CACHE_MB })
        assertEquals(100, SettingsCatalog.CACHE_STEPS.first())
        assertEquals(4096, SettingsCatalog.CACHE_STEPS.last())
        assertTrue(SettingsCatalog.REFRESH_HOURS.all { it in SettingsLimits.REFRESH_HOURS })
        assertEquals(4, SettingsCatalog.nearestStep(SettingsCatalog.INTERVAL_STEPS, 45))
        assertEquals(5, SettingsCatalog.nearestStep(SettingsCatalog.INTERVAL_STEPS, 70))
        assertEquals(2, SettingsCatalog.nearestStep(SettingsCatalog.CACHE_STEPS, 500))
    }

    @Test
    fun equivalentServerTextIsNoChange() {
        assertFalse(SettingsDraft.serverChanged(server, server.copy(url = "immich.test/")))
        assertFalse(SettingsDraft.serverChanged(server, server.copy(url = "https://IMMICH.test/api", headers = server.headers + HeaderPair("", ""))))
        assertFalse(SettingsDraft.serverChanged(server, server.copy(isConfigured = !server.isConfigured)))
        assertTrue(SettingsDraft.serverChanged(server, server.copy(url = "https://other.test")))
        assertTrue(SettingsDraft.serverChanged(server, server.copy(apiKey = "x")))
        assertTrue(SettingsDraft.serverChanged(server, server.copy(headers = listOf(HeaderPair("X-A", "2")))))
        assertTrue(SettingsDraft.serverChanged(server, server.copy(url = "not a url")))
    }

    @Test
    fun serverValidationUsesF01Rules() {
        assertEquals(Outcome.Ok(server), SettingsDraft.validateServer(server.copy(url = " immich.test/api ", headers = listOf(HeaderPair(" X-A ", "1")))))
        assertEquals(Outcome.Err(Failure.BadResponse("https required")), SettingsDraft.validateServer(server.copy(url = "http://immich.test")))
        assertTrue(SettingsDraft.validateServer(server.copy(headers = listOf(HeaderPair("x-api-key", "1")))) is Outcome.Err)
        assertTrue(SettingsDraft.validateServer(server.copy(headers = listOf(HeaderPair("Bad Name", "1")))) is Outcome.Err)
        assertEquals(
            Outcome.Err(Failure.BadResponse(SettingsDraft.VALUE_NEEDED)),
            SettingsDraft.validateServer(server.copy(headers = listOf(HeaderPair("X-B", "")))),
        )
        assertEquals(Outcome.Err(Failure.BadResponse(SettingsDraft.API_KEY_EMPTY)), SettingsDraft.validateServer(server.copy(apiKey = " ")))
        assertNull(SettingsDraft.headerError(HeaderPair("", "")))
        assertNotNull(SettingsDraft.urlError(""))
    }

    @Test
    fun mergeKeepsValuesOtherScreensOwn() {
        val place = Place("Lisbon", lat = 38.7, lon = -9.1)
        val current = Settings(
            server = server.copy(isConfigured = true),
            weather = Settings.Weather(place = place),
            system = Settings.System(useAsHome = true, previousHome = "com.a/.Home", setupHintShown = true),
        )
        val draft = Settings(weather = Settings.Weather(apiUrl = "ftp://x"), system = Settings.System(bootDelaySec = 30))
        val merged = SettingsDraft.merge(current, draft, current.server)
        assertEquals(current.server, merged.server)
        assertEquals(place, merged.weather.place)
        assertEquals(Settings.Weather.DEFAULT_API_URL, merged.weather.apiUrl) // invalid URL keeps the current one
        assertEquals(current.system.copy(bootDelaySec = 30), merged.system)
        assertTrue(SettingsDraft.isValidServiceUrl("https://weather.example.com/v1/forecast"))
        assertFalse(SettingsDraft.isValidServiceUrl("http://weather.example.com"))
    }

    @Test
    fun importKeepsSecretsOfTheSameServerOnly() {
        val current = Settings(server = server.copy(isConfigured = true), system = Settings.System(useAsHome = true))
        val fileSame = Settings(server = Settings.Server(url = server.url, headers = listOf(HeaderPair("x-a", ""))))
        val same = SettingsDraft.mergeImport(current, fileSame)
        assertEquals("test-key", same.server.apiKey)
        assertEquals(listOf(HeaderPair("x-a", "1")), same.server.headers)
        assertTrue(same.system.useAsHome)

        val other = SettingsDraft.mergeImport(current, Settings(server = Settings.Server(url = "https://other.test")))
        assertEquals("", other.server.apiKey)
        assertTrue(SettingsDraft.serverChanged(current.server, other.server))

        val noServer = SettingsDraft.mergeImport(current, Settings())
        assertEquals(current.server, noServer.server)
    }

    @Test
    fun formats() {
        assertEquals("12\u00A0345", SettingsFormat.count(12345))
        assertEquals("7", SettingsFormat.count(7))
        assertEquals("07:05", SettingsFormat.time(LocalTime.of(7, 5)))
        assertEquals("38.7167", SettingsFormat.coordinate(38.71667))
        assertEquals("5 %", SettingsFormat.percent(0.05f))
        assertEquals("500 MB", SettingsFormat.megabytes(500))
        assertEquals("1.5 GB", SettingsFormat.megabytes(1500))
        assertEquals("4 GB", SettingsFormat.megabytes(4096))
        assertEquals("42 MB", SettingsFormat.bytes(42_000_000))
        assertEquals("1.2 GB", SettingsFormat.bytes(1_200_000_000))
    }

    @Test
    fun testLinesUseSetupChecklist() {
        // F13: settings shows F08's checklist; the failed step follows F08 section 3.
        fun failedLine(f: Failure) = dev.maharshpatel.pframe.setup.checklist(TestLines.asSetupState(TestState.Done(Outcome.Err(f))))
            .single { it.status == dev.maharshpatel.pframe.setup.CheckStatus.Failed }.check.ordinal
        assertEquals(0, failedLine(Failure.Unreachable()))
        assertEquals(1, failedLine(Failure.ServerTooOld(dev.maharshpatel.pframe.core.model.SemVer(1, 0, 0), dev.maharshpatel.pframe.core.model.SemVer(3, 4, 0))))
        assertEquals(2, failedLine(Failure.InvalidApiKey))
        assertEquals(2, failedLine(Failure.MissingPermission("/api/x")))
        assertEquals(dev.maharshpatel.pframe.setup.TestState.Idle, TestLines.asSetupState(TestState.Idle))
        assertEquals(LineMark.Ok, TestLines.mark(dev.maharshpatel.pframe.setup.CheckStatus.Passed))
    }

    @Test
    fun logPullCommand() {
        assertEquals("adb pull /sdcard/Android/data/dev.maharshpatel.pframe/files/logs", LogViewerViewModel.pullCommand(null))
        assertEquals("adb pull ${File("logs").path}", LogViewerViewModel.pullCommand(File("logs")))
    }
}
