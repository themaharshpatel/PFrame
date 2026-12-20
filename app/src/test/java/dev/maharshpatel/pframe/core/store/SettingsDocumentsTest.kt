package dev.maharshpatel.pframe.core.store

import android.os.Build
import androidx.test.core.app.ApplicationProvider
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Settings export and import through streams and picked documents (F01 section 5, phones and
 * tablets 2026-12-20): same JSON as the file export, no storage permission, never throws, and
 * the picker is used only on Android 11+.
 */
@RunWith(RobolectricTestRunner::class)
class SettingsDocumentsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val configured = Settings(
        server = Settings.Server(
            url = "https://immich.test",
            headers = listOf(HeaderPair("X-Gate", "gate-secret")),
            apiKey = "test-key",
            isConfigured = true,
        ),
        slideshow = Settings.Slideshow(intervalSec = 120),
    )

    @Test
    fun streamExportWithoutSecretsHasNoKeyAndNeedsNoStorageAccess() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.storage.granted = false
        h.repo.firstLoaded()
        h.repo.update { configured }
        val out = ByteArrayOutputStream()
        assertEquals(Outcome.Ok(Unit), h.repo.exportTo(out))
        val text = out.toString(Charsets.UTF_8.name())
        assertFalse(text.contains("test-key"))
        assertFalse(text.contains("gate-secret"))
        assertTrue(text.contains("\"appVersion\": \"0.1.0-test\""))

        val imported = (h.repo.importFrom(ByteArrayInputStream(out.toByteArray())) as Outcome.Ok).value
        assertEquals("", imported.server.apiKey)
        assertEquals(listOf(""), imported.server.headers.map { it.value })
        assertFalse(imported.server.isConfigured)
        assertEquals(120, imported.slideshow.intervalSec)
        h.close()
    }

    @Test
    fun streamExportMatchesTheFileExportAndKeepsSecretsWhenAsked() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.repo.firstLoaded()
        h.repo.update { configured }
        val file = File(tmp.newFolder(), "pframe-settings.json")
        h.repo.exportTo(file, includeSecrets = true)
        val out = ByteArrayOutputStream()
        h.repo.exportTo(out, includeSecrets = true)
        assertEquals(file.readText(), out.toString(Charsets.UTF_8.name()))

        val imported = (h.repo.importFrom(ByteArrayInputStream(out.toByteArray())) as Outcome.Ok).value
        assertEquals(configured.server.copy(isConfigured = false), imported.server)
        h.close()
    }

    @Test
    fun streamFailuresAreOutcomesNotExceptions() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.repo.firstLoaded()
        val broken = object : OutputStream() {
            override fun write(b: Int) = throw IOException("disk full")
        }
        assertTrue(h.repo.exportTo(broken) is Outcome.Err)
        val unreadable = object : InputStream() {
            override fun read(): Int = throw IOException("gone")
        }
        assertTrue(h.repo.importFrom(unreadable) is Outcome.Err)
        assertTrue(h.repo.importFrom(ByteArrayInputStream("hello".toByteArray())) is Outcome.Err)
        h.close()
    }

    @Test
    fun pickerOnlyFromAndroid11() {
        assertFalse(SettingsDocuments.usePicker(Build.VERSION_CODES.Q))
        assertTrue(SettingsDocuments.usePicker(Build.VERSION_CODES.R))
        assertTrue(SettingsDocuments.usePicker(36))
    }

    @Test
    @Config(sdk = [29])
    fun theFrameKeepsTheFixedFile() {
        val docs = StoreModule.createSettingsDocuments(ApplicationProvider.getApplicationContext(), RepoStub, FakeDispatcherProvider(Dispatchers.IO))
        assertFalse(docs.usePicker)
        assertTrue(SettingsFiles.defaultFile().path.replace('\\', '/').endsWith("/PFrame/pframe-settings.json"))
    }

    @Test
    @Config(sdk = [Config.NEWEST_SDK])
    fun newerAndroidUsesThePicker() {
        val docs = StoreModule.createSettingsDocuments(ApplicationProvider.getApplicationContext(), RepoStub, FakeDispatcherProvider(Dispatchers.IO))
        assertTrue(docs.usePicker)
    }

    @Test
    fun documentsRoundTripThroughTheContentResolver() = runBlocking {
        val h = RepoHarness(tmp.newFolder())
        h.repo.firstLoaded()
        h.repo.update { configured }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val docs = AndroidSettingsDocuments(context, h.repo, FakeDispatcherProvider(Dispatchers.IO))
        val resolver = shadowOf(context.contentResolver)
        val written = ByteArrayOutputStream()
        val uri = android.net.Uri.parse("content://documents.test/picked.json")
        resolver.registerOutputStream(uri, written)
        assertEquals(Outcome.Ok(Unit), docs.exportTo(uri.toString(), includeSecrets = false))
        val text = written.toString(Charsets.UTF_8.name())
        assertTrue(text.trimEnd().endsWith("}"))
        assertFalse(text.contains("test-key"))

        resolver.registerInputStream(uri, ByteArrayInputStream(written.toByteArray()))
        val imported = (docs.importFrom(uri.toString()) as Outcome.Ok).value
        assertEquals("https://immich.test", imported.server.url)

        // No provider for the URI: an Outcome, not an exception.
        assertTrue(docs.importFrom("content://documents.test/none.json") is Outcome.Err)
        h.close()
    }

    /** Repository stub for [SettingsDocuments.usePicker] checks; never called. */
    private object RepoStub : dev.maharshpatel.pframe.core.contracts.SettingsRepository by
        dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository()
}
