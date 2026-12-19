package dev.maharshpatel.pframe.weather

import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.WeatherRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.model.WeatherNow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Duration

/**
 * Open-Meteo [WeatherRepository] (F07 section 2).
 *
 * - Restores the last good value from [store] at start, if it is for the saved place.
 * - While a place is set, fetches at once (or when the restored value turns 30 minutes old),
 *   then every 30 minutes; after a failure retries after 1, 2, 5, then every 30 minutes, and
 *   keeps the last value meanwhile (F06 hides it after 2 hours, WTH-6).
 * - A change of place, units or API URL restarts the cycle with an immediate fetch. On a
 *   units change the old value stays until the new one arrives (F06 hides the mismatch).
 * - [networkAvailable] fetches early when the value is missing or 30 minutes old.
 * - No place: no calls and [now] is null.
 *
 * Timing uses `delay`, so it follows the coroutine clock; ages use [clock].
 *
 * @param scope app-lifetime scope for the refresh loop.
 * @param api the Open-Meteo calls.
 * @param settingsRepository place, units and URLs.
 * @param store persisted last good value.
 * @param clock time source for `fetchedAt` and ages.
 * @param networkAvailable emits when the network comes back.
 */
class OpenMeteoWeatherRepository(
    scope: CoroutineScope,
    private val api: WeatherApi,
    private val settingsRepository: SettingsRepository,
    private val store: LastWeatherStore,
    private val clock: AppClock,
    networkAvailable: Flow<Unit>,
) : WeatherRepository {

    private val current = MutableStateFlow<WeatherNow?>(null)
    private val fetchLock = Mutex()
    private val wakeups = Channel<Unit>(Channel.CONFLATED)

    @Volatile
    private var lastGood: SavedWeather? = null

    override val now: StateFlow<WeatherNow?> = current.asStateFlow()

    init {
        scope.launch { networkAvailable.collect { wakeups.trySend(Unit) } }
        scope.launch {
            lastGood = store.read()
            settingsRepository.firstLoaded()
            settingsRepository.settings
                .map { Key.of(it) }
                .distinctUntilChanged()
                .collectLatest { runCycle(it) }
        }
    }

    override suspend fun search(text: String): Outcome<List<PlaceMatch>> {
        val query = text.trim()
        if (query.length < MIN_SEARCH_LENGTH) return Outcome.Ok(emptyList())
        return api.search(settingsRepository.settings.value.weather.geocodingUrl, query)
    }

    override suspend fun refresh() {
        val key = Key.of(settingsRepository.settings.value)
        if (key.place != null) fetch(key)
    }

    private suspend fun runCycle(key: Key) {
        val place = key.place
        if (place == null) {
            current.value = null
            return
        }
        current.value = lastGood?.takeIf { it.place == place }?.weather
        var wait = current.value?.takeIf { it.unit == key.units }
            ?.let { (REFRESH - age(it)).coerceAtLeast(Duration.ZERO) } ?: Duration.ZERO
        var failures = 0
        while (true) {
            waitUntilDue(key, wait)
            if (fetch(key)) {
                failures = 0
                wait = REFRESH
            } else {
                wait = BACKOFF[failures.coerceAtMost(BACKOFF.lastIndex)]
                failures++
            }
        }
    }

    /** Waits [wait], or less if the network comes back while the value is stale. */
    private suspend fun waitUntilDue(key: Key, wait: Duration) {
        val deadline = clock.now().plus(wait)
        while (true) {
            val remaining = Duration.between(clock.now(), deadline)
            if (remaining <= Duration.ZERO) return
            withTimeoutOrNull(remaining.toMillis()) { wakeups.receive() } ?: return
            if (isStale(key)) return
        }
    }

    private fun isStale(key: Key): Boolean {
        val value = current.value ?: return true
        return value.unit != key.units || age(value) >= REFRESH
    }

    private fun age(value: WeatherNow): Duration = Duration.between(value.fetchedAt, clock.now().toInstant())

    /** Fetches for [key]; true on success. A result for an outdated key is dropped. */
    private suspend fun fetch(key: Key): Boolean = fetchLock.withLock {
        val place = key.place ?: return false
        when (val result = api.forecast(key.apiUrl, place, key.units, clock.now().toInstant())) {
            is Outcome.Ok -> {
                if (Key.of(settingsRepository.settings.value) != key) return false
                val saved = SavedWeather(place, result.value)
                lastGood = saved
                current.value = result.value
                store.write(saved)
                true
            }
            is Outcome.Err -> {
                Log.w(TAG, "Weather refresh failed: ${result.failure.javaClass.simpleName}")
                false
            }
        }
    }

    private data class Key(val place: Place?, val units: Units, val apiUrl: String) {
        companion object {
            fun of(settings: Settings) =
                Key(settings.weather.place, settings.weather.units, settings.weather.apiUrl)
        }
    }

    /** Timing constants (F07 section 2). */
    companion object {
        private const val TAG = "Weather"

        /** Searches need at least this many characters (WTH-2). */
        const val MIN_SEARCH_LENGTH = 2

        /** Refresh cadence, and the age at which a value is due again. */
        val REFRESH: Duration = Duration.ofMinutes(30)

        /** Waits after the 1st, 2nd, 3rd and later failures in a row. */
        val BACKOFF: List<Duration> = listOf(1L, 2L, 5L, 30L).map { Duration.ofMinutes(it) }
    }
}
