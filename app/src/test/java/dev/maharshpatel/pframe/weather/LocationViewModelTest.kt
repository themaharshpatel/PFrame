package dev.maharshpatel.pframe.weather

import dev.maharshpatel.pframe.core.contracts.WeatherRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.WeatherNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** F07 section 3: debounced search, saving a result or coordinates, errors keep the place. */
@OptIn(ExperimentalCoroutinesApi::class)
class LocationViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val lisbon = Place("Lisbon", "Lisbon", "Portugal", 38.71667, -9.13333, "Europe/Lisbon")
    private val paris = PlaceMatch(2988507, "Paris", "Île-de-France Region", "France", 48.85341, 2.3488, "Europe/Paris")

    private class ScriptedWeather : WeatherRepository {
        val queries = mutableListOf<String>()
        var answer: Outcome<List<PlaceMatch>> = Outcome.Ok(emptyList())
        override val now: StateFlow<WeatherNow?> = MutableStateFlow(null)
        override suspend fun search(text: String): Outcome<List<PlaceMatch>> {
            queries += text
            return answer
        }
        override suspend fun refresh() = Unit
    }

    private val weather = ScriptedWeather()
    private val settings = FakeSettingsRepository(Settings().let { it.copy(weather = it.weather.copy(place = lisbon)) })

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = LocationViewModel(weather, settings).also { runCurrent() }

    @Test
    fun searchIsDebouncedAndNeedsTwoCharacters() = runTest(dispatcher) {
        val vm = viewModel()
        weather.answer = Outcome.Ok(listOf(paris))
        vm.onQueryChange("P")
        advanceTimeBy(1_000)
        assertEquals(emptyList<String>(), weather.queries)

        vm.onQueryChange("Pa")
        advanceTimeBy(200)
        vm.onQueryChange("Par")
        advanceTimeBy(399)
        assertEquals(emptyList<String>(), weather.queries)
        advanceTimeBy(2)
        runCurrent()
        assertEquals(listOf("Par"), weather.queries)
        assertEquals(listOf(paris), vm.state.value.results)
    }

    @Test
    fun selectingAResultSavesThePlace() = runTest(dispatcher) {
        val vm = viewModel()
        val saved = mutableListOf<Place>()
        backgroundScope.launch { vm.saved.collect { saved += it } }
        runCurrent()
        vm.onResultSelected(paris)
        runCurrent()
        assertEquals(paris.toPlace(), settings.settings.value.weather.place)
        assertEquals(paris.toPlace(), vm.state.value.place)
        assertEquals(listOf(paris.toPlace()), saved)
    }

    @Test
    fun errorsShowInlineAndKeepTheSavedPlace() = runTest(dispatcher) {
        val vm = viewModel()
        weather.answer = Outcome.Err(Failure.Unreachable())
        vm.onQueryChange("Paris")
        advanceTimeBy(500)
        assertEquals(LocationMessage.Offline, vm.state.value.searchMessage)
        assertEquals(lisbon, settings.settings.value.weather.place)
        assertEquals(0, settings.updateCount)

        weather.answer = Outcome.Err(Failure.BadResponse("Parameter count must be between 1 and 100."))
        vm.onQueryChange("Paris!")
        advanceTimeBy(500)
        assertEquals(LocationMessage.Service("Parameter count must be between 1 and 100."), vm.state.value.searchMessage)

        weather.answer = Outcome.Ok(emptyList())
        vm.onQueryChange("Qxz")
        advanceTimeBy(500)
        assertEquals(LocationMessage.NoMatches, vm.state.value.searchMessage)
        assertEquals(lisbon, settings.settings.value.weather.place)
    }

    @Test
    fun coordinatesAreValidatedAndSavedWithoutTimezone() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onToggleCoordinates()
        vm.onLatitudeChange("91")
        vm.onLongitudeChange("10")
        vm.onSaveCoordinates()
        runCurrent()
        assertEquals(LocationMessage.InvalidLatitude, vm.state.value.coordinatesMessage)
        vm.onLatitudeChange("-33,8688")
        vm.onLongitudeChange("abc")
        vm.onSaveCoordinates()
        runCurrent()
        assertEquals(LocationMessage.InvalidLongitude, vm.state.value.coordinatesMessage)
        assertEquals(0, settings.updateCount)

        vm.onLongitudeChange("151.2093")
        vm.onSaveCoordinates()
        runCurrent()
        assertNull(vm.state.value.coordinatesMessage)
        assertEquals(
            Place(name = "-33.8688, 151.2093", lat = -33.8688, lon = 151.2093, timezone = null),
            settings.settings.value.weather.place,
        )
    }

    @Test
    fun coordinateFormatting() {
        assertEquals("48.8534", LocationViewModel.formatCoordinate(48.85341))
        assertEquals("-9.1333", LocationViewModel.formatCoordinate(-9.13333))
        assertEquals("Île-de-France Region, France", regionLine("Île-de-France Region", "France"))
        assertEquals("France", regionLine(null, "France"))
        assertNull(regionLine(" ", null))
    }
}
