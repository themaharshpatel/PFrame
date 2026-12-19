package dev.maharshpatel.pframe.core.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import dev.maharshpatel.pframe.core.contracts.SecretStore
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.log.Redactor
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import java.io.File
import java.time.Instant
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** Plain in-memory AES-256 key (Robolectric and the JVM have no AndroidKeyStore). */
class PlainKeyProvider(var key: SecretKey? = newKey()) : CipherProvider {
    override fun getOrCreateKey(): SecretKey = key ?: newKey().also { key = it }
    override fun existingKey(): SecretKey? = key

    companion object {
        fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }
}

/** Counts encrypt calls. */
class CountingSecretStore(private val inner: SecretStore) : SecretStore {
    var encrypts = 0
    override fun encrypt(plain: ByteArray): ByteArray {
        encrypts++
        return inner.encrypt(plain)
    }
    override fun decrypt(blob: ByteArray): Outcome<ByteArray> = inner.decrypt(blob)
}

/** Storage access with a switch. */
class FakeStorageAccess(var granted: Boolean = true) : StorageAccess {
    override suspend fun ensure(): Outcome<Unit> =
        if (granted) Outcome.Ok(Unit) else Outcome.Err(Failure.MissingPermission("storage", "WRITE_EXTERNAL_STORAGE"))
}

/**
 * One repository on a DataStore file in [dir]. [close] stops it so a new one can open the
 * same file (DataStore allows one active instance per file).
 */
class RepoHarness(
    val dir: File,
    val keys: PlainKeyProvider = PlainKeyProvider(),
    val redactor: Redactor = Redactor(),
    val storage: FakeStorageAccess = FakeStorageAccess(),
) {
    val file = File(dir, "settings.preferences_pb")
    private val job = Job()
    val scope = CoroutineScope(Dispatchers.IO + job)
    val secretStore = CountingSecretStore(AesGcmSecretStore(keys))
    val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { file }
    val repo = DataStoreSettingsRepository(
        dataStore = dataStore,
        appScope = scope,
        secretStore = secretStore,
        redactor = redactor,
        storage = storage,
        dispatchers = FakeDispatcherProvider(Dispatchers.IO),
        appVersion = "0.1.0-test",
        now = { Instant.parse("2026-12-20T10:00:00Z") },
    )

    suspend fun close() = job.cancelAndJoin()
}
