package dev.maharshpatel.pframe.weather

import android.content.Context
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.WeatherRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeWeatherRepository
import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient

/**
 * Factory of F07's [WeatherRepository]. Called only by `AppContainer`.
 * F00 stub: returns [FakeWeatherRepository]. F07 replaces the body.
 */
object WeatherModule {

    /**
     * Creates the Open-Meteo [WeatherRepository] (F07 section 2). The constructor must not
     * block; start the 30-minute refresh loop in [appScope].
     *
     * @param context application context (own DataStore for the last value, connectivity).
     * @param appScope app-lifetime scope.
     * @param publicHttp client without Immich secrets.
     * @param settingsRepository settings (place, units, URLs).
     * @param clock time source.
     * @param dispatchers dispatchers.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createWeatherRepository(
        context: Context,
        appScope: CoroutineScope,
        publicHttp: OkHttpClient,
        settingsRepository: SettingsRepository,
        clock: AppClock,
        dispatchers: DispatcherProvider,
    ): WeatherRepository = FakeWeatherRepository()
}
