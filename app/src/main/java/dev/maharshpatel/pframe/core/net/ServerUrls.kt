package dev.maharshpatel.pframe.core.net

import dev.maharshpatel.pframe.core.store.ServerUrl

/**
 * Server URL helpers for F02. The URL shape rule itself is F01's [ServerUrl.canonical]
 * (F02 section 5 step 1); F13 removed the second copy that used to live here.
 */
object ServerUrls {

    /**
     * The normalised server URL without `/api`, for example `https://immich.test` or
     * `https://immich.test:8443/photos`, or null when [raw] is not an http(s) URL with a host.
     * An `http://` URL is kept as `http` so the caller can refuse it with "https required".
     */
    fun normalize(raw: String): String? = ServerUrl.canonical(raw)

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
