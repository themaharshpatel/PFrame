package dev.maharshpatel.pframe.settings

import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** F09 sections 2 and 4, section 6 tests: draft, leave, Test connection, exit, instant apply. */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.fixture(initial: Settings = CONFIGURED) =
        SettingsFixture(initial, dispatcher, this, tmp.root.resolve("pframe-settings.json")).also { advanceUntilIdle() }

    private fun TestScope.collectEvents(f: SettingsFixture): MutableList<SettingsEvent> {
        val events = mutableListOf<SettingsEvent>()
        backgroundScope.launch { f.vm.navigation.collect { events += it } }
        return events
    }

    @Test
    fun draftIsAppliedOnlyWhenLeaving() = runTest(dispatcher) {
        val f = fixture()
        val events = collectEvents(f)
        f.vm.edit { it.copy(slideshow = it.slideshow.copy(intervalSec = 120)) }
        advanceUntilIdle()
        assertEquals(45, f.repo.settings.value.slideshow.intervalSec)

        f.vm.leave()
        advanceUntilIdle()
        assertEquals(120, f.repo.settings.value.slideshow.intervalSec)
        assertEquals(listOf(SettingsEvent.Leave), events)
        assertTrue("no server change, no test", f.immich.tests.isEmpty())
        assertTrue(f.repo.settings.value.server.isConfigured)
    }

    @Test
    fun leavingKeepsValuesOtherScreensSaved() = runTest(dispatcher) {
        val f = fixture()
        val lisbon = Place("Lisbon", lat = 38.7, lon = -9.1)
        f.vm.edit { it.copy(weather = it.weather.copy(units = dev.maharshpatel.pframe.core.model.Units.Imperial)) }
        // The location screen and HomeRole save directly while settings are open.
        f.repo.update { it.copy(weather = it.weather.copy(place = lisbon), system = it.system.copy(useAsHome = true)) }
        f.vm.leave()
        advanceUntilIdle()
        val s = f.repo.settings.value
        assertEquals(lisbon, s.weather.place)
        assertTrue(s.system.useAsHome)
        assertEquals(dev.maharshpatel.pframe.core.model.Units.Imperial, s.weather.units)
    }

    @Test
    fun serverChangeRunsTestConnectionThenAppliesEverything() = runTest(dispatcher) {
        val f = fixture()
        val events = collectEvents(f)
        f.vm.edit {
            it.copy(
                server = it.server.copy(url = "photos.example.com/api/", headers = listOf(HeaderPair(" X-Gate ", "v"), HeaderPair("", ""))),
                slideshow = it.slideshow.copy(intervalSec = 20),
            )
        }
        f.vm.leave()
        assertEquals(LeaveState.Testing, f.vm.uiState.value.leave)
        advanceUntilIdle()

        assertEquals(listOf(Triple("https://photos.example.com", listOf(HeaderPair("X-Gate", "v")), "test-key")), f.immich.tests)
        val s = f.repo.settings.value
        assertEquals("https://photos.example.com", s.server.url)
        assertEquals(listOf(HeaderPair("X-Gate", "v")), s.server.headers)
        assertTrue(s.server.isConfigured)
        assertEquals(20, s.slideshow.intervalSec)
        assertEquals(listOf(SettingsEvent.Leave), events)
    }

    @Test
    fun failedTestOffersFixOrDiscardAndDiscardKeepsTheRest() = runTest(dispatcher) {
        val f = fixture()
        val events = collectEvents(f)
        f.immich.answer = Outcome.Err(Failure.InvalidApiKey)
        f.vm.edit { it.copy(server = it.server.copy(apiKey = "wrong"), slideshow = it.slideshow.copy(intervalSec = 300)) }
        f.vm.leave()
        advanceUntilIdle()

        val leave = f.vm.uiState.value.leave
        assertTrue(leave is LeaveState.Failed && leave.failure == Failure.InvalidApiKey)
        assertEquals(CONFIGURED, f.repo.settings.value)
        assertTrue(events.isEmpty())

        // Fix: stay on the Server group with the draft intact.
        f.vm.selectGroup(SettingsGroup.Photos)
        f.vm.fixServer()
        assertEquals(LeaveState.None, f.vm.uiState.value.leave)
        assertEquals(SettingsGroup.Server, f.vm.uiState.value.group)
        assertEquals("wrong", f.vm.uiState.value.draft.server.apiKey)

        // Leave again, fail again, discard: the rest is applied, the server is not.
        f.vm.leave()
        advanceUntilIdle()
        f.vm.discardServerChanges()
        advanceUntilIdle()
        val s = f.repo.settings.value
        assertEquals("test-key", s.server.apiKey)
        assertTrue(s.server.isConfigured)
        assertEquals(300, s.slideshow.intervalSec)
        assertEquals(listOf(SettingsEvent.Leave), events)
        assertEquals(2, f.immich.tests.size)
    }

    @Test
    fun invalidServerInputFailsWithoutCallingImmich() = runTest(dispatcher) {
        val f = fixture()
        f.vm.edit { it.copy(server = it.server.copy(url = "http://immich.test")) }
        f.vm.leave()
        advanceUntilIdle()
        val leave = f.vm.uiState.value.leave as LeaveState.Failed
        assertTrue(leave.test.invalidInput)
        assertEquals(Failure.BadResponse("https required"), leave.failure)
        assertTrue(f.immich.tests.isEmpty())

        f.vm.edit { it.copy(server = it.server.copy(url = "https://immich.test", headers = listOf(HeaderPair("X-A", "")))) }
        f.vm.testConnection()
        advanceUntilIdle()
        val done = f.vm.uiState.value.test as TestState.Done
        assertEquals(Outcome.Err(Failure.BadResponse(SettingsDraft.VALUE_NEEDED)), done.result)
        assertTrue(f.immich.tests.isEmpty())
    }

    @Test
    fun aPassedTestIsNotRepeatedOnLeave() = runTest(dispatcher) {
        val f = fixture()
        f.vm.edit { it.copy(server = it.server.copy(apiKey = "new-key")) }
        f.vm.testConnection()
        advanceUntilIdle()
        assertEquals(dev.maharshpatel.pframe.core.model.SemVer(3, 4, 2), f.vm.uiState.value.serverVersion)
        assertEquals(CONFIGURED, f.repo.settings.value) // Test connection alone saves nothing
        f.vm.leave()
        advanceUntilIdle()
        assertEquals(1, f.immich.tests.size)
        assertEquals("new-key", f.repo.settings.value.server.apiKey)
    }

    @Test
    fun exitSetsTheFlagBeforeFinishing() = runTest(dispatcher) {
        val f = fixture()
        f.vm.edit { it.copy(slideshow = it.slideshow.copy(splitPortraits = false)) }
        f.vm.exit { f.log.calls += "finish" }
        advanceUntilIdle()
        assertEquals(listOf("exitOnPurpose", "finish"), f.log.calls)
        assertFalse("draft applied on exit", f.repo.settings.value.slideshow.splitPortraits)
    }

    @Test
    fun exitWhileHomeOpensAndroidSettingsInstead() = runTest(dispatcher) {
        val f = fixture()
        f.home.home = true
        f.vm.exit { f.log.calls += "finish" }
        assertEquals(listOf("exitOnPurpose", "androidSettings"), f.log.calls)
        assertEquals(SystemMessage.ExitWhileHome, f.vm.uiState.value.message)
    }

    @Test
    fun leavingTheAppTellsTheWatchdogFirst() = runTest(dispatcher) {
        val f = fixture()
        f.vm.openAndroidSettings()
        f.vm.openOverlaySettings()
        f.vm.openHomeChooser()
        assertEquals(
            listOf("exitOnPurpose", "androidSettings", "exitOnPurpose", "overlaySettings", "exitOnPurpose", "homeChooser"),
            f.log.calls,
        )
    }

    @Test
    fun instantSettingsApplyAtOnce() = runTest(dispatcher) {
        val f = fixture()
        f.vm.setStartOnBoot(false)
        f.vm.setBrightness(Brightness.Manual(0.3f), store = false) // slider drag: draft only
        advanceUntilIdle()
        assertFalse(f.repo.settings.value.system.startOnBoot)
        assertEquals(Brightness.System, f.repo.settings.value.display.brightness)
        f.vm.setBrightness(Brightness.Manual(0.3f))
        advanceUntilIdle()
        assertEquals(Brightness.Manual(0.3f), f.repo.settings.value.display.brightness)

        f.vm.onResume()
        advanceUntilIdle()
        assertEquals(42_000_000L, f.vm.uiState.value.cacheBytes)
        f.vm.clearCache()
        advanceUntilIdle()
        assertEquals(1, f.images.cleared)
        assertEquals(0L, f.vm.uiState.value.cacheBytes)
    }

    @Test
    fun useAsHomeFailureKeepsTheOldStateAndSaysWhy() = runTest(dispatcher) {
        val f = fixture()
        f.home.enableFails = Failure.RootUnavailable
        f.vm.setUseAsHome(true)
        advanceUntilIdle()
        val s = f.vm.uiState.value
        assertFalse(s.saved.system.useAsHome)
        assertFalse(s.homeBusy)
        assertEquals(SystemMessage.HomeFailed(Failure.RootUnavailable, chooserOpened = true), s.message)
        assertEquals("Launcher3", s.homeLabel)

        f.home.enableFails = null
        f.vm.setUseAsHome(true)
        advanceUntilIdle()
        assertTrue(f.vm.uiState.value.isHome)
        assertNull(f.vm.uiState.value.message)
    }

    @Test
    fun grantProbesRootAgain() = runTest(dispatcher) {
        val f = fixture()
        f.platform.overlays = true
        f.vm.grantRoot()
        advanceUntilIdle()
        assertEquals(listOf("grantRoot"), f.log.calls)
        assertTrue(f.vm.uiState.value.canDrawOverlays)
        assertFalse(f.vm.uiState.value.rootProbing)
    }

    @Test
    fun exportAndImportRoundTrip() = runTest(dispatcher) {
        val f = fixture(CONFIGURED.copy(slideshow = Settings.Slideshow(intervalSec = 600)))
        f.vm.export(includeSecrets = false)
        advanceUntilIdle()
        assertTrue(f.vm.uiState.value.message is SystemMessage.Exported)

        f.repo.update { it.copy(slideshow = it.slideshow.copy(intervalSec = 10)) }
        f.vm.import()
        advanceUntilIdle()
        val pending = f.vm.uiState.value.pendingImport!!
        assertEquals("", pending.server.apiKey) // file has no secrets
        f.vm.confirmImport()
        advanceUntilIdle()
        val s = f.repo.settings.value
        assertEquals(600, s.slideshow.intervalSec)
        assertEquals("test-key", s.server.apiKey) // kept for the same server
        assertTrue(s.server.isConfigured)
        assertEquals(SystemMessage.Imported, f.vm.uiState.value.message)

        // Same server, key kept: leaving needs no Test connection.
        f.vm.leave()
        advanceUntilIdle()
        assertTrue(f.immich.tests.isEmpty())
    }

    @Test
    fun missingStoragePermissionPromptsAndRetries() = runTest(dispatcher) {
        val f = fixture()
        var denied = true
        val repo = object : dev.maharshpatel.pframe.core.contracts.SettingsRepository by f.repo {
            override suspend fun exportTo(file: java.io.File, includeSecrets: Boolean): Outcome<Unit> =
                if (denied) Outcome.Err(Failure.MissingPermission("storage", "android.permission.WRITE_EXTERNAL_STORAGE"))
                else Outcome.Ok(Unit)
        }
        val vm = SettingsViewModel(repo, f.immich, { f.pool }, f.images, f.root, f.home, f.watchdog, f.platform, this,
            dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider(dispatcher), f.deviceMode, f.documents)
        vm.export(includeSecrets = true)
        advanceUntilIdle()
        assertEquals(FileAction.Export(true), vm.uiState.value.storagePrompt)

        vm.onStoragePermissionResult(false)
        assertEquals(SystemMessage.StorageDenied, vm.uiState.value.message)
        assertNull(vm.uiState.value.storagePrompt)

        vm.export(includeSecrets = true)
        advanceUntilIdle()
        denied = false
        vm.onStoragePermissionResult(true)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.message is SystemMessage.Exported)
    }

    @Test
    fun runSetupAgainAppliesTheRestAndOpensSetup() = runTest(dispatcher) {
        val f = fixture()
        val events = collectEvents(f)
        f.vm.edit { it.copy(photos = it.photos.copy(refreshHours = 24)) }
        f.vm.runSetupAgain()
        advanceUntilIdle()
        assertEquals(24, f.repo.settings.value.photos.refreshHours)
        assertEquals(listOf(SettingsEvent.ToSetup), events)
        f.vm.selectGroup(SettingsGroup.Photos)
        advanceUntilIdle()
        assertEquals(f.pool.state.value, f.vm.uiState.value.pool)
        f.vm.refreshPool()
        advanceUntilIdle()
        assertEquals(1, f.pool.rebuilds.size)
    }
}
