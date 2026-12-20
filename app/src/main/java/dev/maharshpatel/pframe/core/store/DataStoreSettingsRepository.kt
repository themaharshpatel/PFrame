package dev.maharshpatel.pframe.core.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.SecretStore
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.log.Redactor
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.Base64

/**
 * [SettingsRepository] on DataStore Preferences (F01 sections 2 and 4).
 *
 * Non-secret settings are one key per leaf field ([SettingsKeys]); the API key and header
 * values are one AES-GCM blob under `server.secrets`, encrypted with [secretStore]. If the blob
 * cannot be decrypted (key store reset), secrets are empty and `server.isConfigured` is false,
 * so the app goes to setup; one warning is logged, never the blob.
 *
 * @param dataStore the `settings` preferences file.
 * @param appScope app-lifetime scope; reading starts at once (eagerly).
 * @param secretStore encrypts and decrypts the secrets blob.
 * @param redactor gets the API key and header values after every emission.
 * @param storage storage permission check for export and import.
 * @param dispatchers DataStore and file I/O run on `io`.
 * @param appVersion written into export files.
 * @param now time source for `exportedAt`.
 */
class DataStoreSettingsRepository(
    private val dataStore: DataStore<Preferences>,
    appScope: CoroutineScope,
    private val secretStore: SecretStore,
    private val redactor: Redactor,
    private val storage: StorageAccess,
    private val dispatchers: DispatcherProvider,
    private val appVersion: String,
    private val now: () -> Instant = Instant::now,
) : SettingsRepository {

    private val state = MutableStateFlow(Settings())
    private val loaded = CompletableDeferred<Settings>()
    private val writeLock = Mutex()

    /** Last decrypted blob, so each emission does not decrypt again and a bad blob warns once. */
    private class SecretsCache(val blob: String?, val secrets: StoredSecrets, val unreadable: Boolean)

    @Volatile
    private var cache = SecretsCache(null, StoredSecrets(), unreadable = false)

    /** Current settings; defaults until the first read from disk. */
    override val settings: StateFlow<Settings> = state.asStateFlow()

    init {
        appScope.launch(dispatchers.io) {
            dataStore.data
                .catch { e ->
                    if (e is IOException) {
                        Log.e(TAG, "settings could not be read, using defaults", e)
                        emit(emptyPreferences())
                    } else {
                        throw e
                    }
                }
                .collect { publish(decode(it)) }
        }
    }

    /** Waits for the first read from disk. */
    override suspend fun firstLoaded(): Settings = loaded.await()

    /**
     * Runs [transform] on the stored settings, validates and clamps the result, and writes only
     * the changed keys in one `edit`. Secrets are encrypted again only when they changed.
     * Never throws; failures are logged.
     */
    override suspend fun update(transform: (Settings) -> Settings) {
        writeLock.withLock {
            try {
                val prefs = withContext(dispatchers.io) {
                    dataStore.edit { p ->
                        val old = decode(p)
                        val (next, reason) = SettingsRules.sanitizeUpdate(old, transform(old))
                        if (reason != null) Log.w(TAG, "update kept previous value: $reason")
                        SettingsCodec.applyDiff(p, SettingsCodec.encode(next))
                        val newSecrets = StoredSecrets.of(next.server)
                        val current = cache
                        if (newSecrets != StoredSecrets.of(old.server) ||
                            (current.unreadable && current.blob == p[SettingsKeys.SECRETS])
                        ) {
                            if (newSecrets.isEmpty) {
                                p.remove(SettingsKeys.SECRETS)
                            } else {
                                val blob = encryptSecrets(newSecrets)
                                p[SettingsKeys.SECRETS] = blob
                                cache = SecretsCache(blob, newSecrets, unreadable = false)
                            }
                        }
                    }
                }
                publish(decode(prefs))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "settings update failed", e)
            }
        }
    }

    /** Writes every setting to [file] as JSON (CON-8); secrets only if [includeSecrets]. */
    override suspend fun exportTo(file: File, includeSecrets: Boolean): Outcome<Unit> {
        firstLoaded()
        val current = state.value
        val access = storage.ensure()
        if (access is Outcome.Err) return access
        return withContext(dispatchers.io) {
            try {
                file.parentFile?.mkdirs()
                val text = SettingsExporter.toJson(current, includeSecrets, appVersion, now())
                val tmp = File(file.path + ".tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(file)) {
                    file.writeText(text)
                    tmp.delete()
                }
                Log.i(TAG, "settings exported (secrets included: $includeSecrets)")
                Outcome.Ok(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "settings export failed", e)
                Outcome.Err(Failure.Unknown(e))
            }
        }
    }

    /** Reads and validates [file] without applying it (F01 section 5). */
    override suspend fun importFrom(file: File): Outcome<Settings> {
        val access = storage.ensure()
        if (access is Outcome.Err) return access
        return withContext(dispatchers.io) {
            try {
                SettingsExporter.fromJson(file.readText()).also {
                    if (it is Outcome.Err) Log.w(TAG, "settings import refused: ${it.failure}")
                }
            } catch (_: FileNotFoundException) {
                Outcome.Err(Failure.NotFound)
            } catch (e: Exception) {
                Log.e(TAG, "settings import failed", e)
                Outcome.Err(Failure.Unknown(e))
            }
        }
    }

    /**
     * Writes every setting as JSON to [out] (a document picked with the system file picker on
     * Android 11+); no storage permission is needed. The caller closes [out].
     */
    override suspend fun exportTo(out: OutputStream, includeSecrets: Boolean): Outcome<Unit> {
        firstLoaded()
        val current = state.value
        return withContext(dispatchers.io) {
            try {
                out.write(SettingsExporter.toJson(current, includeSecrets, appVersion, now()).toByteArray(Charsets.UTF_8))
                out.flush()
                Log.i(TAG, "settings exported to a document (secrets included: $includeSecrets)")
                Outcome.Ok(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "settings export failed", e)
                Outcome.Err(Failure.Unknown(e))
            }
        }
    }

    /** Reads and validates settings from [input] without applying them. The caller closes [input]. */
    override suspend fun importFrom(input: InputStream): Outcome<Settings> = withContext(dispatchers.io) {
        try {
            val text = input.readBytes().toString(Charsets.UTF_8)
            SettingsExporter.fromJson(text).also {
                if (it is Outcome.Err) Log.w(TAG, "settings import refused: ${it.failure}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "settings import failed", e)
            Outcome.Err(Failure.Unknown(e))
        }
    }

    private fun publish(s: Settings) {
        redactor.setSecrets(listOf(s.server.apiKey) + s.server.headers.map { it.value })
        state.value = s
        loaded.complete(s)
    }

    private fun decode(prefs: Preferences): Settings {
        val secrets = secretsOf(prefs[SettingsKeys.SECRETS])
        val s = SettingsCodec.decode(prefs, secrets.secrets)
        return if (secrets.unreadable) s.copy(server = s.server.copy(isConfigured = false)) else s
    }

    private fun secretsOf(blob: String?): SecretsCache {
        val current = cache
        if (blob == current.blob) return current
        val next = if (blob == null) {
            SecretsCache(null, StoredSecrets(), unreadable = false)
        } else {
            when (val r = decryptSecrets(blob)) {
                is Outcome.Ok -> SecretsCache(blob, r.value, unreadable = false)
                is Outcome.Err -> {
                    Log.w(TAG, "stored secrets cannot be decrypted; setup must ask for them again")
                    SecretsCache(blob, StoredSecrets(), unreadable = true)
                }
            }
        }
        cache = next
        return next
    }

    private fun encryptSecrets(secrets: StoredSecrets): String {
        val plain = SettingsCodec.json.encodeToString(StoredSecrets.serializer(), secrets).toByteArray(Charsets.UTF_8)
        return Base64.getEncoder().encodeToString(secretStore.encrypt(plain))
    }

    private fun decryptSecrets(blob: String): Outcome<StoredSecrets> {
        val bytes = try {
            Base64.getDecoder().decode(blob)
        } catch (_: IllegalArgumentException) {
            return Outcome.Err(Failure.BadResponse("secrets blob is not Base64"))
        }
        return when (val r = secretStore.decrypt(bytes)) {
            is Outcome.Err -> r
            is Outcome.Ok -> try {
                Outcome.Ok(SettingsCodec.json.decodeFromString(StoredSecrets.serializer(), r.value.toString(Charsets.UTF_8)))
            } catch (_: Exception) {
                Outcome.Err(Failure.BadResponse("secrets are not readable"))
            }
        }
    }

    private companion object {
        const val TAG = "Settings"
    }
}
