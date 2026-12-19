package dev.maharshpatel.pframe.weather

import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** F07 section 2 and 4: refresh timing with a test dispatcher, backoff, persistence. */
@OptIn(ExperimentalCoroutinesApi::class)
class OpenMeteoWeatherRepositoryTest {

    private val start: Instant = Instant.parse("2026-12-19T09:00:00Z")
    private val paris = Place("Paris", "Île-de-France Region", "France", 48.85341, 2.3488, "Europe/Paris")
    private val berlin = Place("Berlin", "Land Berlin", "Germany", 52.52437, 13.41053, "Europe/Berlin")

    /** Clock that follows the test scheduler's virtual time. */
    private class SchedulerClock(private val scheduler: TestCoroutineScheduler, private val start: Instant) : AppClock {
        override fun now(): ZonedDateTime = ZonedDateTime.ofInstant(start.plusMillis(scheduler.currentTime), ZoneOffset.UTC)
        override val ticks: Flow<ZonedDateTime> = emptyFlow()
    }

    /** Records forecast calls (minute of virtual time) and answers from [answers] or success. */
    private class FakeApi(private val scheduler: TestCoroutineScheduler) : WeatherApi {
        val forecastMinutes = mutableListOf<Long>()
        val forecastUnits = mutableListOf<Units>()
        val forecastPlaces = mutableListOf<Place>()
        var searches = 0
        var fail = false
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun search(baseUrl: String, text: String): Outcome<List<PlaceMatch>> {
            searches++
            return Outcome.Ok(emptyList())
        }

        override suspend fun forecast(baseUrl: String, place: Place, units: Units, fetchedAt: Instant): Outcome<WeatherNow> {
            forecastMinutes += scheduler.currentTime / 60_000
            forecastUnits += units
            forecastPlaces += place
            gate?.await()
            if (fail) return Outcome.Err(Failure.Unreachable())
            return Outcome.Ok(WeatherNow(forecastMinutes.size.toDouble(), 20.0, 5.0, units, 1, true, fetchedAt))
        }
    }

    private class MemoryStore(var saved: SavedWeather? = null) : LastWeatherStore {
        var writes = 0
        override suspend fun read(): SavedWeather? = saved
        override suspend fun write(saved: SavedWeather) {
            writes++
            this.saved = saved
        }
    }

    private class Harness(
        val repo: OpenMeteoWeatherRepository,
        val api: FakeApi,
        val settings: FakeSettingsRepository,
        val store: MemoryStore,
        val network: MutableSharedFlow<Unit>,
    )

    private fun TestScope.harness(place: Place? = paris, store: MemoryStore = MemoryStore(), fail: Boolean = false): Harness {
        val api = FakeApi(testScheduler).also { it.fail = fail }
        val settings = FakeSettingsRepository(Settings().let { it.copy(weather = it.weather.copy(place = place)) })
        val network = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val repo = OpenMeteoWeatherRepository(
            scope = backgroundScope,
            api = api,
            settingsRepository = settings,
            store = store,
            clock = SchedulerClock(testScheduler, start),
            networkAvailable = network,
        )
        return Harness(repo, api, settings, store, network)
    }

    private fun TestScope.advanceMinutes(minutes: Long) {
        testScheduler.advanceTimeBy(Duration.ofMinutes(minutes).toMillis())
        testScheduler.runCurrent()
    }

    private suspend fun FakeSettingsRepository.setWeather(transform: (Settings.Weather) -> Settings.Weather) =
        update { it.copy(weather = transform(it.weather)) }

    @Test
    fun noPlaceMeansNoCallsAndNullValue() = runTest {
        val h = harness(place = null)
        advanceMinutes(180)
        h.repo.refresh()
        assertEquals(emptyList<Long>(), h.api.forecastMinutes)
        assertNull(h.repo.now.value)
    }

    @Test
    fun fetchesAtOnceThenEvery30Minutes() = runTest {
        val h = harness()
        testScheduler.runCurrent()
        assertEquals(listOf(0L), h.api.forecastMinutes)
        assertEquals(1.0, h.repo.now.value!!.temp, 0.0)
        advanceMinutes(29)
        assertEquals(listOf(0L), h.api.forecastMinutes)
        advanceMinutes(1)
        assertEquals(listOf(0L, 30L), h.api.forecastMinutes)
        advanceMinutes(60)
        assertEquals(listOf(0L, 30L, 60L, 90L), h.api.forecastMinutes)
    }

    @Test
    fun backsOffOneTwoFiveThenThirtyMinutesAndKeepsLastValue() = runTest {
        val h = harness()
        testScheduler.runCurrent()
        val good = h.repo.now.value!!
        h.api.fail = true
        advanceMinutes(30) // fails at 30
        advanceMinutes(1) // 31
        advanceMinutes(2) // 33
        advanceMinutes(5) // 38
        advanceMinutes(30) // 68
        advanceMinutes(30) // 98
        assertEquals(listOf(0L, 30L, 31L, 33L, 38L, 68L, 98L), h.api.forecastMinutes)
        assertEquals(good, h.repo.now.value)

        h.api.fail = false
        advanceMinutes(30) // 128 succeeds; cadence back to 30
        advanceMinutes(30) // 158
        assertEquals(listOf(128L, 158L), h.api.forecastMinutes.takeLast(2))
        assertEquals(158L, h.api.forecastMinutes.last())

        // After a success, the next failure starts the backoff from 1 minute again.
        h.api.fail = true
        advanceMinutes(30) // 188 fails
        advanceMinutes(1) // 189
        assertEquals(listOf(188L, 189L), h.api.forecastMinutes.takeLast(2))
    }

    @Test
    fun persistsLastGoodValue() = runTest {
        val h = harness()
        testScheduler.runCurrent()
        assertEquals(SavedWeather(paris, h.repo.now.value!!), h.store.saved)

        h.api.fail = true
        advanceMinutes(30)
        assertEquals(1, h.store.writes)
    }

    @Test
    fun restoresPersistedValueAndWaitsUntilItIsDue() = runTest {
        val saved = WeatherNow(7.0, 9.0, 3.0, Units.Metric, 2, false, start.minus(Duration.ofMinutes(10)))
        val h = harness(store = MemoryStore(SavedWeather(paris, saved)))
        testScheduler.runCurrent()
        assertEquals(saved, h.repo.now.value)
        assertEquals(emptyList<Long>(), h.api.forecastMinutes)
        advanceMinutes(20)
        assertEquals(listOf(20L), h.api.forecastMinutes)
    }

    @Test
    fun restoredStaleValueIsShownAndRefreshedAtOnce() = runTest {
        val saved = WeatherNow(7.0, 9.0, 3.0, Units.Metric, 2, false, start.minus(Duration.ofHours(3)))
        val h = harness(store = MemoryStore(SavedWeather(paris, saved)))
        h.api.gate = CompletableDeferred()
        testScheduler.runCurrent()
        assertEquals(saved, h.repo.now.value)
        assertEquals(listOf(0L), h.api.forecastMinutes)
        h.api.gate!!.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(1.0, h.repo.now.value!!.temp, 0.0)
    }

    @Test
    fun persistedValueForAnotherPlaceIsIgnored() = runTest {
        val saved = WeatherNow(7.0, 9.0, 3.0, Units.Metric, 2, false, start)
        val h = harness(store = MemoryStore(SavedWeather(berlin, saved)))
        h.api.gate = CompletableDeferred()
        testScheduler.runCurrent()
        assertNull(h.repo.now.value)
        assertEquals(listOf(0L), h.api.forecastMinutes)
    }

    @Test
    fun unitChangeRefreshesAndKeepsOldValueUntilNewArrives() = runTest {
        val h = harness()
        testScheduler.runCurrent()
        val celsius = h.repo.now.value!!
        h.api.gate = CompletableDeferred()
        advanceMinutes(5)
        h.settings.setWeather { it.copy(units = Units.Imperial) }
        testScheduler.runCurrent()
        assertEquals(listOf(Units.Metric, Units.Imperial), h.api.forecastUnits)
        assertEquals(listOf(0L, 5L), h.api.forecastMinutes)
        assertEquals(celsius, h.repo.now.value)
        h.api.gate!!.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(Units.Imperial, h.repo.now.value!!.unit)
        // Cadence restarts from the change.
        advanceMinutes(30)
        assertEquals(35L, h.api.forecastMinutes.last())
    }

    @Test
    fun placeChangeRefreshesAndClearingStopsCalls() = runTest {
        val h = harness()
        testScheduler.runCurrent()
        advanceMinutes(10)
        h.settings.setWeather { it.copy(place = berlin) }
        testScheduler.runCurrent()
        assertEquals(listOf(paris, berlin), h.api.forecastPlaces)
        assertEquals(SavedWeather(berlin, h.repo.now.value!!), h.store.saved)

        h.settings.setWeather { it.copy(place = null) }
        testScheduler.runCurrent()
        assertNull(h.repo.now.value)
        advanceMinutes(120)
        assertEquals(2, h.api.forecastMinutes.size)
    }

    @Test
    fun networkAvailableRefreshesOnlyWhenStale() = runTest {
        val h = harness()
        testScheduler.runCurrent()
        advanceMinutes(10)
        h.network.emit(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf(0L), h.api.forecastMinutes)

        // Offline: failures back off; the value is now 31+ minutes old.
        h.api.fail = true
        advanceMinutes(20) // 30 fails, next at 31
        h.api.fail = false
        advanceMinutes(0)
        h.network.emit(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf(0L, 30L, 30L), h.api.forecastMinutes)
        assertEquals(SavedWeather(paris, h.repo.now.value!!), h.store.saved)
    }

    @Test
    fun manualRefreshFetchesNow() = runTest {
        val h = harness()
        testScheduler.runCurrent()
        advanceMinutes(7)
        h.repo.refresh()
        assertEquals(listOf(0L, 7L), h.api.forecastMinutes)
        assertEquals(2.0, h.repo.now.value!!.temp, 0.0)
    }

    @Test
    fun searchNeedsTwoCharacters() = runTest {
        val h = harness()
        assertEquals(Outcome.Ok(emptyList<PlaceMatch>()), h.repo.search(" P "))
        assertEquals(0, h.api.searches)
        h.repo.search("Pa")
        assertEquals(1, h.api.searches)
    }
}
