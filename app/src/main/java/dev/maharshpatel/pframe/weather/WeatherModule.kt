package dev.maharshpatel.pframe.weather

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.WeatherRepository
import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus
import okhttp3.OkHttpClient

/**
 * Factory of F07's [WeatherRepository]. Called only by `AppContainer`, once.
 */
object WeatherModule {

    /** F07's own DataStore file (holds `weather.lastJson`). */
    private const val DATASTORE_NAME = "weather"

    /**
     * Creates the Open-Meteo [WeatherRepository] (F07 section 2). The constructor does not
     * block; the 30-minute refresh loop runs in [appScope].
     *
     * @param context application context (own DataStore for the last value, connectivity).
     * @param appScope app-lifetime scope.
     * @param publicHttp client without Immich secrets.
     * @param settingsRepository settings (place, units, URLs).
     * @param clock time source.
     * @param dispatchers dispatchers.
     */
    fun createWeatherRepository(
        context: Context,
        appScope: CoroutineScope,
        publicHttp: OkHttpClient,
        settingsRepository: SettingsRepository,
        clock: AppClock,
        dispatchers: DispatcherProvider,
    ): WeatherRepository {
        val app = context.applicationContext
        val dataStore = PreferenceDataStoreFactory.create(
            scope = appScope + dispatchers.io,
            produceFile = { app.preferencesDataStoreFile(DATASTORE_NAME) },
        )
        return OpenMeteoWeatherRepository(
            scope = appScope,
            api = OpenMeteoClient(publicHttp, dispatchers),
            settingsRepository = settingsRepository,
            store = DataStoreLastWeatherStore(dataStore),
            clock = clock,
            networkAvailable = networkAvailableEvents(app),
        )
    }
}
