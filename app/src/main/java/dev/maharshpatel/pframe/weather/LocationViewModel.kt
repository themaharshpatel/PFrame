package dev.maharshpatel.pframe.weather

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.WeatherRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.PlaceMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/** A message shown inline on the location screen. */
sealed interface LocationMessage {
    /** The search found nothing. */
    data object NoMatches : LocationMessage

    /** The weather service cannot be reached (offline, timeout, DNS). */
    data object Offline : LocationMessage

    /** Certificate problem. */
    data object Tls : LocationMessage

    /** The service answered with an error; [detail] is its reason, if any. */
    data class Service(val detail: String?) : LocationMessage

    /** Latitude is not a number in -90..90. */
    data object InvalidLatitude : LocationMessage

    /** Longitude is not a number in -180..180. */
    data object InvalidLongitude : LocationMessage
}

/**
 * State of the location screen.
 *
 * @property query search text.
 * @property results matches of the last search (up to 10).
 * @property searching a search is running.
 * @property searchMessage no matches or an error of the last search.
 * @property place the saved place, null if not set.
 * @property coordinatesOpen the "Enter coordinates" fields are shown.
 * @property latitude latitude text.
 * @property longitude longitude text.
 * @property coordinatesMessage validation error of the typed coordinates.
 */
data class LocationUiState(
    val query: String = "",
    val results: List<PlaceMatch> = emptyList(),
    val searching: Boolean = false,
    val searchMessage: LocationMessage? = null,
    val place: Place? = null,
    val coordinatesOpen: Boolean = false,
    val latitude: String = "",
    val longitude: String = "",
    val coordinatesMessage: LocationMessage? = null,
)

/**
 * ViewModel of the location screen (F07 section 3, WTH-2, WTH-4). Searches 400 ms after the
 * last keystroke once the text has 2 or more characters. A failed search never touches the
 * saved place.
 *
 * @param weather place search.
 * @param settingsRepository where the chosen place is saved.
 */
class LocationViewModel(
    private val weather: WeatherRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val local = MutableStateFlow(LocationUiState())
    private var searchJob: Job? = null
    private val savedEvents = MutableSharedFlow<Place>(extraBufferCapacity = 1)

    /** Emits each place after it was saved to settings. */
    val saved: SharedFlow<Place> = savedEvents.asSharedFlow()

    /** Screen state. */
    val state: StateFlow<LocationUiState> =
        combine(local, settingsRepository.settings) { ui, settings -> ui.copy(place = settings.weather.place) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, LocationUiState(place = settingsRepository.settings.value.weather.place))

    /** The search text changed. */
    fun onQueryChange(text: String) {
        local.update { it.copy(query = text) }
        searchJob?.cancel()
        if (text.trim().length < OpenMeteoWeatherRepository.MIN_SEARCH_LENGTH) {
            local.update { it.copy(results = emptyList(), searching = false, searchMessage = null) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            local.update { it.copy(searching = true) }
            val outcome = try {
                weather.search(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Outcome.Err(Failure.Unknown(e))
            }
            local.update {
                when (outcome) {
                    is Outcome.Ok -> it.copy(
                        results = outcome.value.take(MAX_RESULTS),
                        searching = false,
                        searchMessage = if (outcome.value.isEmpty()) LocationMessage.NoMatches else null,
                    )
                    is Outcome.Err -> it.copy(results = emptyList(), searching = false, searchMessage = messageFor(outcome.failure))
                }
            }
        }
    }

    /** The owner tapped a search result: save it as the place. */
    fun onResultSelected(match: PlaceMatch) {
        searchJob?.cancel()
        local.update { it.copy(query = "", results = emptyList(), searching = false, searchMessage = null) }
        save(match.toPlace())
    }

    /** Shows or hides the coordinate fields. */
    fun onToggleCoordinates() {
        local.update { it.copy(coordinatesOpen = !it.coordinatesOpen, coordinatesMessage = null) }
    }

    /** Latitude text changed. */
    fun onLatitudeChange(text: String) {
        local.update { it.copy(latitude = text, coordinatesMessage = null) }
    }

    /** Longitude text changed. */
    fun onLongitudeChange(text: String) {
        local.update { it.copy(longitude = text, coordinatesMessage = null) }
    }

    /** Validates and saves the typed coordinates as `Place("lat, lon", timezone = null)`. */
    fun onSaveCoordinates() {
        val ui = local.value
        val lat = parseCoordinate(ui.latitude)?.takeIf { it in -90.0..90.0 }
        val lon = parseCoordinate(ui.longitude)?.takeIf { it in -180.0..180.0 }
        when {
            lat == null -> local.update { it.copy(coordinatesMessage = LocationMessage.InvalidLatitude) }
            lon == null -> local.update { it.copy(coordinatesMessage = LocationMessage.InvalidLongitude) }
            else -> {
                local.update { it.copy(coordinatesOpen = false, latitude = "", longitude = "", coordinatesMessage = null) }
                save(coordinatePlace(lat, lon))
            }
        }
    }

    private fun save(place: Place) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(weather = it.weather.copy(place = place)) }
            savedEvents.tryEmit(place)
        }
    }

    /** Helpers shared with the screen and tests. */
    companion object {
        /** Debounce of the search field (WTH-2). */
        const val DEBOUNCE_MS = 400L

        /** Most results shown. */
        const val MAX_RESULTS = 10

        /** Formats a coordinate with 4 decimals, `.` as separator. */
        fun formatCoordinate(value: Double): String = String.format(Locale.ROOT, "%.4f", value)

        /** The place stored for typed coordinates: name `"lat, lon"`, no time zone. */
        fun coordinatePlace(lat: Double, lon: Double): Place =
            Place(name = "${formatCoordinate(lat)}, ${formatCoordinate(lon)}", lat = lat, lon = lon, timezone = null)

        /** Parses a typed coordinate; accepts `,` as the decimal separator. */
        fun parseCoordinate(text: String): Double? =
            text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

        /** Maps a search failure to its inline message. */
        fun messageFor(failure: Failure): LocationMessage = when (failure) {
            is Failure.Unreachable, Failure.Timeout -> LocationMessage.Offline
            is Failure.Tls -> LocationMessage.Tls
            is Failure.BadResponse -> LocationMessage.Service(failure.detail)
            is Failure.Server -> LocationMessage.Service("HTTP ${failure.httpCode}")
            else -> LocationMessage.Service(null)
        }
    }
}
