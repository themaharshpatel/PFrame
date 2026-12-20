package dev.maharshpatel.pframe.setup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.maharshpatel.pframe.core.log.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What setup keeps on disk so it can be left and resumed (F08 section 4): the step, the URL and
 * the header names. Never the API key or header values.
 *
 * @property step route of the step the owner was on ([SetupStep.route]).
 * @property url server URL as typed.
 * @property headerNames header names as typed, in order.
 */
@Serializable
data class SetupDraft(val step: String, val url: String, val headerNames: List<String>)

/** Persists the [SetupDraft]. Errors are logged and swallowed; a lost draft only means less resume. */
interface SetupDraftStore {

    /** The saved draft, or null if none or unreadable. */
    suspend fun read(): SetupDraft?

    /** Replaces the saved draft. */
    suspend fun write(draft: SetupDraft)

    /** Removes the draft (setup finished). */
    suspend fun clear()
}

/**
 * [SetupDraftStore] in F08's own DataStore file `setup_draft.preferences_pb`, as JSON under
 * `setup.draftJson`. Kept apart from the settings so an unfinished re-run of setup never changes
 * the active configuration.
 *
 * @param dataStore F08's preferences DataStore.
 */
class DataStoreSetupDraftStore(private val dataStore: DataStore<Preferences>) : SetupDraftStore {

    override suspend fun read(): SetupDraft? = guard(null) {
        dataStore.data.first()[KEY]?.let { json.decodeFromString(SetupDraft.serializer(), it) }
    }

    override suspend fun write(draft: SetupDraft) = guard(Unit) {
        val text = json.encodeToString(SetupDraft.serializer(), draft)
        dataStore.edit { it[KEY] = text }
        Unit
    }

    override suspend fun clear() = guard(Unit) {
        dataStore.edit { it.remove(KEY) }
        Unit
    }

    private inline fun <T> guard(fallback: T, block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Setup draft store failed", e)
        fallback
    }

    /** Companion with the shared instance. */
    companion object {
        private const val TAG = "Setup"
        private val KEY = stringPreferencesKey("setup.draftJson")
        private val json = Json { ignoreUnknownKeys = true }

        /** The one store of the app (DataStore allows one instance per file). */
        fun of(context: Context): SetupDraftStore = DataStoreSetupDraftStore(context.applicationContext.setupDataStore)
    }
}

private val Context.setupDataStore: DataStore<Preferences> by preferencesDataStore(name = "setup_draft")
