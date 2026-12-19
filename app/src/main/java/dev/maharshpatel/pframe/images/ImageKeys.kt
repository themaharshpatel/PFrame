package dev.maharshpatel.pframe.images

import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.net.ErrorMapping

/** Disk cache keys of F04 section 1. Pure, unit-tested. */
object ImageKeys {

    /**
     * Disk cache key of an Immich image URL: the URL without query and fragment, plus the
     * `size` query value (`preview`, `thumbnail`), for example
     * `https://immich.test/api/assets/<id>/thumbnail#size=preview`. Stable for the same id
     * and size; independent of any other query parameter.
     */
    fun diskKey(url: String): String {
        val cut = url.indexOfAny(charArrayOf('?', '#')).let { if (it < 0) url.length else it }
        val base = url.substring(0, cut)
        val size = url.substringAfter('?', "")
            .substringBefore('#')
            .split('&')
            .firstOrNull { it.startsWith("size=") }
            ?.removePrefix("size=")
        return if (size.isNullOrEmpty()) base else "$base#size=$size"
    }

    /** The request path relative to `/api` (for [ErrorMapping]), or the bare path. */
    internal fun apiPath(url: String): String {
        val noQuery = url.substringBefore('?').substringBefore('#')
        val path = noQuery.substringAfter("://", noQuery).let { rest ->
            val slash = rest.indexOf('/')
            if (slash < 0) "/" else rest.substring(slash)
        }
        val api = path.indexOf("/api/")
        return if (api >= 0) path.substring(api + 4) else path
    }
}

/** Maps a failed image download to [Failure] (F04 section 2 step 5). */
internal object ImageFailures {

    /**
     * Maps an HTTP status of an image request. 404 on an asset gives [Failure.NotFound], so
     * F05 drops the photo. Coil does not keep the error body, so a JSON `Content-Type` stands
     * in for "Immich wrote this body" (F02's rule for 401 and 403).
     */
    fun fromHttp(code: Int, contentType: String?, url: String): Failure {
        val path = ImageKeys.apiPath(url)
        val body = if (contentType?.contains("json", ignoreCase = true) == true) """{"message":""}""" else null
        return ErrorMapping.mapError(code, contentType, body, path) ?: Failure.BadResponse("HTTP $code")
    }

    /** Maps an exception thrown while loading (network, TLS, timeout, decode). */
    fun fromThrowable(error: Throwable): Failure = ErrorMapping.mapError(error)
}
