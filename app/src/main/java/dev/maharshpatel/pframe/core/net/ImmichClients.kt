package dev.maharshpatel.pframe.core.net

import dev.maharshpatel.pframe.core.model.Settings
import okhttp3.OkHttpClient
import java.time.Duration

/** Network limits and timeouts of F02 section 1. */
object NetConfig {
    /** Shared dispatcher: most requests at once (assumption, tune in F13). */
    const val MAX_REQUESTS = 16

    /** Shared dispatcher: most requests at once to one host. */
    const val MAX_REQUESTS_PER_HOST = 6

    /** `baseHttp` connect timeout. */
    val BASE_CONNECT_TIMEOUT: Duration = Duration.ofSeconds(10)

    /** `baseHttp` read timeout. */
    val BASE_READ_TIMEOUT: Duration = Duration.ofSeconds(15)

    /** Immich clients' read timeout. */
    val IMMICH_READ_TIMEOUT: Duration = Duration.ofSeconds(30)

    /** Immich clients' whole-call timeout. */
    val IMMICH_CALL_TIMEOUT: Duration = Duration.ofSeconds(60)
}

/**
 * Builds the Immich clients from `baseHttp` (never from each other), so they share its
 * dispatcher and connection pool but only carry their own auth interceptor.
 */
object ImmichClients {

    /**
     * An Immich client: [auth] added, redirects off (a 3xx is a CON-6 signal), read 30 s,
     * call 60 s.
     */
    fun immichClient(baseHttp: OkHttpClient, auth: ImmichAuthInterceptor): OkHttpClient =
        baseHttp.newBuilder()
            .addInterceptor(auth)
            .followRedirects(false)
            .followSslRedirects(false)
            .readTimeout(NetConfig.IMMICH_READ_TIMEOUT)
            .callTimeout(NetConfig.IMMICH_CALL_TIMEOUT)
            .build()

    /**
     * The one-off client of Test connection, with the unsaved [server] values instead of the
     * saved ones. Built from `baseHttp`, never from `immichHttp`.
     *
     * @param sendApiKey false for the steps that send the custom headers only (`/server/ping`).
     */
    fun testClient(baseHttp: OkHttpClient, server: Settings.Server, sendApiKey: Boolean): OkHttpClient {
        val effective = if (sendApiKey) server else server.copy(apiKey = "")
        return immichClient(baseHttp, ImmichAuthInterceptor { effective })
    }
}
