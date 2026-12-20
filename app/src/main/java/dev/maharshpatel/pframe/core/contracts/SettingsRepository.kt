package dev.maharshpatel.pframe.core.contracts

import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.Failure
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Stores and publishes [Settings] (implemented by F01 in `core.store`).
 */
interface SettingsRepository {

    /**
     * Current settings. Starts with defaults and switches to the stored value once read from
     * disk; use [firstLoaded] to wait for that.
     */
    val settings: StateFlow<Settings>

    /**
     * Suspends until the stored settings were read from disk once, then returns them.
     * `MainActivity` shows a black screen until this returns, then picks its start route.
     */
    suspend fun firstLoaded(): Settings

    /**
     * Applies [transform] to the current settings and stores the result. Validates and clamps
     * values (F01 section 4); writes are serialized.
     */
    suspend fun update(transform: (Settings) -> Settings)

    /**
     * Writes all settings to [file] as JSON (CON-8).
     *
     * @param includeSecrets also write the API key and header values in plain text.
     */
    suspend fun exportTo(file: File, includeSecrets: Boolean = false): Outcome<Unit>

    /**
     * Reads and validates settings from [file] without applying them; the caller shows a
     * summary and applies the result with [update] after the owner confirms. Missing secrets
     * are empty and `server.isConfigured` is false in the result.
     */
    suspend fun importFrom(file: File): Outcome<Settings>

    /**
     * Writes all settings as JSON to [out], for a document the owner picked with the system
     * file picker (Android 11+, phones and tablets 2026-12-20). Needs no storage permission.
     * The caller opens and closes [out]; this only writes and flushes it.
     *
     * @param includeSecrets also write the API key and header values in plain text.
     */
    suspend fun exportTo(out: OutputStream, includeSecrets: Boolean = false): Outcome<Unit> =
        Outcome.Err(Failure.Unknown(UnsupportedOperationException("stream export")))

    /**
     * Reads and validates settings from [input] like [importFrom] with a file. The caller
     * opens and closes [input].
     */
    suspend fun importFrom(input: InputStream): Outcome<Settings> =
        Outcome.Err(Failure.Unknown(UnsupportedOperationException("stream import")))
}

/**
 * Encrypts small secrets with an Android Keystore key (implemented by F01).
 */
interface SecretStore {

    /** Encrypts [plain]; returns `iv + ciphertext`. */
    fun encrypt(plain: ByteArray): ByteArray

    /** Decrypts a blob made by [encrypt]; `Err` if the key is gone or the blob is bad. */
    fun decrypt(blob: ByteArray): Outcome<ByteArray>
}
