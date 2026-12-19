package dev.maharshpatel.pframe.core.net

import android.content.Context
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

/**
 * Factory of F02's HTTP clients (F02 section 1). Called only by `AppContainer`. This is the
 * only place in the app allowed to call `OkHttpClient.Builder()`; every other client comes
 * from `baseHttp.newBuilder()` so all share one `Dispatcher` and `ConnectionPool`.
 *
 * F00 stub: plain clients without interceptors. F02 replaces the bodies.
 */
object NetModule {

    /**
     * Creates `baseHttp`: shared dispatcher and connection pool, logging interceptor (path and
     * status only), connect 10 s, read 15 s. Never used directly for requests.
     *
     * @param context application context.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createBaseHttp(context: Context): OkHttpClient = OkHttpClient.Builder().build()

    /**
     * Creates `immichHttp` from [baseHttp]: adds the Immich auth interceptor that reads
     * [settings] on every request and sends secrets only to the configured host (CON-4).
     *
     * @param baseHttp the base client.
     * @param settings current settings; the interceptor reads `server` from it per request.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createImmichHttp(baseHttp: OkHttpClient, settings: StateFlow<Settings>): OkHttpClient =
        baseHttp.newBuilder().build()

    /**
     * Creates `publicHttp` from [baseHttp] for weather and geocoding; never carries secrets.
     *
     * @param baseHttp the base client.
     */
    fun createPublicHttp(baseHttp: OkHttpClient): OkHttpClient = baseHttp.newBuilder().build()
}
