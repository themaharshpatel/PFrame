package dev.maharshpatel.pframe.core.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Server URL helpers for F02.
 *
 * F01 owns `ServerUrl.normalize` (F02 section 5 step 1), which is not merged yet; this is the
 * same rule kept inside F02 so the client never depends on F01's package. Both must agree:
 * trim, add `https://` when no scheme is given, lower-case scheme and host, drop query,
 * fragment, trailing slashes and a trailing `/api`.
 */
object ServerUrls {

    /**
     * The normalised server URL without `/api`, for example `https://immich.test` or
     * `https://immich.test:8443/photos`, or null when [raw] is not an http(s) URL with a host.
     * An `http://` URL is kept as `http` so the caller can refuse it with "https required".
     */
    fun normalize(raw: String): String? {
        var text = raw.trim()
        if (text.isEmpty()) return null
        if (!text.contains("://")) text = "https://$text"
        val url = text.toHttpUrlOrNull() ?: return null
        if (url.host.isEmpty()) return null
        var path = url.encodedPath.trimEnd('/')
        if (path.endsWith("/api", ignoreCase = true)) path = path.dropLast(4).trimEnd('/')
        val defaultPort = if (url.isHttps) 443 else 80
        val port = if (url.port == defaultPort) "" else ":${url.port}"
        val host = if (url.host.contains(':')) "[${url.host}]" else url.host
        return "${url.scheme}://$host$port$path"
    }

    /** `<normalized url>/api`, or null when [raw] is not a valid URL. */
    fun apiBase(raw: String): String? = normalize(raw)?.let { "$it/api" }

    /**
     * Path of an API request relative to `/api`, for example `/albums` for
     * `https://immich.test/photos/api/albums?x=1`. Paths without `/api` are returned whole.
     */
    fun apiPath(encodedPath: String): String {
        val index = encodedPath.indexOf("/api/")
        return if (index < 0) encodedPath else encodedPath.substring(index + 4)
    }
}
