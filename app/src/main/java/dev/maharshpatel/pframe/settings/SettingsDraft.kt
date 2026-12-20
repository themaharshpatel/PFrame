package dev.maharshpatel.pframe.settings

import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.store.HeaderNames
import dev.maharshpatel.pframe.core.store.ServerUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Pure rules of the settings draft (F09 section 2): what counts as a Server change, how the
 * server fields are validated before Test connection, and how the draft is merged into the
 * stored settings when it is applied.
 */
object SettingsDraft {

    /** Header rows with neither name nor value are dropped (an "Add header" never filled in). */
    fun cleanHeaders(headers: List<HeaderPair>): List<HeaderPair> =
        headers.filterNot { it.name.isBlank() && it.value.isEmpty() }

    /**
     * Error of one header row, or null. Names follow F01's rule; a row with a name needs a
     * value ("Value needed", F08 section 2).
     */
    fun headerError(header: HeaderPair): Failure? {
        if (header.name.isBlank() && header.value.isEmpty()) return null
        (HeaderNames.validate(header.name) as? Outcome.Err)?.let { return it.failure }
        if (header.value.isEmpty()) return Failure.BadResponse(VALUE_NEEDED)
        return null
    }

    /** Error of the server URL text, or null. An empty URL is an error too. */
    fun urlError(url: String): Failure? = (ServerUrl.normalize(url) as? Outcome.Err)?.failure

    /**
     * The draft server as it would be tested and stored: URL normalised, header names trimmed,
     * empty rows dropped. `Err` with the first problem (URL, a header row, an empty API key).
     */
    fun validateServer(server: Settings.Server): Outcome<Settings.Server> {
        val url = when (val r = ServerUrl.normalizeToString(server.url)) {
            is Outcome.Ok -> r.value
            is Outcome.Err -> return r
        }
        val headers = cleanHeaders(server.headers).map { h ->
            headerError(h)?.let { return Outcome.Err(it) }
            HeaderPair(h.name.trim(), h.value)
        }
        if (server.apiKey.isBlank()) return Outcome.Err(Failure.BadResponse(API_KEY_EMPTY))
        return Outcome.Ok(server.copy(url = url, headers = headers, apiKey = server.apiKey.trim()))
    }

    /**
     * True if the owner changed the URL, API key or headers in [draft] compared with [saved].
     * Equivalent URLs (`photos.example.com` and `https://photos.example.com/`) are no change.
     */
    fun serverChanged(saved: Settings.Server, draft: Settings.Server): Boolean {
        val url = ServerUrl.normalizeToString(draft.url).let { if (it is Outcome.Ok) it.value else draft.url }
        val headers = cleanHeaders(draft.headers).map { HeaderPair(it.name.trim(), it.value) }
        return url != saved.url || draft.apiKey.trim() != saved.apiKey || headers != saved.headers
    }

    /** True if [url] is an absolute http(s) URL, as the weather API URL must be. */
    fun isValidServiceUrl(url: String): Boolean {
        val parsed = url.trim().toHttpUrlOrNull() ?: return false
        return parsed.isHttps && parsed.host.isNotEmpty()
    }

    /**
     * The settings to store when the draft is applied: [draft] with [server] as the server
     * group. Fields that other screens change while settings are open keep their [current]
     * values: the weather place (F07's location screen saves it at once) and the Home app
     * state (F11 saves it). An invalid weather API URL keeps the current one.
     */
    fun merge(current: Settings, draft: Settings, server: Settings.Server): Settings = draft.copy(
        server = server,
        weather = draft.weather.copy(
            place = current.weather.place,
            apiUrl = if (isValidServiceUrl(draft.weather.apiUrl)) draft.weather.apiUrl.trim() else current.weather.apiUrl,
        ),
        system = draft.system.copy(
            useAsHome = current.system.useAsHome,
            previousHome = current.system.previousHome,
            setupHintShown = current.system.setupHintShown,
        ),
    )

    /**
     * Settings read by import, completed with what the file may lack (F01 section 5): without
     * secrets in the file, the API key and header values of the same server are kept; the
     * Home app state stays as it is on this frame. A file without a server URL keeps the
     * current server.
     */
    fun mergeImport(current: Settings, imported: Settings): Settings {
        val server = if (imported.server.url.isBlank()) {
            current.server
        } else {
            val same = imported.server.url == current.server.url
            val oldValues = if (same) current.server.headers.associate { it.name.lowercase() to it.value } else emptyMap()
            imported.server.copy(
                apiKey = imported.server.apiKey.ifEmpty { if (same) current.server.apiKey else "" },
                headers = imported.server.headers.map { h ->
                    h.copy(value = h.value.ifEmpty { oldValues[h.name.lowercase()].orEmpty() })
                },
                isConfigured = current.server.isConfigured,
            )
        }
        return imported.copy(
            server = server,
            system = imported.system.copy(
                useAsHome = current.system.useAsHome,
                previousHome = current.system.previousHome,
                setupHintShown = current.system.setupHintShown,
            ),
        )
    }

    /** Detail of [Failure.BadResponse] for a header row with a name and no value. */
    const val VALUE_NEEDED = "value needed"

    /** Detail of [Failure.BadResponse] for an empty API key. */
    const val API_KEY_EMPTY = "API key is empty"
}
