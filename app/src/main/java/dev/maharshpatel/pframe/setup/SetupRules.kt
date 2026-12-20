package dev.maharshpatel.pframe.setup

import androidx.annotation.StringRes
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.store.HeaderNames
import dev.maharshpatel.pframe.core.store.ServerUrl

/**
 * The steps of first-run setup (F08 section 1), in order. [route] is the step's route inside
 * the `setup` graph; it is also what the resume draft stores.
 *
 * @property route `setup/<name>`.
 * @property title title string of the step.
 */
enum class SetupStep(val route: String, @StringRes val title: Int) {
    Welcome("setup/welcome", R.string.setup_title_welcome),
    Server("setup/server", R.string.setup_title_server),
    Headers("setup/headers", R.string.setup_title_headers),
    Key("setup/key", R.string.setup_title_key),
    Photos("setup/photos", R.string.setup_title_photos),
    Location("setup/location", R.string.setup_title_location),
    ;

    /** 1-based number for "Step n of 6". */
    val number: Int get() = ordinal + 1

    /** The step before this one, or null on the first. */
    val previous: SetupStep? get() = entries.getOrNull(ordinal - 1)

    /** The step after this one, or null on the last. */
    val next: SetupStep? get() = entries.getOrNull(ordinal + 1)

    /** Companion with route lookup. */
    companion object {
        /** Number of steps. */
        val COUNT: Int get() = entries.size

        /** The step with [route], or null. */
        fun fromRoute(route: String?): SetupStep? = entries.firstOrNull { it.route == route }
    }
}

/**
 * A string resource with its format arguments, resolved by the UI. Keeps the ViewModel free of
 * `Context` while tests can still check which text is shown.
 */
data class UiText(@StringRes val id: Int, val args: List<Any> = emptyList())

/** Result of checking the typed server URL (step 2). */
sealed interface UrlCheck {
    /** Nothing typed yet. */
    data object Empty : UrlCheck

    /**
     * Normalises.
     *
     * @property url normalised base URL, without `/api`.
     */
    data class Valid(val url: String) : UrlCheck {
        /** What the preview shows: the base URL plus `/api`. */
        val apiUrl: String get() = "$url/api"
    }

    /**
     * Does not normalise.
     *
     * @property error text shown under the field.
     */
    data class Invalid(val error: UiText) : UrlCheck
}

/**
 * Problems of one header row (section 2).
 *
 * @property name error under the name field, or null.
 * @property value error under the value field, or null.
 */
data class RowProblems(val name: UiText?, val value: UiText?) {
    /** True if the row blocks Next. */
    val blocks: Boolean get() = name != null || value != null
}

/** Pure rules of setup: validation, Next gating and error texts. */
object SetupRules {

    /** Checks the typed URL with F01's [ServerUrl.normalizeToString]. */
    fun checkUrl(text: String): UrlCheck {
        if (text.isBlank()) return UrlCheck.Empty
        return when (val r = ServerUrl.normalizeToString(text)) {
            is Outcome.Ok -> UrlCheck.Valid(r.value)
            is Outcome.Err -> UrlCheck.Invalid(urlError(text))
        }
    }

    private fun urlError(text: String): UiText {
        val t = text.trim()
        val scheme = t.substringBefore("://", missingDelimiterValue = "").lowercase()
        return when {
            scheme == "http" -> UiText(R.string.setup_server_error_https)
            scheme.isNotEmpty() && scheme != "https" -> UiText(R.string.setup_server_error_scheme)
            else -> UiText(R.string.setup_server_error_invalid)
        }
    }

    /**
     * Checks one row: the name with F01's [HeaderNames.validate]; a row with a name needs a
     * value ("Value needed"). Values may be empty while the name is still empty.
     */
    fun checkRow(name: String, value: String): RowProblems {
        val nameError = when (HeaderNames.validate(name)) {
            is Outcome.Ok -> null
            is Outcome.Err -> {
                val n = name.trim()
                when {
                    n.isEmpty() -> UiText(R.string.setup_headers_error_name_needed)
                    n.lowercase() in HeaderNames.RESERVED -> UiText(R.string.setup_headers_error_name_reserved, listOf(n))
                    else -> UiText(R.string.setup_headers_error_name_chars)
                }
            }
        }
        val valueError = if (name.isNotBlank() && value.isEmpty()) UiText(R.string.setup_headers_error_value_needed) else null
        return RowProblems(nameError, valueError)
    }

    /** Headers to send and save: names trimmed; null if any row blocks. */
    fun validHeaders(rows: List<HeaderRow>): List<HeaderPair>? {
        if (rows.any { checkRow(it.name, it.value).blocks }) return null
        return rows.map { HeaderPair(it.name.trim(), it.value) }
    }

    /**
     * The F08 section 3 text of a connection [failure] (CON-6). F08 owns these texts; F10's
     * `pickers.failureText` and F09 use them too.
     */
    fun failureText(failure: Failure): UiText = when (failure) {
        is Failure.Unreachable -> UiText(R.string.setup_error_unreachable)
        is Failure.Tls -> UiText(R.string.setup_error_tls)
        Failure.Timeout -> UiText(R.string.setup_error_timeout)
        is Failure.RejectedBeforeImmich -> UiText(R.string.setup_error_rejected)
        Failure.InvalidApiKey -> UiText(R.string.setup_error_api_key)
        is Failure.MissingPermission -> UiText(R.string.setup_error_permission, listOf(failure.permission ?: failure.endpoint))
        is Failure.ServerTooOld ->
            UiText(R.string.setup_error_too_old, listOf(failure.found.toString(), failure.required.toString()))
        is Failure.BadResponse -> other(failure.detail)
        is Failure.Server -> other("HTTP ${failure.httpCode}")
        Failure.NotFound -> other("HTTP 404")
        Failure.RootUnavailable -> other("root")
        is Failure.Unknown -> other(failure.cause?.javaClass?.simpleName ?: "unknown")
    }

    private fun other(detail: String) = UiText(R.string.setup_error_other, listOf(detail))

    /**
     * The checklist line that failed for [failure] (F02 section 5 order): a version that is too
     * old fails "Server version"; a rejected key or a missing permission fails "API key";
     * everything else fails "Reach server".
     */
    fun failedCheck(failure: Failure): ConnectionCheck = when (failure) {
        is Failure.ServerTooOld -> ConnectionCheck.Version
        Failure.InvalidApiKey, is Failure.MissingPermission -> ConnectionCheck.Key
        else -> ConnectionCheck.Reach
    }
}

/** The lines of the Test connection checklist (section 3), in order. */
enum class ConnectionCheck(@StringRes val label: Int) {
    Reach(R.string.setup_check_reach),
    Version(R.string.setup_check_version),
    Key(R.string.setup_check_key),
    Permissions(R.string.setup_check_permissions),
}

/** Icon state of one checklist line. */
enum class CheckStatus { Pending, Running, Passed, Failed, Warning }

/**
 * One line of the Test connection checklist.
 *
 * @property check which line.
 * @property status spinner, tick, cross, warning or nothing yet.
 * @property detail text under the label, or null.
 */
data class CheckLine(val check: ConnectionCheck, val status: CheckStatus, val detail: UiText? = null)

/** Builds the checklist of a [TestState]; empty while no test ran for the current values. */
fun checklist(test: TestState): List<CheckLine> = when (test) {
    TestState.Idle -> emptyList()
    TestState.Running -> ConnectionCheck.entries.map {
        CheckLine(it, if (it == ConnectionCheck.Reach) CheckStatus.Running else CheckStatus.Pending)
    }
    is TestState.Passed -> {
        val info = test.info
        listOf(
            CheckLine(ConnectionCheck.Reach, CheckStatus.Passed),
            CheckLine(ConnectionCheck.Version, CheckStatus.Passed, UiText(R.string.setup_check_version_value, listOf(info.version.toString()))),
            CheckLine(ConnectionCheck.Key, CheckStatus.Passed, UiText(R.string.setup_check_key_value, listOf(info.userName))),
            if (info.missingPermissions.isEmpty()) {
                CheckLine(ConnectionCheck.Permissions, CheckStatus.Passed, UiText(R.string.setup_check_permissions_ok))
            } else {
                CheckLine(
                    ConnectionCheck.Permissions,
                    CheckStatus.Warning,
                    UiText(R.string.setup_check_permissions_missing, listOf(info.missingPermissions.joinToString(", "))),
                )
            },
        )
    }
    is TestState.Failed -> {
        val failed = SetupRules.failedCheck(test.failure)
        ConnectionCheck.entries.map {
            when {
                it.ordinal < failed.ordinal -> CheckLine(it, CheckStatus.Passed)
                it == failed -> CheckLine(it, CheckStatus.Failed, SetupRules.failureText(test.failure))
                else -> CheckLine(it, CheckStatus.Pending)
            }
        }
    }
}

/**
 * One row of the header editor.
 *
 * @property id stable id for list keys and focus; not saved.
 * @property name header name as typed.
 * @property value header value as typed (secret).
 */
data class HeaderRow(val id: Long, val name: String, val value: String) {
    /** Masks the value. */
    override fun toString(): String = "HeaderRow(id=$id, name=$name, value=***)"
}
