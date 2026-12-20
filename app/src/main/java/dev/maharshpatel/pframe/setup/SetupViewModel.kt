package dev.maharshpatel.pframe.setup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.store.SettingsDocuments
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

/** State of Test connection (section 3). */
sealed interface TestState {
    /** Not run for the current values. */
    data object Idle : TestState

    /** Running. */
    data object Running : TestState

    /**
     * Passed; the values were saved.
     *
     * @property info what the server reported.
     */
    data class Passed(val info: ServerInfo) : TestState

    /**
     * Failed; nothing was saved.
     *
     * @property failure why.
     */
    data class Failed(val failure: Failure) : TestState
}

/**
 * Everything the setup screen shows.
 *
 * @property loading true until the saved settings and the resume draft were read.
 * @property step current step.
 * @property url server URL as typed.
 * @property headers header editor rows.
 * @property apiKey API key as typed (secret).
 * @property photos photo-source draft (step 5), saved at finish.
 * @property test Test connection state for the current values.
 * @property reconfigure true when setup was opened with a configured server ("Run setup again").
 * @property pendingImport imported settings waiting for the owner's confirmation.
 * @property message one-line message under the import button (import result or error).
 * @property askStoragePermission the UI should ask for storage permission, then call
 *   [SetupViewModel.onStoragePermissionResult].
 * @property pickDocument the UI should open the system "open document" picker (Android 11+),
 *   call [SetupViewModel.onDocumentPickerOpened], then [SetupViewModel.onDocumentPicked].
 * @property placeName name of the saved weather place, if any.
 * @property finishing finish is saving.
 * @property done setup finished or was cancelled; the screen opens the slideshow.
 */
data class SetupUiState(
    val loading: Boolean = true,
    val step: SetupStep = SetupStep.Welcome,
    val url: String = "",
    val headers: List<HeaderRow> = emptyList(),
    val apiKey: String = "",
    val photos: Settings.Photos = Settings.Photos(),
    val test: TestState = TestState.Idle,
    val reconfigure: Boolean = false,
    val pendingImport: Settings? = null,
    val message: UiText? = null,
    val askStoragePermission: Boolean = false,
    val pickDocument: Boolean = false,
    val placeName: String? = null,
    val finishing: Boolean = false,
    val done: Boolean = false,
) {
    /** Result of checking [url]. */
    val urlCheck: UrlCheck get() = SetupRules.checkUrl(url)

    /** Problems of each row of [headers], same order. */
    val rowProblems: List<RowProblems> get() = headers.map { SetupRules.checkRow(it.name, it.value) }

    /** True when every input of Test connection is valid and no test is running. */
    val canTest: Boolean
        get() = urlCheck is UrlCheck.Valid && SetupRules.validHeaders(headers) != null &&
            apiKey.isNotBlank() && test !is TestState.Running

    /** Whether Next is enabled on [step] (section 1 table). */
    val canGoNext: Boolean
        get() = !loading && !finishing && when (step) {
            SetupStep.Welcome -> true
            SetupStep.Server -> urlCheck is UrlCheck.Valid
            SetupStep.Headers -> rowProblems.none { it.blocks }
            SetupStep.Key -> test is TestState.Passed
            SetupStep.Photos -> true
            SetupStep.Location -> true
        }

    /** Masks the API key and header values. */
    override fun toString(): String = "SetupUiState(step=$step, url=$url, headers=$headers, test=$test)"
}

/**
 * First-run setup (F08). Keeps the drafts (section 4): step, URL, header names and the photo
 * draft in [handle] and in the [draftStore]; the API key and header values only in memory until
 * Test connection passes, which saves them through `SettingsRepository.update` (F01 encrypts
 * them with the `SecretStore`) together with `isConfigured = true`.
 *
 * @param settingsRepository settings (F01).
 * @param immich Immich client (F02), for Test connection.
 * @param photoPool pool (F03), rebuilt at finish; read only then, so opening setup does not
 *   start the pool.
 * @param draftStore resume draft on disk.
 * @param handle saved state of this ViewModel.
 * @param appScope app-lifetime scope; the pool build outlives this screen.
 * @param importFile the settings file "Import settings" reads (Android 10).
 * @param documents import through the system file picker on Android 11+.
 */
class SetupViewModel(
    private val settingsRepository: SettingsRepository,
    private val immich: ImmichRepository,
    private val photoPool: () -> PhotoPool,
    private val draftStore: SetupDraftStore,
    private val handle: SavedStateHandle,
    private val appScope: CoroutineScope,
    private val importFile: () -> File,
    private val documents: SettingsDocuments,
) : ViewModel() {

    private val mutableState = MutableStateFlow(SetupUiState())

    /** Current state. */
    val state: StateFlow<SetupUiState> = mutableState.asStateFlow()

    private var nextRowId = 0L
    private var testJob: Job? = null
    private var draftWriter: Job? = null
    private var permissionAsked = false
    private var awaitingDocument = false

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val saved = settingsRepository.firstLoaded()
        val handleStep = SetupStep.fromRoute(handle[KEY_STEP])
        val draft = if (handleStep != null) {
            SetupDraft(handleStep.route, handle[KEY_URL] ?: "", handle.get<ArrayList<String>>(KEY_NAMES).orEmpty())
        } else {
            draftStore.read()
        }
        val savedHeaders = saved.server.headers
        val rows = draft?.headerNames?.map { name ->
            row(name, savedHeaders.firstOrNull { it.name == name.trim() }?.value.orEmpty())
        } ?: savedHeaders.map { row(it.name, it.value) }
        val photos = handle.get<String>(KEY_PHOTOS)?.let(::decodePhotos) ?: saved.photos
        mutableState.update {
            it.copy(
                loading = false,
                step = SetupStep.fromRoute(draft?.step) ?: SetupStep.Welcome,
                url = draft?.url ?: saved.server.url,
                headers = rows,
                apiKey = saved.server.apiKey,
                photos = photos,
                reconfigure = saved.server.isConfigured,
                placeName = saved.weather.place?.name,
            )
        }
        Log.i(TAG, "setup opened at ${mutableState.value.step.route}, configured=${saved.server.isConfigured}")
        saveToHandle()
        startDraftWriter()
    }

    /** Writes the draft to disk whenever step, URL or header names change, latest first. */
    private fun startDraftWriter() {
        draftWriter = viewModelScope.launch {
            mutableState
                .map(::draftOf)
                .distinctUntilChanged()
                .collectLatest { draftStore.write(it) }
        }
    }

    private fun draftOf(s: SetupUiState) = SetupDraft(s.step.route, s.url, s.headers.map { it.name })

    private fun saveToHandle() {
        val s = mutableState.value
        handle[KEY_STEP] = s.step.route
        handle[KEY_URL] = s.url
        handle[KEY_NAMES] = ArrayList(s.headers.map { it.name })
        handle[KEY_PHOTOS] = json.encodeToString(Settings.Photos.serializer(), s.photos)
    }

    private inline fun edit(transform: (SetupUiState) -> SetupUiState) {
        mutableState.update(transform)
        saveToHandle()
    }

    private fun row(name: String, value: String) = HeaderRow(nextRowId++, name, value)

    // ---- Steps ----

    /** Next: goes to the next step if allowed; on the last step finishes. */
    fun next() {
        val s = mutableState.value
        if (!s.canGoNext) return
        val next = s.step.next
        if (next == null) finish() else edit { it.copy(step = next, message = null) }
    }

    /** Back: goes to the previous step; does nothing on the first. */
    fun back() {
        val previous = mutableState.value.step.previous ?: return
        edit { it.copy(step = previous, message = null) }
    }

    // ---- Server ----

    /** The URL field changed. */
    fun onUrlChange(text: String) {
        if (text == mutableState.value.url) return
        resetTest()
        edit { it.copy(url = text) }
    }

    // ---- Headers ----

    /** Adds an empty row and returns its id (the UI focuses its name). */
    fun addHeader(): Long {
        val new = row("", "")
        resetTest()
        edit { it.copy(headers = it.headers + new) }
        return new.id
    }

    /** Name of row [id] changed. */
    fun onHeaderName(id: Long, name: String) = editRow(id) { it.copy(name = name) }

    /** Value of row [id] changed. */
    fun onHeaderValue(id: Long, value: String) = editRow(id) { it.copy(value = value) }

    /** Deletes row [id]. */
    fun removeHeader(id: Long) {
        resetTest()
        edit { s -> s.copy(headers = s.headers.filterNot { it.id == id }) }
    }

    private fun editRow(id: Long, transform: (HeaderRow) -> HeaderRow) {
        resetTest()
        edit { s -> s.copy(headers = s.headers.map { if (it.id == id) transform(it) else it }) }
    }

    // ---- Key and Test connection ----

    /** The API key field changed. */
    fun onApiKeyChange(key: String) {
        if (key == mutableState.value.apiKey) return
        resetTest()
        mutableState.update { it.copy(apiKey = key) }
    }

    private fun resetTest() {
        testJob?.cancel()
        testJob = null
        mutableState.update { if (it.test is TestState.Idle) it else it.copy(test = TestState.Idle) }
    }

    /**
     * Runs Test connection with the unsaved values (section 3). On success saves URL, headers,
     * key and `isConfigured = true`; on failure saves nothing.
     */
    fun testConnection() {
        val s = mutableState.value
        if (!s.canTest) return
        val url = (s.urlCheck as UrlCheck.Valid).url
        val headers: List<HeaderPair> = SetupRules.validHeaders(s.headers) ?: return
        val key = s.apiKey.trim()
        mutableState.update { it.copy(test = TestState.Running) }
        testJob = viewModelScope.launch {
            when (val result = immich.testConnection(url, headers, key)) {
                is Outcome.Ok -> {
                    settingsRepository.update {
                        it.copy(server = Settings.Server(url = url, headers = headers, apiKey = key, isConfigured = true))
                    }
                    Log.i(TAG, "test connection passed; server settings saved")
                    mutableState.update { it.copy(test = TestState.Passed(result.value), reconfigure = true) }
                }
                is Outcome.Err -> {
                    Log.i(TAG, "test connection failed: ${result.failure.javaClass.simpleName}")
                    mutableState.update { it.copy(test = TestState.Failed(result.failure)) }
                }
            }
        }
    }

    // ---- Photos and location ----

    /** The photo-source draft changed (F10 `SourcesPanel`). */
    fun onPhotosChange(photos: Settings.Photos) = edit { it.copy(photos = photos) }

    /** F07's picker saved a place. */
    fun onPlaceSaved(place: Place) = mutableState.update { it.copy(placeName = place.name) }

    // ---- Import ----

    /**
     * "Import settings": reads the settings file (Android 10) or asks the screen for the system
     * file picker (Android 11+), then asks for confirmation.
     */
    fun importSettings() {
        if (documents.usePicker) {
            mutableState.update { it.copy(pickDocument = true, message = null) }
            return
        }
        viewModelScope.launch {
            val file = importFile()
            when (val r = settingsRepository.importFrom(file)) {
                is Outcome.Ok -> mutableState.update { it.copy(pendingImport = r.value, message = null) }
                is Outcome.Err -> {
                    val f = r.failure
                    if (f is Failure.MissingPermission && f.endpoint == STORAGE && !permissionAsked) {
                        mutableState.update { it.copy(askStoragePermission = true, message = null) }
                    } else {
                        mutableState.update { it.copy(message = importError(f, file.path)) }
                    }
                }
            }
        }
    }

    /** The screen opened the picker asked for by [SetupUiState.pickDocument]. */
    fun onDocumentPickerOpened() {
        awaitingDocument = true
        mutableState.update { it.copy(pickDocument = false) }
    }

    /** The picker's result: the document [uri], or null when the owner cancelled. */
    fun onDocumentPicked(uri: String?) {
        if (!awaitingDocument) return
        awaitingDocument = false
        if (uri == null) return
        viewModelScope.launch {
            when (val r = documents.importFrom(uri)) {
                is Outcome.Ok -> mutableState.update { it.copy(pendingImport = r.value, message = null) }
                is Outcome.Err -> mutableState.update { it.copy(message = importError(r.failure, null)) }
            }
        }
    }

    private fun importError(f: Failure, path: String?): UiText = when {
        f is Failure.NotFound && path != null -> UiText(R.string.setup_import_not_found, listOf(path))
        f is Failure.MissingPermission && f.endpoint == STORAGE -> UiText(R.string.setup_import_no_permission)
        f is Failure.BadResponse -> UiText(R.string.setup_import_bad_file, listOf(f.detail))
        else -> SetupRules.failureText(f)
    }

    /** Result of the storage permission request; retries the import once if granted. */
    fun onStoragePermissionResult(granted: Boolean) {
        permissionAsked = true
        mutableState.update { it.copy(askStoragePermission = false) }
        if (granted) {
            importSettings()
        } else {
            mutableState.update { it.copy(message = UiText(R.string.setup_import_no_permission)) }
        }
    }

    /**
     * Applies the confirmed import: every group except the server is saved at once; the server
     * values go into the drafts, so they become active only when Test connection passes.
     */
    fun confirmImport() {
        val imported = mutableState.value.pendingImport ?: return
        resetTest()
        edit { s ->
            s.copy(
                pendingImport = null,
                url = imported.server.url,
                headers = imported.server.headers.map { row(it.name, it.value) },
                apiKey = imported.server.apiKey.ifEmpty { s.apiKey },
                photos = imported.photos,
                placeName = imported.weather.place?.name,
                message = UiText(R.string.setup_import_done),
            )
        }
        viewModelScope.launch { settingsRepository.update { imported.copy(server = it.server) } }
    }

    /** Closes the import confirmation without applying. */
    fun dismissImport() = mutableState.update { it.copy(pendingImport = null) }

    // ---- Finish ----

    /**
     * Finish (section 1): saves the photo sources and `isConfigured`, starts the pool build,
     * removes the draft and marks the state [SetupUiState.done]. Without a passed test (for
     * example resumed after the process died) and no configured server, goes to the key step.
     */
    fun finish() {
        val s = mutableState.value
        if (s.finishing || s.done) return
        if (s.test !is TestState.Passed && !settingsRepository.settings.value.server.isConfigured) {
            edit { it.copy(step = SetupStep.Key) }
            return
        }
        mutableState.update { it.copy(finishing = true) }
        viewModelScope.launch {
            draftWriter?.cancelAndJoin()
            settingsRepository.update { it.copy(server = it.server.copy(isConfigured = true), photos = s.photos) }
            draftStore.clear()
            clearHandle()
            appScope.launch { photoPool().rebuild(REBUILD_REASON) }
            Log.i(TAG, "setup finished")
            mutableState.update { it.copy(finishing = false, done = true) }
        }
    }

    /** Cancel of a re-run setup: drops the draft and leaves; the saved settings stay. */
    fun cancel() {
        if (!mutableState.value.reconfigure) return
        viewModelScope.launch {
            draftWriter?.cancelAndJoin()
            draftStore.clear()
            clearHandle()
            mutableState.update { it.copy(done = true) }
        }
    }

    private fun clearHandle() {
        listOf(KEY_STEP, KEY_URL, KEY_NAMES, KEY_PHOTOS).forEach { handle.remove<Any>(it) }
    }

    private fun decodePhotos(text: String): Settings.Photos? =
        runCatching { json.decodeFromString(Settings.Photos.serializer(), text) }.getOrNull()

    /** Companion with keys and constants. */
    companion object {
        private const val TAG = "Setup"
        private const val KEY_STEP = "setup.step"
        private const val KEY_URL = "setup.url"
        private const val KEY_NAMES = "setup.headerNames"
        private const val KEY_PHOTOS = "setup.photos"
        private const val STORAGE = "storage"

        /** Reason passed to `PhotoPool.rebuild` at finish. */
        const val REBUILD_REASON = "setup finished"

        private val json = Json { ignoreUnknownKeys = true }
    }
}
