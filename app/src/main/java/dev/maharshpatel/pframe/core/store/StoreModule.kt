package dev.maharshpatel.pframe.core.store

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.maharshpatel.pframe.BuildConfig
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.SecretStore
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.log.Redactor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

/**
 * Factory of F01's objects (settings and secret storage). Called only by `AppContainer`.
 */
object StoreModule {

    /** DataStore file name: `files/datastore/settings.preferences_pb`. */
    private const val DATASTORE_NAME = "settings"

    /**
     * Creates the Keystore-backed [SecretStore] (F01 section 3).
     *
     * @param context application context.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createSecretStore(context: Context): SecretStore = AesGcmSecretStore(KeystoreCipherProvider())

    /**
     * Creates the DataStore-backed [SettingsRepository] (F01 sections 2 and 4).
     *
     * @param context application context.
     * @param appScope app-lifetime scope for the eager `settings` flow.
     * @param secretStore encrypts the API key and header values.
     * @param redactor logger redactor to push secrets into after each change.
     * @param rootShell used to grant storage permission for export and import.
     * @param dispatchers dispatchers; DataStore I/O uses `io`.
     */
    fun createSettingsRepository(
        context: Context,
        appScope: CoroutineScope,
        secretStore: SecretStore,
        redactor: Redactor,
        rootShell: RootShell,
        dispatchers: DispatcherProvider,
    ): SettingsRepository {
        val dataStore = PreferenceDataStoreFactory.create(
            corruptionHandler = ReplaceFileCorruptionHandler { e ->
                Log.e("Settings", "settings file corrupt, starting from defaults", e)
                emptyPreferences()
            },
            scope = CoroutineScope(dispatchers.io + SupervisorJob()),
            produceFile = { context.preferencesDataStoreFile(DATASTORE_NAME) },
        )
        return DataStoreSettingsRepository(
            dataStore = dataStore,
            appScope = appScope,
            secretStore = secretStore,
            redactor = redactor,
            storage = RootGrantStorageAccess(context, rootShell),
            dispatchers = dispatchers,
            appVersion = BuildConfig.VERSION_NAME,
        )
    }

    /**
     * Creates the [SettingsDocuments] used by settings and setup for export and import through
     * the system file picker on Android 11+ (phones and tablets, 2026-12-20).
     *
     * @param context application context.
     * @param repository the settings repository.
     * @param dispatchers stream I/O runs on `io`.
     */
    fun createSettingsDocuments(
        context: Context,
        repository: SettingsRepository,
        dispatchers: DispatcherProvider,
    ): SettingsDocuments = AndroidSettingsDocuments(context.applicationContext, repository, dispatchers)
}
