package dev.maharshpatel.pframe.core.net

import android.content.Context
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

/**
 * Factory of F02's HTTP clients (F02 section 1). Called only by `AppContainer`. This is the
 * only place in the app allowed to call `OkHttpClient.Builder()`; every other client comes
 * from `baseHttp.newBuilder()` so all share one `Dispatcher` and `ConnectionPool`
 * (`NoStrayOkHttpClientsTest` enforces it).
 */
object NetModule {

    /**
     * Creates `baseHttp`: shared dispatcher and connection pool, logging interceptor (path and
     * status only), connect 10 s, read 15 s. Never used directly for requests.
     *
     * @param context application context.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createBaseHttp(context: Context): OkHttpClient = buildBaseHttp()

    /**
     * Creates `immichHttp` from [baseHttp]: adds the Immich auth interceptor that reads
     * [settings] on every request and sends secrets only to the configured host (CON-4).
     *
     * @param baseHttp the base client.
     * @param settings current settings; the interceptor reads `server` from it per request.
     */
    fun createImmichHttp(baseHttp: OkHttpClient, settings: StateFlow<Settings>): OkHttpClient =
        ImmichClients.immichClient(baseHttp, ImmichAuthInterceptor { settings.value.server })

    /**
     * Creates `publicHttp` from [baseHttp] for weather and geocoding; never carries secrets.
     *
     * @param baseHttp the base client.
     */
    fun createPublicHttp(baseHttp: OkHttpClient): OkHttpClient = baseHttp.newBuilder().build()

    /**
     * Builds `baseHttp` without a [Context] (it needs none), for [createBaseHttp] and JVM tests.
     * The only `OkHttpClient.Builder()` call in the app.
     */
    internal fun buildBaseHttp(): OkHttpClient {
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = NetConfig.MAX_REQUESTS
            maxRequestsPerHost = NetConfig.MAX_REQUESTS_PER_HOST
        }
        return OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(okhttp3.ConnectionPool())
            .addInterceptor(LoggingInterceptor())
            .connectTimeout(NetConfig.BASE_CONNECT_TIMEOUT)
            .readTimeout(NetConfig.BASE_READ_TIMEOUT)
            .retryOnConnectionFailure(true)
            .build()
    }
}
