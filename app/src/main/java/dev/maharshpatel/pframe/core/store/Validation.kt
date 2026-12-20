package dev.maharshpatel.pframe.core.store

import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.DateFilter
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.SettingsLimits
import dev.maharshpatel.pframe.core.model.map
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Server URL normalisation (F01 section 4), shared by setup (F08), settings (F09) and the
 * repository. Failures are [Failure.BadResponse] with a short English detail.
 */
object ServerUrl {

    /**
     * The one URL shape rule, shared with F02's `core.net.ServerUrls` (F13 unified the two
     * copies): trim; add `https://` if there is no scheme; parse as an [HttpUrl] with a host;
     * lower-case scheme and host (by [HttpUrl]); drop the default port, query, fragment,
     * trailing `/` and a trailing `/api`. Accepts `http` and `https` so a caller can say
     * "https required" itself; any other scheme or an unparsable text gives null.
     *
     * @return the canonical URL without `/api` and without a trailing `/`, for example
     *   `https://immich.test` or `https://immich.test:8443/photos`.
     */
    fun canonical(text: String): String? {
        var s = text.trim()
        if (s.isEmpty()) return null
        if (!s.contains("://")) s = "https://$s"
        val url = s.toHttpUrlOrNull() ?: return null
        if (url.host.isEmpty()) return null
        var path = url.encodedPath.trimEnd('/')
        if (path.endsWith("/api", ignoreCase = true)) path = path.dropLast(4).trimEnd('/')
        val defaultPort = HttpUrl.defaultPort(url.scheme)
        val port = if (url.port == defaultPort) "" else ":${url.port}"
        val host = if (url.host.contains(':')) "[${url.host}]" else url.host
        return "${url.scheme}://$host$port$path"
    }

    /**
     * Normalises what the owner typed with [canonical], and refuses `http://` and other
     * schemes (NFR-9, HTTPS only).
     */
    fun normalize(text: String): Outcome<HttpUrl> {
        val s = text.trim()
        if (s.isEmpty()) return Outcome.Err(Failure.BadResponse("server URL is empty"))
        val schemeEnd = s.indexOf("://")
        if (schemeEnd >= 0) {
            val scheme = s.substring(0, schemeEnd).lowercase()
            if (scheme == "http") return Outcome.Err(Failure.BadResponse("https required"))
            if (scheme != "https") return Outcome.Err(Failure.BadResponse("unsupported scheme"))
        }
        val url = canonical(s)?.toHttpUrlOrNull()
            ?: return Outcome.Err(Failure.BadResponse("not a valid URL"))
        return Outcome.Ok(url)
    }

    /** [normalize] as the text stored in `Settings.server.url`, without a trailing `/`. */
    fun normalizeToString(text: String): Outcome<String> = normalize(text).map { asText(it) }

    /** [url] as stored text: no trailing `/`, for example `https://x:2283/sub`. */
    fun asText(url: HttpUrl): String = url.toString().trimEnd('/')
}

/** Custom header name rules (F01 section 4, CON-2). */
object HeaderNames {

    private val TOKEN = Regex("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$")

    /** Names the app sets itself; the owner may not add them (case-insensitive). */
    val RESERVED: Set<String> = setOf("x-api-key", "host")

    /**
     * Checks [name] after trimming surrounding spaces: an RFC 7230 token that is not in
     * [RESERVED]. Returns the trimmed name.
     */
    fun validate(name: String): Outcome<String> {
        val n = name.trim()
        return when {
            n.isEmpty() -> Outcome.Err(Failure.BadResponse("header name is empty"))
            !TOKEN.matches(n) -> Outcome.Err(Failure.BadResponse("header name has characters that are not allowed"))
            n.lowercase() in RESERVED -> Outcome.Err(Failure.BadResponse("header $n is set by the app"))
            else -> Outcome.Ok(n)
        }
    }
}

/** Clamping and validation of a whole [Settings] (F01 section 4). */
object SettingsRules {

    /** Clamps every numeric setting to [SettingsLimits]. */
    fun clamp(s: Settings): Settings = s.copy(
        photos = s.photos.copy(
            minRating = s.photos.minRating?.coerceIn(SettingsLimits.MIN_RATING),
            refreshHours = s.photos.refreshHours.coerceIn(SettingsLimits.REFRESH_HOURS),
            dateFilter = when (val f = s.photos.dateFilter) {
                is DateFilter.LastDays -> f.copy(days = f.days.coerceAtLeast(1))
                else -> f
            },
        ),
        slideshow = s.slideshow.copy(
            intervalSec = s.slideshow.intervalSec.coerceIn(SettingsLimits.INTERVAL_SEC),
            transitionMs = s.slideshow.transitionMs.coerceIn(SettingsLimits.TRANSITION_MS),
        ),
        schedule = s.schedule.copy(dimLevel = s.schedule.dimLevel.coerceIn(SettingsLimits.DIM_LEVEL)),
        display = s.display.copy(
            brightness = when (val b = s.display.brightness) {
                is Brightness.Manual -> Brightness.Manual(b.level.coerceIn(SettingsLimits.BRIGHTNESS))
                else -> b
            },
        ),
        system = s.system.copy(
            bootDelaySec = s.system.bootDelaySec.coerceIn(SettingsLimits.BOOT_DELAY_SEC),
            cacheMb = s.system.cacheMb.coerceIn(SettingsLimits.CACHE_MB),
        ),
    )

    /**
     * Strict check used by import: the server URL (if not empty) must normalise and every
     * header name must be valid; numbers are clamped. Returns the normalised settings.
     */
    fun validate(s: Settings): Outcome<Settings> {
        val url = if (s.server.url.isBlank()) {
            ""
        } else {
            when (val r = ServerUrl.normalizeToString(s.server.url)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> return r
            }
        }
        val headers = s.server.headers.map { h ->
            when (val r = HeaderNames.validate(h.name)) {
                is Outcome.Ok -> HeaderPair(r.value, h.value)
                is Outcome.Err -> return r
            }
        }
        return Outcome.Ok(clamp(s.copy(server = s.server.copy(url = url, headers = headers))))
    }

    /**
     * Lenient check used by `update`: like [validate], but an invalid URL or header list
     * keeps the [previous] value instead of failing (the UI validates before saving, with
     * [ServerUrl] and [HeaderNames]).
     *
     * @return the settings to store and a reason when something was kept, for the log.
     */
    fun sanitizeUpdate(previous: Settings, next: Settings): Pair<Settings, String?> {
        var reason: String? = null
        val url = if (next.server.url.isBlank()) {
            ""
        } else {
            when (val r = ServerUrl.normalizeToString(next.server.url)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> previous.server.url.also { reason = "server URL refused: ${detail(r.failure)}" }
            }
        }
        val names = next.server.headers.map { HeaderNames.validate(it.name) }
        val headers = if (names.all { it is Outcome.Ok }) {
            next.server.headers.mapIndexed { i, h -> HeaderPair((names[i] as Outcome.Ok).value, h.value) }
        } else {
            val bad = names.first { it is Outcome.Err } as Outcome.Err
            reason = listOfNotNull(reason, "headers refused: ${detail(bad.failure)}").joinToString("; ")
            previous.server.headers
        }
        return clamp(next.copy(server = next.server.copy(url = url, headers = headers))) to reason
    }

    private fun detail(f: Failure): String = (f as? Failure.BadResponse)?.detail ?: f.javaClass.simpleName
}
