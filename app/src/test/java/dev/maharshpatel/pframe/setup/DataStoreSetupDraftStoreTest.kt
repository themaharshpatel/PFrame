package dev.maharshpatel.pframe.setup

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The resume draft survives a restart (a new DataStore on the same file) and can be cleared. */
class DataStoreSetupDraftStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun <T> withStore(block: suspend (SetupDraftStore) -> T): T {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { folder.root.resolve("setup_draft.preferences_pb") })
        return try {
            runBlocking { block(DataStoreSetupDraftStore(dataStore)) }
        } finally {
            // Wait until the DataStore is closed before the next one opens the same file.
            runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
        }
    }

    @Test
    fun roundTripAndClear() {
        val draft = SetupDraft("setup/headers", "photos.example.com", listOf("X-Gate"))
        withStore { store ->
            assertNull(store.read())
            store.write(draft)
        }
        assertEquals(draft, withStore { it.read() })
        withStore { it.clear() }
        assertNull(withStore { it.read() })
    }
}
