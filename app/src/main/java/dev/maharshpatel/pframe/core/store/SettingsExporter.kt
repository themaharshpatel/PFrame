package dev.maharshpatel.pframe.core.store

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import androidx.core.content.ContextCompat
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.InstantSerializer
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant

/** Where settings are exported (F01 section 5, CON-8). */
object SettingsFiles {

    /** File name inside [defaultFile]'s folder. */
    const val FILE_NAME = "pframe-settings.json"

    /**
     * `/sdcard/PFrame/pframe-settings.json`. Legacy external storage (targetSdk 29), so the
     * file survives uninstall. Push one with `adb push pframe-settings.json /sdcard/PFrame/`.
     */
    @Suppress("DEPRECATION")
    fun defaultFile(): File = File(File(Environment.getExternalStorageDirectory(), "PFrame"), FILE_NAME)
}

/**
 * Content of an export file (F01 section 5): every setting plus metadata.
 *
 * @property schemaVersion settings schema version (DataStore `schemaVersion`).
 * @property appVersion version name of the app that wrote the file.
 * @property exportedAt when the file was written.
 * @property includesSecrets true if the API key and header values are in the file, in plain text.
 * @property settings every setting; secrets are empty unless [includesSecrets].
 */
@Serializable
internal data class SettingsFileContent(
    val schemaVersion: Int = SettingsKeys.CURRENT_SCHEMA,
    val appVersion: String = "",
    @Serializable(with = InstantSerializer::class) val exportedAt: Instant? = null,
    val includesSecrets: Boolean = false,
    val settings: Settings = Settings(),
)

/** Settings to and from the export JSON (CON-8). Pure; file and permission handling is in the repository. */
internal object SettingsExporter {

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        // Unknown enum names in a hand-edited file fall back to the default.
        coerceInputValues = true
    }

    /** JSON text of [settings]; secrets are blanked unless [includeSecrets]. */
    fun toJson(settings: Settings, includeSecrets: Boolean, appVersion: String, exportedAt: Instant): String {
        val s = if (includeSecrets) settings else withoutSecrets(settings)
        val content = SettingsFileContent(SettingsKeys.CURRENT_SCHEMA, appVersion, exportedAt, includeSecrets, s)
        return json.encodeToString(SettingsFileContent.serializer(), content)
    }

    /**
     * Parses and validates export JSON with the same rules as `update` (strict: a bad URL or
     * header name fails). Secrets are empty unless the file includes them;
     * `server.isConfigured` is always false.
     */
    fun fromJson(text: String): Outcome<Settings> {
        val content = try {
            json.decodeFromString(SettingsFileContent.serializer(), text)
        } catch (e: Exception) {
            return Outcome.Err(Failure.BadResponse("not a PFrame settings file (${e.javaClass.simpleName})"))
        }
        if (content.schemaVersion > SettingsKeys.CURRENT_SCHEMA) {
            return Outcome.Err(Failure.BadResponse("settings file is from a newer app version"))
        }
        var s = content.settings
        if (!content.includesSecrets) s = withoutSecrets(s)
        s = s.copy(server = s.server.copy(isConfigured = false))
        return SettingsRules.validate(s)
    }

    /** [s] with an empty API key and empty header values (names kept). */
    fun withoutSecrets(s: Settings): Settings = s.copy(
        server = s.server.copy(apiKey = "", headers = s.server.headers.map { it.copy(value = "") }),
    )
}

/**
 * Makes sure the app may read and write shared storage before export or import (F01 section 5).
 */
interface StorageAccess {

    /** `Ok` when storage can be used; `Err(MissingPermission)` when the owner must grant it. */
    suspend fun ensure(): Outcome<Unit>
}

/**
 * [StorageAccess] that asks [rootShell] to grant the storage permissions when missing. Without
 * root it returns `Err(MissingPermission("storage", WRITE_EXTERNAL_STORAGE))` so the UI (F09)
 * can show the normal runtime permission prompt.
 */
class RootGrantStorageAccess(private val context: Context, private val rootShell: RootShell) : StorageAccess {

    /** Checks, grants with root if needed, checks again. */
    override suspend fun ensure(): Outcome<Unit> {
        if (granted()) return Outcome.Ok(Unit)
        val r = rootShell.run(RootCommand.GrantStorage)
        if (r is Outcome.Err) Log.w(TAG, "root storage grant failed: ${r.failure.javaClass.simpleName}")
        return if (granted()) {
            Outcome.Ok(Unit)
        } else {
            Outcome.Err(Failure.MissingPermission("storage", Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    private fun granted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    private companion object {
        const val TAG = "StorageAccess"
    }
}
