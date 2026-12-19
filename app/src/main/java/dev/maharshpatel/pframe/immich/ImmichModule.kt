package dev.maharshpatel.pframe.immich

import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

/**
 * Factory of F02's [ImmichRepository]. Called only by `AppContainer`.
 */
object ImmichModule {

    /**
     * Creates the Retrofit-backed [ImmichRepository] (F02 sections 2 to 6).
     *
     * @param baseHttp base client; Test connection builds its one-off client from it.
     * @param immichHttp client with the auth interceptor, for every saved-settings call.
     * @param settings current settings (server URL for URL builders).
     * @param clock time source (caches, memories date).
     * @param dispatchers dispatchers; network uses `io`.
     */
    fun createImmichRepository(
        baseHttp: OkHttpClient,
        immichHttp: OkHttpClient,
        settings: StateFlow<Settings>,
        clock: AppClock,
        dispatchers: DispatcherProvider,
    ): ImmichRepository = RetrofitImmichRepository(baseHttp, immichHttp, settings, clock, dispatchers)
}
