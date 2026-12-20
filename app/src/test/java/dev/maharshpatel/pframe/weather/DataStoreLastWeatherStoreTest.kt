package dev.maharshpatel.pframe.weather

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant

/** The last good value survives a restart (a new DataStore on the same file). */
class DataStoreLastWeatherStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val saved = SavedWeather(
        Place("12.3456, -7.8900", lat = 12.3456, lon = -7.89, timezone = null),
        WeatherNow(21.5, 25.0, 14.0, Units.Imperial, 61, true, Instant.parse("2026-12-19T09:00:00Z")),
    )

    private fun <T> withStore(block: suspend (DataStoreLastWeatherStore, androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) -> T): T {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = folder.root.resolve("weather.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        return try {
            runBlocking { block(DataStoreLastWeatherStore(dataStore), dataStore) }
        } finally {
            // Wait until the DataStore is closed: a second DataStore on the same file while
            // the first is still active fails, and read() would swallow that as null.
            runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
        }
    }

    @Test
    fun roundTripsUnderLastJsonKey() {
        withStore { store, dataStore ->
            assertNull(store.read())
            store.write(saved)
            val json = dataStore.data.first()[stringPreferencesKey("weather.lastJson")]
            assertTrue(json!!.contains("\"fetchedAt\""))
        }
        // A new instance (as after a reboot) reads the same value.
        val restored = withStore { store, _ -> store.read() }
        assertEquals(saved, restored)
    }

    @Test
    fun unreadableValueGivesNull() {
        withStore { store, dataStore ->
            dataStore.edit { it[stringPreferencesKey("weather.lastJson")] = "{not json" }
            assertNull(store.read())
        }
    }
}
