package dev.maharshpatel.pframe.weather

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.WeatherNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The last good weather and the place it is for, persisted so the overlay shows at once after
 * a reboot (F07 section 2).
 *
 * @property place the place the weather was fetched for.
 * @property weather the value.
 */
@Serializable
data class SavedWeather(val place: Place, val weather: WeatherNow)

/** Persists the last good [SavedWeather]. */
interface LastWeatherStore {

    /** The saved value, or null if none or unreadable. */
    suspend fun read(): SavedWeather?

    /** Saves [saved], replacing the previous value. */
    suspend fun write(saved: SavedWeather)
}

/**
 * [LastWeatherStore] in F07's own DataStore file, as JSON under key `weather.lastJson`.
 * Errors are logged and swallowed: a missing value only means the overlay waits for a fetch.
 *
 * @param dataStore F07's preferences DataStore.
 */
class DataStoreLastWeatherStore(private val dataStore: DataStore<Preferences>) : LastWeatherStore {

    override suspend fun read(): SavedWeather? = try {
        dataStore.data.first()[KEY]?.let { json.decodeFromString(SavedWeather.serializer(), it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not read the saved weather", e)
        null
    }

    override suspend fun write(saved: SavedWeather) {
        try {
            val text = json.encodeToString(SavedWeather.serializer(), saved)
            dataStore.edit { it[KEY] = text }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not save the weather", e)
        }
    }

    private companion object {
        const val TAG = "Weather"
        val KEY = stringPreferencesKey("weather.lastJson")
        val json = Json { ignoreUnknownKeys = true }
    }
}
