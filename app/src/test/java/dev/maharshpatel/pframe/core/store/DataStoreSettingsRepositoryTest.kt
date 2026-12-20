package dev.maharshpatel.pframe.core.store

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.maharshpatel.pframe.core.log.Redactor
import dev.maharshpatel.pframe.core.model.ActiveWindow
import dev.maharshpatel.pframe.core.model.BlurStrength
import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.Corner
import dev.maharshpatel.pframe.core.model.DateFilter
import dev.maharshpatel.pframe.core.model.FitMode
import dev.maharshpatel.pframe.core.model.FrameMode
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.InactiveMode
import dev.maharshpatel.pframe.core.model.MemoriesMode
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.OverlayStyle
import dev.maharshpatel.pframe.core.model.OverlayTextColor
import dev.maharshpatel.pframe.core.model.PhotoOrder
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.TextSize
import dev.maharshpatel.pframe.core.model.Transition
import dev.maharshpatel.pframe.core.model.Units
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class DataStoreSettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val nonDefault = Settings(
        server = Settings.Server(
            url = "https://immich.test",
            headers = listOf(HeaderPair("X-Gate", "gate-secret-1"), HeaderPair("CF-Access-Client-Id", "gate-secret-2")),
            apiKey = "test-key",
            isConfigured = true,
        ),
        photos = Settings.Photos(
            useAllPhotos = false,
            albumIds = setOf("album-1", "album-2"),
            personIds = setOf("person-1"),
            favoritesOnly = true,
            memories = MemoriesMode.First,
            includeArchived = true,
            excludedAlbumIds = setOf("album-x"),
            excludedPersonIds = setOf("person-x"),
            skipHiddenPeople = false,
            dateFilter = DateFilter.Between(LocalDate.of(2020, 1, 2), null),
            minRating = 3,
            order = PhotoOrder.NewestFirst,
            refreshHours = 24,
        ),
        slideshow = Settings.Slideshow(
            intervalSec = 120,
            transition = Transition.Slide,
            transitionMs = 800,
            fitMode = FitMode.FillCrop,
            blurStrength = BlurStrength.Strong,
            splitPortraits = false,
        ),
        overlays = Settings.Overlays(
            clock = false, use24h = true, datePattern = "d.M.yyyy", weather = false,
            photoDate = false, photoPlace = false, photoPeople = true, photoDescription = true,
            clockCorner = Corner.TopLeft, infoCorner = Corner.TopRight,
            style = OverlayStyle.Solid, textSize = TextSize.Large, textColor = OverlayTextColor.White,
        ),
        weather = Settings.Weather(
            place = Place("Lisbon", "Lisboa", "Portugal", 38.72, -9.14, "Europe/Lisbon"),
            units = Units.Imperial,
            apiUrl = "https://weather.test/v1/forecast",
            geocodingUrl = "https://weather.test/v1/search",
        ),
        schedule = Settings.Schedule(
            enabled = true,
            days = Settings.Schedule.DEFAULT_DAYS + (DayOfWeek.SUNDAY to null) +
                (DayOfWeek.SATURDAY to ActiveWindow(LocalTime.of(22, 0), LocalTime.of(6, 30))),
            inactiveMode = InactiveMode.Dimmed,
            dimLevel = 0.2f,
        ),
        display = Settings.Display(Brightness.Manual(0.7f)),
        system = Settings.System(
            startOnBoot = false, bootDelaySec = 30, restartAfterCrash = false, useAsHome = true,
            previousHome = "com.example.launcher/.Home", cacheMb = 1000, setupHintShown = true,
            frameMode = FrameMode.Off,
        ),
    )

    @Test
    fun nonDefaultSettingsRoundTripThroughDataStore() = runBlocking {
        val dir = tmp.newFolder()
        val keys = PlainKeyProvider()
        val first = RepoHarness(dir, keys)
        first.repo.firstLoaded()
        first.repo.update { nonDefault }
        assertEquals(nonDefault, first.repo.settings.value)
        first.close()

        val second = RepoHarness(dir, keys)
        assertEquals(nonDefault, second.repo.firstLoaded())
        second.close()
    }

    @Test
    fun emptyFileGivesDefaults() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        assertEquals(Settings(), h.repo.firstLoaded())
        h.close()
    }

    @Test
    fun missingKeysGiveDefaultsAndBadEnumGivesDefault() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.dataStore.edit {
            it[stringPreferencesKey("slideshow.transition")] = "Teleport"
            it[stringPreferencesKey("photos.memories")] = "Always"
            it[stringPreferencesKey("display.brightness")] = "{not json"
            it[intPreferencesKey("slideshow.intervalSec")] = 90
        }
        val s = h.repo.settings.first { it.slideshow.intervalSec == 90 }
        assertEquals(Settings().copy(slideshow = Settings.Slideshow(intervalSec = 90)), s)
        assertEquals(Transition.Crossfade, s.slideshow.transition)
        assertEquals(MemoriesMode.MixIn, s.photos.memories)
        h.close()
    }

    @Test
    fun updateValidatesAndClamps() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.repo.firstLoaded()
        h.repo.update {
            it.copy(
                server = it.server.copy(url = "immich.test/api/"),
                slideshow = it.slideshow.copy(intervalSec = 5),
            )
        }
        assertEquals("https://immich.test", h.repo.settings.value.server.url)
        assertEquals(10, h.repo.settings.value.slideshow.intervalSec)
        h.repo.update { it.copy(server = it.server.copy(url = "http://immich.test")) }
        assertEquals("https://immich.test", h.repo.settings.value.server.url)
        h.close()
    }

    @Test
    fun sequentialUpdatesBuildOnEachOther() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.repo.firstLoaded()
        repeat(5) { h.repo.update { s -> s.copy(slideshow = s.slideshow.copy(intervalSec = s.slideshow.intervalSec + 10)) } }
        assertEquals(95, h.repo.settings.value.slideshow.intervalSec)
        h.close()
    }

    @Test
    fun secretsAreEncryptedOnDiskAndReEncryptedOnlyWhenChanged() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.repo.firstLoaded()
        h.repo.update { nonDefault }
        assertEquals(1, h.secretStore.encrypts)
        h.repo.update { it.copy(slideshow = it.slideshow.copy(intervalSec = 60)) }
        assertEquals(1, h.secretStore.encrypts)
        h.repo.update { it.copy(server = it.server.copy(apiKey = "test-key-2")) }
        assertEquals(2, h.secretStore.encrypts)
        h.repo.update { it.copy(server = it.server.copy(headers = it.server.headers.map { p -> p.copy(value = p.value + "x") })) }
        assertEquals(3, h.secretStore.encrypts)

        val raw = h.file.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(raw.contains("test-key"))
        assertFalse(raw.contains("gate-secret"))
        assertTrue(raw.contains("X-Gate"))
        h.close()
    }

    @Test
    fun undecryptableSecretsGiveEmptySecretsAndNotConfigured() = runBlocking {
        val dir = tmp.newFolder()
        val first = RepoHarness(dir)
        first.repo.firstLoaded()
        first.repo.update { nonDefault }
        first.close()

        // A new key, as after a key store reset.
        val second = RepoHarness(dir, PlainKeyProvider())
        val s = second.repo.firstLoaded()
        assertEquals("", s.server.apiKey)
        assertEquals(listOf("", ""), s.server.headers.map { it.value })
        assertEquals(listOf("X-Gate", "CF-Access-Client-Id"), s.server.headers.map { it.name })
        assertFalse(s.server.isConfigured)
        assertEquals("https://immich.test", s.server.url)
        assertEquals(nonDefault.slideshow, s.slideshow)

        // Setup enters secrets again: they are stored with the new key.
        second.repo.update { it.copy(server = it.server.copy(apiKey = "test-key", isConfigured = true)) }
        assertEquals("test-key", second.repo.settings.value.server.apiKey)
        assertTrue(second.repo.settings.value.server.isConfigured)
        second.close()
    }

    @Test
    fun redactorGetsNewKeyAfterUpdate() = runBlocking {
        val redactor = Redactor()
        val h = RepoHarness(tmp.newFolder(), redactor = redactor)
        h.repo.firstLoaded()
        assertEquals("key test-key", redactor.redact("key test-key"))
        h.repo.update { it.copy(server = it.server.copy(apiKey = "test-key", headers = listOf(HeaderPair("X-Gate", "gate-secret")))) }
        assertEquals("key *** gate ***", redactor.redact("key test-key gate gate-secret"))
        h.repo.update { it.copy(server = it.server.copy(apiKey = "test-key-new")) }
        assertEquals("***", redactor.redact("test-key-new"))
        h.close()
    }

    @Test
    fun exportWithoutSecretsHasNoKeyAndImportLeavesSecretsEmpty() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.repo.firstLoaded()
        h.repo.update { nonDefault }
        val out = java.io.File(tmp.newFolder(), "PFrame/pframe-settings.json")

        assertEquals(Outcome.Ok(Unit), h.repo.exportTo(out))
        val text = out.readText()
        assertFalse(text.contains("test-key"))
        assertFalse(text.contains("gate-secret"))
        assertTrue(text.contains("\"exportedAt\""))
        assertTrue(text.contains("\"appVersion\": \"0.1.0-test\""))
        assertTrue(text.contains("\"schemaVersion\": 1"))

        val imported = (h.repo.importFrom(out) as Outcome.Ok).value
        assertEquals("", imported.server.apiKey)
        assertEquals(listOf("", ""), imported.server.headers.map { it.value })
        assertFalse(imported.server.isConfigured)
        assertEquals(nonDefault.server.url, imported.server.url)
        assertEquals(nonDefault.photos, imported.photos)
        assertEquals(nonDefault.schedule, imported.schedule)
        assertEquals(nonDefault.display, imported.display)
        // Import does not apply.
        assertEquals(nonDefault, h.repo.settings.value)
        h.close()
    }

    @Test
    fun exportWithSecretsRestoresThemOnImport() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.repo.firstLoaded()
        h.repo.update { nonDefault }
        val out = java.io.File(tmp.newFolder(), "pframe-settings.json")
        assertEquals(Outcome.Ok(Unit), h.repo.exportTo(out, includeSecrets = true))
        assertTrue(out.readText().contains("test-key"))
        val imported = (h.repo.importFrom(out) as Outcome.Ok).value
        assertEquals(nonDefault.copy(server = nonDefault.server.copy(isConfigured = false)), imported)
        h.close()
    }

    @Test
    fun importRejectsBadFiles() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        val dir = tmp.newFolder()
        val missing = java.io.File(dir, "none.json")
        assertTrue(h.repo.importFrom(missing) is Outcome.Err)
        val garbage = java.io.File(dir, "garbage.json").apply { writeText("hello") }
        assertTrue(h.repo.importFrom(garbage) is Outcome.Err)
        val badUrl = java.io.File(dir, "bad.json").apply {
            writeText("""{"schemaVersion":1,"settings":{"server":{"url":"http://immich.test"}}}""")
        }
        assertTrue(h.repo.importFrom(badUrl) is Outcome.Err)
        val badHeader = java.io.File(dir, "header.json").apply {
            writeText("""{"settings":{"server":{"url":"immich.test","headers":[{"name":"x-api-key","value":""}]}}}""")
        }
        assertTrue(h.repo.importFrom(badHeader) is Outcome.Err)
        val unknownEnum = java.io.File(dir, "enum.json").apply {
            writeText("""{"settings":{"slideshow":{"transition":"Teleport","intervalSec":3},"extra":1}}""")
        }
        val s = (h.repo.importFrom(unknownEnum) as Outcome.Ok).value
        assertEquals(Transition.Crossfade, s.slideshow.transition)
        assertEquals(10, s.slideshow.intervalSec)
        h.close()
    }

    @Test
    fun exportAndImportNeedStorageAccess() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.storage.granted = false
        val out = java.io.File(tmp.newFolder(), "pframe-settings.json")
        assertTrue(h.repo.exportTo(out) is Outcome.Err)
        assertFalse(out.exists())
        assertTrue(h.repo.importFrom(out) is Outcome.Err)
        h.close()
    }
}
