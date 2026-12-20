package dev.maharshpatel.pframe.setup

import androidx.lifecycle.SavedStateHandle
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.contracts.fakes.FakePhotoPool
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.MemoriesMode
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.SemVer
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.store.FakeSettingsDocuments
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** F08 section 6: Next rules, Test connection saving, error texts, resume, import, finish. */
@OptIn(ExperimentalCoroutinesApi::class)
class SetupViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val settings = FakeSettingsRepository()
    private val immich = RecordingImmich()
    private val pool = FakePhotoPool()
    private val store = InMemorySetupDraftStore()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.newVm(
        handle: SavedStateHandle = SavedStateHandle(),
        importFile: File = File("missing.json"),
    ): SetupViewModel {
        val vm = SetupViewModel(settings, immich, { pool }, store, handle, CoroutineScope(dispatcher), { importFile }, FakeSettingsDocuments(settings))
        runCurrent()
        return vm
    }

    private fun TestScope.toKeyStep(vm: SetupViewModel, url: String = "photos.example.com") {
        vm.next()
        vm.onUrlChange(url)
        vm.next()
        vm.next()
        runCurrent()
        assertEquals(SetupStep.Key, vm.state.value.step)
    }

    @Test
    fun nextRulesPerStep() = runTest(dispatcher) {
        val vm = newVm()
        val s = { vm.state.value }
        assertEquals(SetupStep.Welcome, s().step)
        assertTrue("welcome: always", s().canGoNext)
        vm.next()

        assertEquals(SetupStep.Server, s().step)
        assertFalse("empty URL", s().canGoNext)
        vm.onUrlChange("http://photos.example.com")
        assertFalse("http refused", s().canGoNext)
        assertEquals(UiText(R.string.setup_server_error_https), (s().urlCheck as UrlCheck.Invalid).error)
        vm.onUrlChange("ftp://photos.example.com")
        assertEquals(UiText(R.string.setup_server_error_scheme), (s().urlCheck as UrlCheck.Invalid).error)
        vm.onUrlChange("https://")
        assertEquals(UiText(R.string.setup_server_error_invalid), (s().urlCheck as UrlCheck.Invalid).error)
        vm.next()
        assertEquals("Next is ignored while disabled", SetupStep.Server, s().step)
        vm.onUrlChange(" Photos.Example.com/api/ ")
        assertTrue(s().canGoNext)
        assertEquals("https://photos.example.com/api", (s().urlCheck as UrlCheck.Valid).apiUrl)
        vm.next()

        assertEquals(SetupStep.Headers, s().step)
        assertTrue("no headers: Skip", s().canGoNext)
        val id = vm.addHeader()
        assertFalse("empty name", s().canGoNext)
        assertEquals(UiText(R.string.setup_headers_error_name_needed), s().rowProblems.single().name)
        vm.onHeaderName(id, "bad name")
        assertEquals(UiText(R.string.setup_headers_error_name_chars), s().rowProblems.single().name)
        vm.onHeaderName(id, "X-API-Key")
        assertEquals(UiText(R.string.setup_headers_error_name_reserved, listOf("X-API-Key")), s().rowProblems.single().name)
        vm.onHeaderName(id, "X-Gate")
        assertFalse("name without value", s().canGoNext)
        assertEquals(UiText(R.string.setup_headers_error_value_needed), s().rowProblems.single().value)
        vm.onHeaderValue(id, "secret")
        assertTrue(s().canGoNext)
        vm.next()

        assertEquals(SetupStep.Key, s().step)
        assertFalse("key: not tested", s().canGoNext)
        assertFalse("no key yet", s().canTest)
        vm.onApiKeyChange("test-key")
        assertTrue(s().canTest)
        vm.testConnection()
        assertEquals(TestState.Running, s().test)
        assertFalse(s().canGoNext)
        runCurrent()
        assertTrue("passed", s().canGoNext)
        vm.next()

        assertEquals(SetupStep.Photos, s().step)
        assertTrue(s().canGoNext)
        vm.onPhotosChange(Settings.Photos(useAllPhotos = false))
        assertTrue("photos: always", s().canGoNext)
        vm.next()

        assertEquals(SetupStep.Location, s().step)
        assertTrue(s().canGoNext)
        vm.back()
        assertEquals(SetupStep.Photos, s().step)
    }

    @Test
    fun testSuccessSavesSecretsAndIsConfigured() = runTest(dispatcher) {
        val vm = newVm()
        vm.next()
        vm.onUrlChange("photos.example.com/")
        vm.next()
        val id = vm.addHeader()
        vm.onHeaderName(id, " X-Gate ")
        vm.onHeaderValue(id, "gate-value")
        vm.next()
        vm.onApiKeyChange("test-key")
        runCurrent()
        assertEquals("nothing saved before the test", Settings(), settings.settings.value)

        vm.testConnection()
        runCurrent()

        val headers = listOf(HeaderPair("X-Gate", "gate-value"))
        assertEquals(listOf(TestCall("https://photos.example.com", headers, "test-key")), immich.calls)
        assertEquals(
            Settings.Server(url = "https://photos.example.com", headers = headers, apiKey = "test-key", isConfigured = true),
            settings.settings.value.server,
        )
        assertTrue(vm.state.value.test is TestState.Passed)
        assertTrue("secrets are not in the disk draft", store.draft!!.toString().let { "gate-value" !in it && "test-key" !in it })
    }

    @Test
    fun testFailureSavesNothing() = runTest(dispatcher) {
        val vm = newVm()
        toKeyStep(vm)
        vm.onApiKeyChange("test-key")
        immich.failWith(Failure.InvalidApiKey)
        vm.testConnection()
        runCurrent()
        assertEquals(TestState.Failed(Failure.InvalidApiKey), vm.state.value.test)
        assertEquals(0, settings.updateCount)
        assertEquals(Settings(), settings.settings.value)
        assertFalse(vm.state.value.canGoNext)
        val lines = checklist(vm.state.value.test)
        assertEquals(
            listOf(CheckStatus.Passed, CheckStatus.Passed, CheckStatus.Failed, CheckStatus.Pending),
            lines.map { it.status },
        )
        assertEquals(UiText(R.string.setup_error_api_key), lines[2].detail)
    }

    @Test
    fun editingAfterPassNeedsANewTest() = runTest(dispatcher) {
        val vm = newVm()
        toKeyStep(vm)
        vm.onApiKeyChange("test-key")
        vm.testConnection()
        runCurrent()
        assertTrue(vm.state.value.canGoNext)
        vm.onApiKeyChange("other-key")
        assertEquals(TestState.Idle, vm.state.value.test)
        assertFalse(vm.state.value.canGoNext)
    }

    @Test
    fun missingPermissionsWarnButDoNotBlock() = runTest(dispatcher) {
        val vm = newVm()
        toKeyStep(vm)
        vm.onApiKeyChange("test-key")
        immich.answer = Outcome.Ok(ServerInfo(SemVer(3, 4, 2), "Owner", "o@example.com", listOf("asset.statistics", "memory.read")))
        vm.testConnection()
        runCurrent()
        assertTrue(vm.state.value.canGoNext)
        val lines = checklist(vm.state.value.test)
        assertEquals(UiText(R.string.setup_check_version_value, listOf("3.4.2")), lines[1].detail)
        assertEquals(UiText(R.string.setup_check_key_value, listOf("Owner")), lines[2].detail)
        assertEquals(CheckStatus.Warning, lines[3].status)
        assertEquals(UiText(R.string.setup_check_permissions_missing, listOf("asset.statistics, memory.read")), lines[3].detail)
    }

    @Test
    fun errorTextForEachFailure() {
        val cases = mapOf(
            Failure.Unreachable() to UiText(R.string.setup_error_unreachable),
            Failure.Tls() to UiText(R.string.setup_error_tls),
            Failure.Timeout to UiText(R.string.setup_error_timeout),
            Failure.RejectedBeforeImmich(302, "login page") to UiText(R.string.setup_error_rejected),
            Failure.InvalidApiKey to UiText(R.string.setup_error_api_key),
            Failure.MissingPermission("/users/me", "user.read") to UiText(R.string.setup_error_permission, listOf("user.read")),
            Failure.MissingPermission("/users/me") to UiText(R.string.setup_error_permission, listOf("/users/me")),
            Failure.ServerTooOld(SemVer(1, 99, 0), SemVer(3, 4, 0)) to UiText(R.string.setup_error_too_old, listOf("1.99.0", "3.4.0")),
            Failure.BadResponse("not an Immich server") to UiText(R.string.setup_error_other, listOf("not an Immich server")),
            Failure.Server(502) to UiText(R.string.setup_error_other, listOf("HTTP 502")),
            Failure.NotFound to UiText(R.string.setup_error_other, listOf("HTTP 404")),
            Failure.RootUnavailable to UiText(R.string.setup_error_other, listOf("root")),
            Failure.Unknown(IllegalStateException()) to UiText(R.string.setup_error_other, listOf("IllegalStateException")),
        )
        cases.forEach { (failure, text) -> assertEquals(failure.toString(), text, SetupRules.failureText(failure)) }
        assertEquals(ConnectionCheck.Version, SetupRules.failedCheck(Failure.ServerTooOld(SemVer(1, 0, 0), SemVer(3, 4, 0))))
        assertEquals(ConnectionCheck.Key, SetupRules.failedCheck(Failure.MissingPermission("/users/me")))
        assertEquals(ConnectionCheck.Reach, SetupRules.failedCheck(Failure.Timeout))
    }

    @Test
    fun resumeLandsOnStep3WithUrlAndHeaderNames() = runTest(dispatcher) {
        val first = newVm()
        first.next()
        first.onUrlChange("photos.example.com")
        first.next()
        val id = first.addHeader()
        first.onHeaderName(id, "X-Gate")
        first.onHeaderValue(id, "gate-value")
        runCurrent()
        assertEquals(SetupDraft("setup/headers", "photos.example.com", listOf("X-Gate")), store.draft)

        // Setup left and reopened: a new ViewModel with no saved state reads the disk draft.
        val second = newVm()
        val s = second.state.value
        assertFalse(s.loading)
        assertEquals(SetupStep.Headers, s.step)
        assertEquals("photos.example.com", s.url)
        assertEquals(listOf("X-Gate"), s.headers.map { it.name })
        assertEquals("values are not kept on disk", listOf(""), s.headers.map { it.value })
        assertEquals(0, settings.updateCount)
    }

    @Test
    fun savedStateWinsOverDiskDraft() = runTest(dispatcher) {
        store.draft = SetupDraft("setup/server", "old.example.com", emptyList())
        val handle = SavedStateHandle()
        val first = newVm(handle)
        first.onUrlChange("new.example.com")
        first.next()
        first.next()
        first.onPhotosChange(Settings.Photos(memories = MemoriesMode.First))
        val restored = newVm(handle)
        assertEquals(SetupStep.Key, restored.state.value.step)
        assertEquals("new.example.com", restored.state.value.url)
        assertEquals(MemoriesMode.First, restored.state.value.photos.memories)
    }

    @Test
    fun rerunPrefillsFromSettings() = runTest(dispatcher) {
        val server = Settings.Server("https://immich.test", listOf(HeaderPair("X-Gate", "gate-value")), "test-key", true)
        settings.update { it.copy(server = server, weather = it.weather.copy(place = Place("Paris", lat = 48.85, lon = 2.35, timezone = null))) }
        val vm = newVm()
        val s = vm.state.value
        assertEquals(SetupStep.Welcome, s.step)
        assertTrue(s.reconfigure)
        assertEquals("https://immich.test", s.url)
        assertEquals(listOf("X-Gate" to "gate-value"), s.headers.map { it.name to it.value })
        assertEquals("test-key", s.apiKey)
        assertEquals("Paris", s.placeName)

        vm.cancel()
        runCurrent()
        assertTrue(vm.state.value.done)
        assertNull(store.draft)
        assertEquals(server, settings.settings.value.server)
    }

    @Test
    fun finishSavesPhotosStartsPoolAndClearsDraft() = runTest(dispatcher) {
        val vm = newVm()
        toKeyStep(vm)
        vm.onApiKeyChange("test-key")
        vm.testConnection()
        runCurrent()
        vm.next()
        val photos = Settings.Photos(useAllPhotos = false, albumIds = setOf("album-1"))
        vm.onPhotosChange(photos)
        vm.next()
        assertEquals(SetupStep.Location, vm.state.value.step)
        vm.onPlaceSaved(Place("Paris", lat = 48.85, lon = 2.35, timezone = null))
        assertEquals("Paris", vm.state.value.placeName)
        vm.next()
        runCurrent()

        assertTrue(vm.state.value.done)
        assertEquals(photos, settings.settings.value.photos)
        assertTrue(settings.settings.value.server.isConfigured)
        assertEquals(listOf(SetupViewModel.REBUILD_REASON), pool.rebuilds)
        assertNull(store.draft)
    }

    @Test
    fun finishWithoutAPassedTestGoesToKeyStep() = runTest(dispatcher) {
        store.draft = SetupDraft("setup/location", "photos.example.com", emptyList())
        val vm = newVm()
        assertEquals(SetupStep.Location, vm.state.value.step)
        vm.next()
        runCurrent()
        assertEquals(SetupStep.Key, vm.state.value.step)
        assertFalse(vm.state.value.done)
        assertTrue(pool.rebuilds.isEmpty())
    }

    @Test
    fun importFillsDraftsAndSavesOtherGroupsOnly() = runTest(dispatcher) {
        val file = File.createTempFile("pframe-settings", ".json").apply { deleteOnExit() }
        val exported = Settings(
            server = Settings.Server("https://immich.test", listOf(HeaderPair("X-Gate", "gate-value")), "test-key", true),
            photos = Settings.Photos(favoritesOnly = true, useAllPhotos = false),
            slideshow = Settings().slideshow.copy(intervalSec = 90),
        )
        FakeSettingsRepository(exported).exportTo(file, includeSecrets = true)

        val vm = newVm(importFile = file)
        vm.importSettings()
        runCurrent()
        assertEquals("https://immich.test", vm.state.value.pendingImport?.server?.url)
        vm.confirmImport()
        runCurrent()

        val s = vm.state.value
        assertNull(s.pendingImport)
        assertEquals("https://immich.test", s.url)
        assertEquals(listOf("X-Gate" to "gate-value"), s.headers.map { it.name to it.value })
        assertEquals("test-key", s.apiKey)
        assertEquals(exported.photos, s.photos)
        assertEquals(UiText(R.string.setup_import_done), s.message)
        assertEquals(90, settings.settings.value.slideshow.intervalSec)
        assertEquals("server stays unsaved until Test connection", Settings.Server(), settings.settings.value.server)
    }

    @Test
    fun importOnAndroid11UsesThePickedDocument() = runTest(dispatcher) {
        val exported = FakeSettingsRepository(
            Settings(server = Settings.Server("https://immich.test", emptyList(), "test-key", true)),
        )
        val documents = FakeSettingsDocuments(exported, usePicker = true)
        documents.exportTo("content://documents.test/s.json", includeSecrets = false)
        val missingFile = File("never-read.json")
        val vm = SetupViewModel(settings, immich, { pool }, store, SavedStateHandle(), CoroutineScope(dispatcher), { missingFile }, documents)
        runCurrent()

        vm.importSettings()
        runCurrent()
        assertTrue(vm.state.value.pickDocument)
        vm.onDocumentPickerOpened()
        assertFalse(vm.state.value.pickDocument)
        vm.onDocumentPicked(null)
        runCurrent()
        assertNull(vm.state.value.pendingImport)

        vm.importSettings()
        vm.onDocumentPickerOpened()
        vm.onDocumentPicked("content://documents.test/s.json")
        runCurrent()
        assertEquals("https://immich.test", vm.state.value.pendingImport?.server?.url)
        assertEquals("", vm.state.value.pendingImport?.server?.apiKey)

        vm.dismissImport()
        vm.importSettings()
        vm.onDocumentPickerOpened()
        vm.onDocumentPicked("content://documents.test/missing.json")
        runCurrent()
        assertEquals(SetupRules.failureText(Failure.NotFound), vm.state.value.message)
    }

    @Test
    fun importErrors() = runTest(dispatcher) {
        val missing = File("does-not-exist.json")
        val notFound = object : dev.maharshpatel.pframe.core.contracts.SettingsRepository by settings {
            var failure: Failure = Failure.NotFound
            override suspend fun importFrom(file: File): Outcome<Settings> = Outcome.Err(failure)
        }
        val vm = SetupViewModel(notFound, immich, { pool }, store, SavedStateHandle(), CoroutineScope(dispatcher), { missing }, FakeSettingsDocuments(notFound))
        runCurrent()
        vm.importSettings()
        runCurrent()
        assertEquals(UiText(R.string.setup_import_not_found, listOf(missing.path)), vm.state.value.message)

        notFound.failure = Failure.MissingPermission("storage", "android.permission.WRITE_EXTERNAL_STORAGE")
        vm.importSettings()
        runCurrent()
        assertTrue(vm.state.value.askStoragePermission)
        vm.onStoragePermissionResult(false)
        runCurrent()
        assertFalse(vm.state.value.askStoragePermission)
        assertEquals(UiText(R.string.setup_import_no_permission), vm.state.value.message)

        notFound.failure = Failure.BadResponse("newer schemaVersion")
        vm.importSettings()
        runCurrent()
        assertEquals(UiText(R.string.setup_import_bad_file, listOf("newer schemaVersion")), vm.state.value.message)
    }
}
