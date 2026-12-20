package dev.maharshpatel.pframe.core.store

import android.content.Context
import android.os.Build
import androidx.core.net.toUri
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

/**
 * Settings export and import through documents the owner picks with the system file picker
 * (F01 section 5, phones and tablets 2026-12-20). Android 10 (the frame) keeps the fixed
 * file [SettingsFiles.defaultFile]; on Android 11+ apps can no longer write `/sdcard/PFrame`,
 * so screens ask for a document instead when [usePicker] is true.
 */
interface SettingsDocuments {

    /** True on Android 11+: export and import use the system file picker. */
    val usePicker: Boolean

    /** Writes the settings to the document [uri] (a `content://` URI from `CreateDocument`). */
    suspend fun exportTo(uri: String, includeSecrets: Boolean): Outcome<Unit>

    /** Reads and validates settings from the document [uri] (from `OpenDocument`). */
    suspend fun importFrom(uri: String): Outcome<Settings>

    /** Constants for the pickers. */
    companion object {
        /** MIME type of a created export document. */
        const val MIME_TYPE = "application/json"

        /** MIME types offered by the open picker; pushed files often have no JSON type. */
        val OPEN_MIME_TYPES: Array<String> = arrayOf("application/json", "text/plain", "application/octet-stream")

        /** True when Android [sdk] needs the file picker (11+, `Build.VERSION_CODES.R`). */
        fun usePicker(sdk: Int): Boolean = sdk >= Build.VERSION_CODES.R
    }
}

/**
 * [SettingsDocuments] with the content resolver. Streams are opened and closed here, on the
 * IO dispatcher; [SettingsRepository] writes and parses. Never throws.
 *
 * @param context application context.
 * @param repository the settings repository (stream export and import).
 * @param dispatchers stream opening runs on `io`.
 * @param sdk Android version, for [usePicker].
 */
class AndroidSettingsDocuments(
    private val context: Context,
    private val repository: SettingsRepository,
    private val dispatchers: DispatcherProvider,
    sdk: Int = Build.VERSION.SDK_INT,
) : SettingsDocuments {

    override val usePicker: Boolean = SettingsDocuments.usePicker(sdk)

    override suspend fun exportTo(uri: String, includeSecrets: Boolean): Outcome<Unit> = open("export") {
        val out = context.contentResolver.openOutputStream(uri.toUri(), "wt") ?: return@open Outcome.Err(Failure.NotFound)
        out.use { repository.exportTo(it, includeSecrets) }
    }

    override suspend fun importFrom(uri: String): Outcome<Settings> = open("import") {
        val input = context.contentResolver.openInputStream(uri.toUri()) ?: return@open Outcome.Err(Failure.NotFound)
        input.use { repository.importFrom(it) }
    }

    private suspend fun <T> open(what: String, block: suspend () -> Outcome<T>): Outcome<T> = withContext(dispatchers.io) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: FileNotFoundException) {
            Outcome.Err(Failure.NotFound)
        } catch (e: Exception) {
            // SecurityException (permission revoked) or IOException; the URI is not logged.
            Log.e(TAG, "settings $what document failed", e)
            Outcome.Err(Failure.Unknown(e))
        }
    }

    private companion object {
        const val TAG = "SettingsDocuments"
    }
}
