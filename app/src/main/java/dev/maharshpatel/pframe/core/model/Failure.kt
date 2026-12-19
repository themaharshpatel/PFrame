package dev.maharshpatel.pframe.core.model

/**
 * Every way an operation in PFrame can fail. Mapped from exceptions and HTTP responses by F02
 * (`mapError`), shown to the owner by F08 (setup error texts), F09 and F10.
 *
 * Causes are kept as [Throwable] for logging only; they are never shown to the owner.
 */
sealed interface Failure {

    /** DNS failure, refused connection or no route to the host (CON-6). */
    data class Unreachable(val cause: Throwable? = null) : Failure

    /** TLS handshake or certificate problem. */
    data class Tls(val cause: Throwable? = null) : Failure

    /**
     * A proxy, access gate or login page answered instead of Immich (3xx, HTML on an API path,
     * or 401/403 without an Immich error body).
     *
     * @property httpCode HTTP status that was received.
     * @property hint short English explanation, for example "redirected to a login page".
     */
    data class RejectedBeforeImmich(val httpCode: Int, val hint: String) : Failure

    /** Immich itself rejected the API key (401 with an Immich error body). */
    data object InvalidApiKey : Failure

    /**
     * The API key lacks a permission an endpoint needs (403 with an Immich error body).
     *
     * @property endpoint API path that was refused, without host or query.
     * @property permission Immich permission name if known, for example `asset.read`.
     */
    data class MissingPermission(val endpoint: String, val permission: String? = null) : Failure

    /**
     * The server version is below what PFrame needs.
     *
     * @property found version reported by the server.
     * @property required lowest supported version.
     */
    data class ServerTooOld(val found: SemVer, val required: SemVer) : Failure

    /** The requested item does not exist (404 on `/assets/{id}...`). */
    data object NotFound : Failure

    /** The server answered with a 5xx [httpCode]. */
    data class Server(val httpCode: Int) : Failure

    /** Connect, read or call timeout. */
    data object Timeout : Failure

    /** The answer could not be parsed or broke a rule (for example "https required"). */
    data class BadResponse(val detail: String) : Failure

    /** A root command was needed but root is not granted or not installed. */
    data object RootUnavailable : Failure

    /** Anything else; [cause] is logged (redacted) but not shown. */
    data class Unknown(val cause: Throwable? = null) : Failure
}

/**
 * True for failures that mean "the server cannot be reached right now" and put the photo pool
 * into offline mode (F03 section 5): [Failure.Unreachable], [Failure.Timeout], [Failure.Server].
 */
val Failure.isConnectivityProblem: Boolean
    get() = this is Failure.Unreachable || this is Failure.Timeout || this is Failure.Server
