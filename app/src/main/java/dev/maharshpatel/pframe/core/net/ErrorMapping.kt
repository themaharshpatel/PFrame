package dev.maharshpatel.pframe.core.net

import dev.maharshpatel.pframe.core.model.Failure
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Maps exceptions and HTTP responses of Immich calls to [Failure] (F02 section 4, CON-6).
 * Pure functions, unit-tested row by row (`ErrorMappingTest`).
 */
object ErrorMapping {

    /** Hint of [Failure.RejectedBeforeImmich] for a 3xx or an HTML answer. */
    const val HINT_LOGIN_PAGE = "redirected to a login page"

    /** Hint of [Failure.RejectedBeforeImmich] for a 401 or 403 that Immich did not send. */
    const val HINT_GATE = "a proxy or access gate refused the request"

    private val json = Json { ignoreUnknownKeys = true }
    private val permissionInMessage = Regex("""Missing required permission: ([a-zA-Z0-9_.]+)""")

    /** Maps an exception thrown by a call (network, TLS, timeout or parsing). */
    fun mapError(error: Throwable): Failure = when (error) {
        is HttpsRequiredException -> Failure.BadResponse("https required")
        is SSLException -> Failure.Tls(error)
        is SocketTimeoutException -> Failure.Timeout
        is UnknownHostException, is ConnectException, is NoRouteToHostException -> Failure.Unreachable(error)
        is InterruptedIOException -> Failure.Timeout
        is SocketException -> Failure.Unreachable(error)
        is SerializationException -> Failure.BadResponse("unexpected JSON: ${error.javaClass.simpleName}")
        is IOException -> Failure.Unknown(error)
        else -> Failure.Unknown(error)
    }

    /**
     * Maps an HTTP answer, or returns null when it is a usable success (2xx, not HTML).
     *
     * @param code HTTP status.
     * @param contentType `Content-Type` header, if any.
     * @param body response body text (read only for 4xx), if any.
     * @param path request path relative to `/api`, for example `/assets/<id>` (no query).
     */
    fun mapError(code: Int, contentType: String?, body: String?, path: String): Failure? {
        val html = contentType?.contains("text/html", ignoreCase = true) == true
        return when {
            code in 300..399 -> Failure.RejectedBeforeImmich(code, HINT_LOGIN_PAGE)
            code in 200..299 && html -> Failure.RejectedBeforeImmich(code, HINT_LOGIN_PAGE)
            code in 200..299 -> null
            code == 401 || code == 403 -> {
                val message = immichErrorMessage(contentType, body)
                when {
                    message == null -> Failure.RejectedBeforeImmich(code, HINT_GATE)
                    code == 401 -> Failure.InvalidApiKey
                    else -> Failure.MissingPermission(path, permissionInMessage.find(message)?.groupValues?.get(1))
                }
            }
            code == 404 && path.startsWith("/assets/") -> Failure.NotFound
            code >= 500 -> Failure.Server(code)
            else -> Failure.BadResponse("HTTP $code")
        }
    }

    /**
     * The `message` of an Immich error body, or null when [body] is not one.
     *
     * Immich 3.4.2 answers errors with JSON `{"message": "..."}` (its exception filter removes
     * NestJS's `error` and `statusCode`; older servers still send them). A body without a
     * string `message`, or one that is not JSON, came from something in front of Immich.
     */
    fun immichErrorMessage(contentType: String?, body: String?): String? {
        if (body.isNullOrBlank()) return null
        if (contentType != null && !contentType.contains("json", ignoreCase = true)) return null
        val obj = try {
            json.parseToJsonElement(body).jsonObject
        } catch (e: SerializationException) {
            return null
        } catch (e: IllegalArgumentException) {
            return null
        }
        return obj.stringField("message")
    }

    private fun JsonObject.stringField(name: String): String? =
        (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
