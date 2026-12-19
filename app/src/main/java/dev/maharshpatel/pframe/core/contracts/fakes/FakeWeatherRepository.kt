package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.contracts.WeatherRepository
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.model.WeatherNow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory [WeatherRepository]. [search] filters [SampleData.places] by name prefix.
 *
 * @param initial starting weather.
 */
class FakeWeatherRepository(initial: WeatherNow? = SampleData.weather) : WeatherRepository {

    /** Settable weather. */
    val weather = MutableStateFlow(initial)

    /** Number of [refresh] calls. */
    var refreshCount: Int = 0
        private set

    /** Current weather. */
    override val now: StateFlow<WeatherNow?> = weather.asStateFlow()

    /** Sample places whose name starts with [text] (case-insensitive); empty under 2 chars. */
    override suspend fun search(text: String): Outcome<List<PlaceMatch>> {
        val query = text.trim()
        if (query.length < 2) return Outcome.Ok(emptyList())
        return Outcome.Ok(SampleData.places.filter { it.name.startsWith(query, ignoreCase = true) })
    }

    /** Counts calls. */
    override suspend fun refresh() {
        refreshCount++
    }
}
