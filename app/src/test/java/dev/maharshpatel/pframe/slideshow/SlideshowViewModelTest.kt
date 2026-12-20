package dev.maharshpatel.pframe.slideshow

import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.contracts.fakes.FakePhotoPool
import dev.maharshpatel.pframe.core.contracts.fakes.FakeScheduleService
import dev.maharshpatel.pframe.core.contracts.fakes.FakeScreenController
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolState
import dev.maharshpatel.pframe.core.model.ScreenState
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.Transition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
import java.time.Instant

/** F05 section 9: loop timing, taps, split view, slow decode, 404 and offline recovery. */
@OptIn(ExperimentalCoroutinesApi::class)
class SlideshowViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val images = TestImages()
    private val screen = FakeScreenController()
    private val schedule = FakeScheduleService()
    private val clock = FakeAppClock()
    private val network = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val settings = FakeSettingsRepository(
        Settings(
            server = Settings.Server(url = "https://immich.test", apiKey = "test-key", isConfigured = true),
            slideshow = Settings.Slideshow(intervalSec = 10, transition = Transition.None),
        ),
    )

    private val photos = (0 until 6).map { landscape("p$it") }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(pool: PhotoPool, immich: RecordingImmich = RecordingImmich(this)) =
        SlideshowViewModel(
            pool = pool,
            images = images,
            immich = immich,
            settingsRepository = settings,
            screen = screen,
            schedule = schedule,
            recovery = OfflineRecovery(pool, immich, settings, clock),
            networkAvailable = network,
        )

    /** Advances virtual time by [ms] and runs what is due at that moment. */
    private fun TestScope.advance(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun advancesOnePhotoPerInterval() = runTest(dispatcher) {
        val pool = FakePhotoPool(photos)
        val vm = viewModel(pool)
        vm.onStart()
        runCurrent()
        assertEquals(listOf("p0"), vm.state.value.ids)
        assertEquals(listOf("p0"), pool.shown)
        assertEquals(listOf("p1", "p2", "p3"), images.prefetched.last().map { it.id })
        advance(9_999)
        assertEquals(listOf("p0"), vm.state.value.ids)
        advance(1)
        assertEquals(listOf("p1"), vm.state.value.ids)
        advance(10_000)
        assertEquals(listOf("p2"), vm.state.value.ids)
        assertEquals(listOf("p0", "p1", "p2"), pool.shown)
        assertNull(vm.state.value.message)
        vm.onStop()
    }

    @Test
    fun skipsPhotosOfHiddenPeopleAndDropsThem() = runTest(dispatcher) {
        val pool = FakePhotoPool(photos)
        val immich = RecordingImmich(this).apply { hiddenPersonIds += setOf("p0", "p1") }
        val vm = viewModel(pool, immich)
        vm.onStart()
        runCurrent()
        assertEquals(listOf("p2"), vm.state.value.ids)
        assertEquals(listOf("p2"), pool.shown)
        assertEquals(listOf("p0", "p1"), pool.dropped)
        vm.onStop()
    }

    @Test
    fun showsPhotosOfHiddenPeopleWhenTheSettingIsOff() = runTest(dispatcher) {
        settings.update { it.copy(photos = it.photos.copy(skipHiddenPeople = false)) }
        val pool = FakePhotoPool(photos)
        val immich = RecordingImmich(this).apply { hiddenPersonIds += "p0" }
        val vm = viewModel(pool, immich)
        vm.onStart()
        runCurrent()
        assertEquals(listOf("p0"), vm.state.value.ids)
        assertTrue(pool.dropped.isEmpty())
        vm.onStop()
    }

    @Test
    fun firstFramePrefersACachedPhotoThenFollowsThePool() = runTest(dispatcher) {
        val fake = FakePhotoPool(photos)
        val pool = object : PhotoPool by fake {
            var cachedCalls = 0
            override suspend fun nextCached(): PhotoRef? {
                cachedCalls++
                return photos[4]
            }
        }
        val vm = viewModel(pool)
        vm.onStart()
        runCurrent()
        assertEquals(listOf("p4"), vm.state.value.ids)
        assertEquals(listOf("p4"), fake.shown)
        advance(10_000)
        assertEquals(1, pool.cachedCalls)
        assertEquals(listOf("p0"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun intervalChangeAppliesOnNextTurn() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(photos))
        vm.onStart()
        runCurrent()
        settings.update { it.copy(slideshow = it.slideshow.copy(intervalSec = 30)) }
        advance(10_000)
        assertEquals(listOf("p1"), vm.state.value.ids)
        advance(10_000)
        assertEquals(listOf("p1"), vm.state.value.ids)
        advance(20_000)
        assertEquals(listOf("p2"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun pauseStopsTheLoopAndResumeContinues() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(photos))
        vm.onStart()
        runCurrent()
        assertFalse(vm.onGesture(GestureAction.TogglePause))
        runCurrent()
        assertTrue(vm.state.value.paused)
        assertTrue(vm.state.value.pauseIcon)
        advance(1_000)
        assertFalse(vm.state.value.pauseIcon)
        advance(120_000)
        assertEquals(listOf("p0"), vm.state.value.ids)

        vm.onGesture(GestureAction.TogglePause)
        runCurrent()
        assertFalse(vm.state.value.paused)
        advance(10_000)
        assertEquals(listOf("p1"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun leftTapGoesBack() = runTest(dispatcher) {
        val pool = FakePhotoPool(photos)
        val vm = viewModel(pool)
        vm.onStart()
        runCurrent()
        advance(10_000)
        assertEquals(listOf("p1"), vm.state.value.ids)
        vm.onGesture(GestureAction.Previous)
        runCurrent()
        assertEquals(listOf("p0"), vm.state.value.ids)
        assertEquals(SlideDirection.Back, vm.state.value.current?.direction)
        // The timer restarted at the tap; then the forward back stack is replayed.
        advance(9_999)
        assertEquals(listOf("p0"), vm.state.value.ids)
        advance(1)
        assertEquals(listOf("p1"), vm.state.value.ids)
        assertEquals(SlideDirection.Forward, vm.state.value.current?.direction)
        vm.onStop()
    }

    @Test
    fun rightTapSkipsAndResetsTimer() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(photos))
        vm.onStart()
        runCurrent()
        advance(5_000)
        vm.onGesture(GestureAction.Next)
        runCurrent()
        assertEquals(listOf("p1"), vm.state.value.ids)
        advance(9_999)
        assertEquals(listOf("p1"), vm.state.value.ids)
        advance(1)
        assertEquals(listOf("p2"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun portraitPlusPortraitWithinTenGivesSplit() = runTest(dispatcher) {
        val pool = FakePhotoPool(listOf(portrait("a"), landscape("b"), landscape("c"), portrait("d"), landscape("e")))
        val vm = viewModel(pool)
        vm.onStart()
        runCurrent()
        val frame = vm.state.value.current
        assertTrue(frame is Frame.Split)
        assertEquals(listOf("a", "d"), vm.state.value.ids)
        assertEquals(listOf("a", "d"), pool.shown)
        vm.onStop()
    }

    @Test
    fun portraitPlusLandscapeGivesSingle() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(listOf(portrait("a"), landscape("b"), landscape("c"))))
        vm.onStart()
        runCurrent()
        assertTrue(vm.state.value.current is Frame.Single)
        assertEquals(listOf("a"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun unknownSizeIsNotChosenAsSecond() = runTest(dispatcher) {
        // "b" would decode as portrait, but its pool size is 0x0, so it is skipped.
        images.decodedPortrait["b"] = true
        val vm = viewModel(FakePhotoPool(listOf(portrait("a"), unknownSize("b"), landscape("c"))))
        vm.onStart()
        runCurrent()
        assertTrue(vm.state.value.current is Frame.Single)
        assertFalse("b" in images.loads)
        vm.onStop()
    }

    @Test
    fun secondNotPortraitAfterDecodeGivesSingle() = runTest(dispatcher) {
        images.decodedPortrait["b"] = false
        val vm = viewModel(FakePhotoPool(listOf(portrait("a"), portrait("b"))))
        vm.onStart()
        runCurrent()
        assertTrue(vm.state.value.current is Frame.Single)
        assertEquals(listOf("a"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun splitOffShowsPortraitsAlone() = runTest(dispatcher) {
        settings.update { it.copy(slideshow = it.slideshow.copy(splitPortraits = false)) }
        val vm = viewModel(FakePhotoPool(listOf(portrait("a"), portrait("b"))))
        vm.onStart()
        runCurrent()
        assertTrue(vm.state.value.current is Frame.Single)
        vm.onStop()
    }

    @Test
    fun portraitWindowShowsPortraitsAlone() = runTest(dispatcher) {
        val pool = FakePhotoPool(listOf(portrait("a"), portrait("b")))
        val vm = viewModel(pool)
        vm.onWindow(portrait = true)
        vm.onStart()
        runCurrent()
        assertTrue(vm.state.value.current is Frame.Single)
        assertEquals(listOf("a"), pool.shown)
        assertFalse("b" in images.loads)
        vm.onStop()
    }

    @Test
    fun slowDecodeKeepsCurrentPhotoAndNeverEmitsNull() = runTest(dispatcher) {
        images.delays["p1"] = 25_000
        val vm = viewModel(FakePhotoPool(photos))
        val seen = mutableListOf<SlideshowUiState>()
        backgroundScope.launch { vm.state.collect { seen += it } }
        vm.onStart()
        runCurrent()
        assertEquals(listOf("p0"), vm.state.value.ids)
        advance(10_000)
        assertEquals(listOf("p0"), vm.state.value.ids)
        advance(24_999)
        assertEquals(listOf("p0"), vm.state.value.ids)
        advance(1)
        assertEquals(listOf("p1"), vm.state.value.ids)
        val afterFirst = seen.dropWhile { it.current == null }
        assertTrue(afterFirst.isNotEmpty())
        assertTrue(afterFirst.all { it.current != null && it.message == null })
        vm.onStop()
    }

    @Test
    fun notFoundDropsAndContinues() = runTest(dispatcher) {
        images.missing += "p1"
        val pool = FakePhotoPool(photos)
        val vm = viewModel(pool)
        vm.onStart()
        runCurrent()
        advance(10_000)
        assertEquals(listOf("p2"), vm.state.value.ids)
        assertFalse(pool.peekNext(10).any { it.id == "p1" })
        assertEquals(listOf("p0", "p2"), pool.shown)
        vm.onStop()
    }

    @Test
    fun fiveMissingInARowWaitsOneInterval() = runTest(dispatcher) {
        val refs = (0 until 8).map { landscape("m$it") }
        images.missing += refs.take(6).map { it.id }
        val pool = FakePhotoPool(refs)
        val vm = viewModel(pool)
        vm.onStart()
        runCurrent()
        assertNull(vm.state.value.current)
        assertEquals(5, images.loads.size)
        advance(10_000)
        assertEquals(listOf("m6"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun undecodablePhotoIsDroppedOnSecondFailure() = runTest(dispatcher) {
        images.failures["p1"] = Failure.BadResponse("decode")
        val pool = FakePhotoPool(listOf(landscape("p0"), landscape("p1")))
        val vm = viewModel(pool)
        vm.onStart()
        runCurrent()
        advance(10_000) // p1 fails once: keep p0
        assertEquals(listOf("p0"), vm.state.value.ids)
        advance(10_000) // p0 again (fake pool cycles)
        advance(10_000) // p1 fails twice: dropped, then p0
        assertFalse(pool.peekNext(5).any { it.id == "p1" })
        vm.onStop()
    }

    @Test
    fun emptyPoolShowsNoPhotos() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(emptyList()))
        vm.onStart()
        runCurrent()
        assertEquals(SlideMessage.NoPhotos, vm.state.value.message)
        vm.onStop()
    }

    @Test
    fun buildingPoolShowsLoadingThenFirstPhoto() = runTest(dispatcher) {
        val pool = BuildingPool(FakePhotoPool(photos))
        pool.fake.poolState.value = PoolState.Building(0.4f)
        val vm = viewModel(pool)
        vm.onStart()
        runCurrent()
        assertEquals(SlideMessage.Loading(0.4f), vm.state.value.message)
        assertNull(vm.state.value.current)
        // The pool state change ends the wait at once, without a full interval.
        pool.fake.poolState.value = PoolState.Ready(photos.size, Instant.EPOCH)
        runCurrent()
        assertEquals(listOf("p0"), vm.state.value.ids)
        assertNull(vm.state.value.message)
        vm.onStop()
    }

    @Test
    fun notConfiguredMessage() = runTest(dispatcher) {
        settings.update { it.copy(server = Settings.Server()) }
        val vm = viewModel(FakePhotoPool(photos))
        vm.onStart()
        runCurrent()
        assertEquals(SlideMessage.NotConfigured, vm.state.value.message)
        assertTrue(images.loads.isEmpty())
        vm.onStop()
    }

    @Test
    fun screenOffPausesLoopAndTapWakes() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(photos))
        vm.onStart()
        runCurrent()
        screen.screenState.value = ScreenState.Off
        advance(60_000)
        assertEquals(listOf("p0"), images.loads)
        assertEquals(listOf("p0"), vm.state.value.ids)

        assertFalse(vm.onGesture(GestureAction.OpenSettings))
        assertFalse(vm.onGesture(GestureAction.Next))
        runCurrent()
        assertEquals(listOf(5, 5), schedule.wakes)
        assertEquals(listOf("p0"), vm.state.value.ids)

        // The overdue turn runs as soon as the screen is on again.
        screen.screenState.value = ScreenState.On
        runCurrent()
        assertEquals(listOf("p1"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun dimmedTapWakesWithoutNavigation() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(photos))
        vm.onStart()
        runCurrent()
        screen.screenState.value = ScreenState.Dimmed(0.05f)
        assertFalse(vm.onGesture(GestureAction.TogglePause))
        runCurrent()
        assertEquals(listOf(5), schedule.wakes)
        assertFalse(vm.state.value.paused)
        vm.onStop()
    }

    @Test
    fun swipeDownOpensSettingsAndHidesHint() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(photos))
        runCurrent()
        assertTrue(vm.state.value.showSwipeHint)
        assertTrue(vm.onGesture(GestureAction.OpenSettings))
        runCurrent()
        assertTrue(settings.settings.value.system.setupHintShown)
        assertFalse(vm.state.value.showSwipeHint)
    }

    @Test
    fun stopKeepsFrameAndStartContinuesAfterInterval() = runTest(dispatcher) {
        val vm = viewModel(FakePhotoPool(photos))
        vm.onStart()
        runCurrent()
        vm.onStop()
        advance(60_000)
        assertEquals(listOf("p0"), vm.state.value.ids)
        vm.onStart()
        runCurrent()
        assertEquals(listOf("p0"), vm.state.value.ids)
        advance(10_000)
        assertEquals(listOf("p1"), vm.state.value.ids)
        vm.onStop()
    }

    @Test
    fun crossfadeKeepsOutgoingForTransition() = runTest(dispatcher) {
        settings.update { it.copy(slideshow = it.slideshow.copy(transition = Transition.Crossfade, transitionMs = 2_000)) }
        val vm = viewModel(FakePhotoPool(photos))
        vm.onStart()
        runCurrent()
        assertNull(vm.state.value.outgoing)
        advance(10_000)
        assertEquals("p0", vm.state.value.outgoing?.photos?.single()?.ref?.id)
        advance(2_000)
        assertNull(vm.state.value.outgoing)
        vm.onStop()
    }

    @Test
    fun offlineProbesWithBackoffAndRebuildsStalePool() = runTest(dispatcher) {
        val immich = RecordingImmich(this)
        immich.inner.failWith = Failure.Unreachable(null)
        val pool = FakePhotoPool(photos)
        pool.offline.value = true
        val vm = viewModel(pool, immich)
        vm.onStart()
        runCurrent()
        assertTrue(vm.state.value.offline)
        advance(195_000)
        assertEquals(listOf(5_000L, 15_000L, 35_000L, 75_000L, 135_000L, 195_000L), immich.searchTimes)
        assertTrue(immich.pageSizes.all { it == 1 })

        immich.inner.failWith = null
        advance(60_000)
        assertEquals(255_000L, immich.searchTimes.last())
        // Pool built at the epoch is older than refreshHours.
        assertEquals(listOf("recovered"), pool.rebuilds)
        advance(600_000)
        assertEquals(7, immich.searchTimes.size)
        vm.onStop()
    }

    @Test
    fun recoveryDoesNotRebuildFreshPool() = runTest(dispatcher) {
        val immich = RecordingImmich(this)
        val pool = FakePhotoPool(photos)
        pool.poolState.value = PoolState.Ready(photos.size, clock.now().toInstant().minusSeconds(3_600))
        pool.offline.value = true
        val vm = viewModel(pool, immich)
        vm.onStart()
        advance(5_000)
        assertEquals(listOf(5_000L), immich.searchTimes)
        assertTrue(pool.rebuilds.isEmpty())
        vm.onStop()
    }

    @Test
    fun networkAvailableRetriesAtOnce() = runTest(dispatcher) {
        val immich = RecordingImmich(this)
        immich.inner.failWith = Failure.Unreachable(null)
        val pool = FakePhotoPool(photos)
        pool.offline.value = true
        val vm = viewModel(pool, immich)
        vm.onStart()
        advance(5_000)
        advance(3_000)
        network.tryEmit(Unit)
        runCurrent()
        assertEquals(listOf(5_000L, 8_000L), immich.searchTimes)
        vm.onStop()
    }

    @Test
    fun offlineEndingByItselfRebuildsStalePool() = runTest(dispatcher) {
        val immich = RecordingImmich(this)
        immich.inner.failWith = Failure.Unreachable(null)
        val pool = FakePhotoPool(photos)
        pool.poolState.value = PoolState.Ready(photos.size, Instant.EPOCH)
        pool.offline.value = true
        val vm = viewModel(pool, immich)
        vm.onStart()
        advance(2_000)
        pool.offline.value = false
        runCurrent()
        assertEquals(listOf("recovered"), pool.rebuilds)
        assertTrue(immich.searchTimes.isEmpty())
        vm.onStop()
    }

    /** Returns nothing while its state is Building, like a first build. */
    private class BuildingPool(val fake: FakePhotoPool) : PhotoPool by fake {
        override suspend fun next(): PhotoRef? = if (fake.poolState.value is PoolState.Building) null else fake.next()
    }
}
