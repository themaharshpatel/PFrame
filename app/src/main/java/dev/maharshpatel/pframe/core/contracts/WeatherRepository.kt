package dev.maharshpatel.pframe.core.contracts

import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.model.WeatherNow
import kotlinx.coroutines.flow.StateFlow

/**
 * Weather and place search (implemented by F07 in `weather`). Never sends Immich secrets.
 */
interface WeatherRepository {

    /** Last good weather, or null if none (no place set, or never fetched). */
    val now: StateFlow<WeatherNow?>

    /** Searches places by name (WTH-2); fewer than 2 characters gives an empty list. */
    suspend fun search(text: String): Outcome<List<PlaceMatch>>

    /** Fetches the weather now for the saved place. */
    suspend fun refresh()
}
