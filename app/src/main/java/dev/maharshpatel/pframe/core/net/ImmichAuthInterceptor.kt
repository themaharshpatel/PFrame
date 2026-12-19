package dev.maharshpatel.pframe.core.net

import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Settings
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Adds `x-api-key` and the owner's custom headers to requests for the Immich server
 * (CON-1, CON-2, CON-4).
 *
 * [server] is read on every request, so a settings change applies without a restart. Secrets
 * are added only when the request's scheme is `https` and its host and port equal the
 * configured server's; any other host gets nothing. A plain `http` request to the configured
 * host fails with [HttpsRequiredException] before anything is sent.
 *
 * Never throws anything but [IOException] (OkHttp would crash its dispatcher thread).
 *
 * @param server current server settings.
 */
class ImmichAuthInterceptor(private val server: () -> Settings.Server) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val current = server()
        val configured = ServerUrls.normalize(current.url)?.toHttpUrlOrNull()
            ?: return chain.proceed(request)
        if (!sameHostAndPort(request.url, configured)) return chain.proceed(request)
        if (!request.url.isHttps || !configured.isHttps) throw HttpsRequiredException()

        val builder = request.newBuilder()
        for (header in current.headers) {
            try {
                builder.addHeader(header.name.trim(), header.value)
            } catch (e: IllegalArgumentException) {
                // F01 validates names and values; skip anything OkHttp still refuses.
                Log.w(TAG, "skipped invalid custom header '${header.name}'")
            }
        }
        if (current.apiKey.isNotBlank()) {
            try {
                builder.header(API_KEY_HEADER, current.apiKey.trim())
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "API key has characters a header cannot carry")
            }
        }
        return chain.proceed(builder.build())
    }

    /** Constants. */
    companion object {
        /** Immich's API key header (security scheme `api_key`). */
        const val API_KEY_HEADER = "x-api-key"
        private const val TAG = "ImmichAuth"

        /** True when [a] and [b] have the same host (case-insensitive) and port. */
        fun sameHostAndPort(a: HttpUrl, b: HttpUrl): Boolean =
            a.host.equals(b.host, ignoreCase = true) && a.port == b.port
    }
}

/** An Immich request was about to go out over plain `http`; mapped to `BadResponse("https required")`. */
class HttpsRequiredException : IOException("https required")
