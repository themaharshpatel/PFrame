package dev.maharshpatel.pframe.settings

import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Export and import on Android 11+ (phones and tablets, 2026-12-20): the ViewModel asks for
 * the system file picker, tells the watchdog before it opens, and writes or reads the picked
 * document; Android 10 keeps the fixed file.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDocumentFlowTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.fixture(usePicker: Boolean) =
        SettingsFixture(CONFIGURED, dispatcher, this, tmp.root.resolve("pframe-settings.json"), usePicker).also { advanceUntilIdle() }

    @Test
    fun exportOnAndroid11UsesThePickedDocument() = runTest(dispatcher) {
        val f = fixture(usePicker = true)
        f.vm.showExportDialog(true)
        f.vm.export(includeSecrets = false)
        assertFalse(f.vm.uiState.value.exportDialog)
        assertEquals(DocumentRequest(FileAction.Export(false)), f.vm.uiState.value.documentRequest)

        f.vm.onDocumentPickerOpened()
        assertNull(f.vm.uiState.value.documentRequest)
        assertEquals(listOf("exitOnPurpose"), f.log.calls)

        f.vm.onDocumentPicked("content://documents.test/a.json")
        advanceUntilIdle()
        assertEquals(SystemMessage.ExportedDocument, f.vm.uiState.value.message)
        val text = f.documents.files.getValue("content://documents.test/a.json").decodeToString()
        assertTrue(text.contains("https://immich.test"))
        assertFalse(text.contains("test-key"))
        assertFalse("the fixed file is not used", tmp.root.resolve("pframe-settings.json").exists())
    }

    @Test
    fun importOnAndroid11ReadsThePickedDocumentAndAsks() = runTest(dispatcher) {
        val f = fixture(usePicker = true)
        f.documents.exportTo("content://documents.test/b.json", includeSecrets = true)
        f.vm.import()
        assertEquals(DocumentRequest(FileAction.Import), f.vm.uiState.value.documentRequest)
        f.vm.onDocumentPickerOpened()
        f.vm.onDocumentPicked("content://documents.test/b.json")
        advanceUntilIdle()
        val pending: Settings? = f.vm.uiState.value.pendingImport
        assertEquals("https://immich.test", pending?.server?.url)
        assertEquals("test-key", pending?.server?.apiKey)
    }

    @Test
    fun cancelledOrFailedPickerChangesNothingOrSaysWhy() = runTest(dispatcher) {
        val f = fixture(usePicker = true)
        f.vm.import()
        f.vm.onDocumentPickerOpened()
        f.vm.onDocumentPicked(null)
        advanceUntilIdle()
        assertNull(f.vm.uiState.value.pendingImport)
        assertNull(f.vm.uiState.value.message)

        f.vm.import()
        f.vm.onDocumentPickerOpened()
        f.vm.onDocumentPicked("content://documents.test/missing.json")
        advanceUntilIdle()
        assertEquals(SystemMessage.FileFailed(Failure.NotFound, ""), f.vm.uiState.value.message)

        // A result with no picker open (e.g. delivered twice) is ignored.
        f.vm.onDocumentPicked("content://documents.test/missing.json")
        advanceUntilIdle()
    }

    @Test
    fun android10KeepsTheFixedFile() = runTest(dispatcher) {
        val f = fixture(usePicker = false)
        f.vm.export(includeSecrets = false)
        advanceUntilIdle()
        assertNull(f.vm.uiState.value.documentRequest)
        val file = tmp.root.resolve("pframe-settings.json")
        assertEquals(SystemMessage.Exported(file.path), f.vm.uiState.value.message)
        assertTrue(file.exists())
        assertTrue(f.log.calls.isEmpty())
    }
}
