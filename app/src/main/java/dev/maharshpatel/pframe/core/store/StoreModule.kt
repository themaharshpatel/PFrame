package dev.maharshpatel.pframe.core.store

import android.content.Context
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.SecretStore
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSecretStore
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.log.Redactor
import kotlinx.coroutines.CoroutineScope

/**
 * Factory of F01's objects (settings and secret storage). Called only by `AppContainer`.
 * F00 stub: returns fakes. F01 replaces the function bodies (not the signatures).
 */
object StoreModule {

    /**
     * Creates the Keystore-backed [SecretStore] (F01 section 3).
     *
     * @param context application context.
     */
    fun createSecretStore(context: Context): SecretStore = FakeSecretStore()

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
    @Suppress("UNUSED_PARAMETER")
    fun createSettingsRepository(
        context: Context,
        appScope: CoroutineScope,
        secretStore: SecretStore,
        redactor: Redactor,
        rootShell: RootShell,
        dispatchers: DispatcherProvider,
    ): SettingsRepository = FakeSettingsRepository()
}
