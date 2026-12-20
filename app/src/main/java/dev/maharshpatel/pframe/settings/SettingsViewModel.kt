package dev.maharshpatel.pframe.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.maharshpatel.pframe.core.contracts.AppWatchdog
import dev.maharshpatel.pframe.core.contracts.DeviceMode
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.FrameMode
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PoolState
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.SemVer
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.store.SettingsDocuments
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** State of a Test connection run (F08 section 3 lines). */
sealed interface TestState {
    /** Not run. */
    data object Idle : TestState

    /** Running. */
    data object Running : TestState

    /**
     * Finished with [result].
     *
     * @property invalidInput the draft failed local validation; Immich was not called.
     */
    data class Done(val result: Outcome<ServerInfo>, val invalidInput: Boolean = false) : TestState
}

/** The dialog shown when leaving settings with Server changes (F09 section 2). */
sealed interface LeaveState {
    /** No dialog. */
    data object None : LeaveState

    /** Test connection is running with the draft server. */
    data object Testing : LeaveState

    /** Test connection (or validation) failed with [failure]; offer Fix or Discard. */
    data class Failed(val failure: Failure, val test: TestState.Done) : LeaveState
}

/** A file action waiting for the storage permission prompt. */
sealed interface FileAction {
    /** Export, with or without secrets. */
    data class Export(val includeSecrets: Boolean) : FileAction

    /** Import. */
    data object Import : FileAction
}

/**
 * A system file picker the screen should open (Android 11+, [SettingsDocuments.usePicker]):
 * "create document" for [FileAction.Export], "open document" for [FileAction.Import].
 */
data class DocumentRequest(val action: FileAction)

/** One-line result messages of the System group's actions. */
sealed interface SystemMessage {
    /** Settings written to [path]. */
    data class Exported(val path: String) : SystemMessage

    /** Settings written to the document the owner picked (Android 11+). */
    data object ExportedDocument : SystemMessage

    /** Imported settings applied. */
    data object Imported : SystemMessage

    /** Export or import failed with [failure]; [path] is empty for a picked document. */
    data class FileFailed(val failure: Failure, val path: String) : SystemMessage

    /** The storage permission was refused. */
    data object StorageDenied : SystemMessage

    /** "Use as Home" failed; [chooserOpened] when Android's chooser was opened instead. */
    data class HomeFailed(val failure: Failure, val chooserOpened: Boolean) : SystemMessage

    /** Exit while PFrame is Home: Android Settings was opened instead. */
    data object ExitWhileHome : SystemMessage

    /** Image cache cleared. */
    data object CacheCleared : SystemMessage
}

/** Navigation requested by the ViewModel. */
enum class SettingsEvent {
    /** Leave settings (back to the slideshow). */
    Leave,

    /** Open first-run setup ("Run setup again"). */
    ToSetup,
}

/**
 * Everything the settings screen shows.
 *
 * @property group group shown in the right pane.
 * @property groupOpen below Medium width (one column): [group]'s page is open, not the list.
 * @property draft the settings being edited (F09 section 2).
 * @property saved the stored settings, for values other screens change (place, Home app).
 * @property test Test connection lines of the Server group.
 * @property leave leave dialog state.
 * @property serverVersion Immich version from the last successful test in this session.
 * @property homeBusy `HomeRole.enable` or `disable` is running.
 * @property isHome PFrame is the Home app (refreshed on resume).
 * @property homeLabel label of the current Home app, if not PFrame.
 * @property rootStatus root status line.
 * @property rootProbing the Grant button's probe is running.
 * @property canDrawOverlays autostart readiness.
 * @property cacheBytes current image cache use, null until read.
 * @property message last action result line.
 * @property exportDialog the export dialog ("include secrets") is open.
 * @property pendingImport imported settings waiting for the owner's confirmation.
 * @property storagePrompt a file action waiting for the storage permission prompt.
 * @property pool photo pool state line.
 * @property frameModeActive `DeviceMode.frameModeActive`: kiosk rows are shown.
 * @property exactAlarmsAllowed `DeviceMode.exactAlarmsAllowed`, for the Exact timing row.
 * @property documentRequest a system file picker to open now (Android 11+).
 */
data class SettingsUiState(
    val group: SettingsGroup = SettingsGroup.Server,
    val groupOpen: Boolean = false,
    val draft: Settings = Settings(),
    val saved: Settings = Settings(),
    val test: TestState = TestState.Idle,
    val leave: LeaveState = LeaveState.None,
    val serverVersion: SemVer? = null,
    val homeBusy: Boolean = false,
    val isHome: Boolean = false,
    val homeLabel: String? = null,
    val rootStatus: RootStatus = RootStatus.Unknown,
    val rootProbing: Boolean = false,
    val canDrawOverlays: Boolean = false,
    val cacheBytes: Long? = null,
    val message: SystemMessage? = null,
    val exportDialog: Boolean = false,
    val pendingImport: Settings? = null,
    val storagePrompt: FileAction? = null,
    val pool: PoolState = PoolState.Empty,
    val frameModeActive: Boolean = true,
    val exactAlarmsAllowed: Boolean = true,
    val documentRequest: DocumentRequest? = null,
)

/**
 * Settings screen state (F09). Controls edit [SettingsUiState.draft]; leaving applies it
 * with [SettingsRepository.update], after a Test connection if the Server group changed.
 * Brightness, Use as Home, Start on boot, Clear cache, export and import apply at once.
 *
 * @param photoPool the photo pool, created on first use: its state is collected only once the
 *   Photos group is shown, so opening settings does not start the pool by itself.
 * @param applyScope app-lifetime scope for writes that must finish after the screen is gone.
 * @param deviceMode frame mode and exact alarm permission (phones and tablets).
 * @param documents export and import through the system file picker on Android 11+.
 */
class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val immich: ImmichRepository,
    photoPool: () -> PhotoPool,
    private val imageService: ImageService,
    private val rootShell: RootShell,
    private val homeRole: HomeRole,
    private val watchdog: AppWatchdog,
    private val platform: SettingsPlatform,
    private val applyScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val deviceMode: DeviceMode,
    private val documents: SettingsDocuments,
) : ViewModel() {

    private val initial = settingsRepository.settings.value
    private val state = MutableStateFlow(
        SettingsUiState(
            draft = initial,
            saved = initial,
            frameModeActive = deviceMode.frameModeActive.value,
            exactAlarmsAllowed = deviceMode.exactAlarmsAllowed.value,
        ),
    )

    /** Screen state. */
    val uiState: StateFlow<SettingsUiState> = state.asStateFlow()

    private val events = Channel<SettingsEvent>(Channel.BUFFERED)

    /** Navigation requests; the screen collects them. */
    val navigation: Flow<SettingsEvent> = events.receiveAsFlow()

    /** Last server that passed Test connection in this session, so leaving does not test twice. */
    private var passedServer: Settings.Server? = null
    private var testJob: Job? = null
    private val pool: PhotoPool by lazy(photoPool)
    private var poolCollected = false

    /** The file action whose system picker is open, until its result arrives. */
    private var awaitingDocument: FileAction? = null

    init {
        viewModelScope.launch { settingsRepository.settings.collect { s -> state.update { it.copy(saved = s) } } }
        viewModelScope.launch { rootShell.status.collect { r -> state.update { it.copy(rootStatus = r) } } }
        viewModelScope.launch { deviceMode.frameModeActive.collect { a -> state.update { it.copy(frameModeActive = a) } } }
        viewModelScope.launch { deviceMode.exactAlarmsAllowed.collect { a -> state.update { it.copy(exactAlarmsAllowed = a) } } }
        if (rootShell.status.value == RootStatus.Unknown) viewModelScope.launch { rootShell.probe() }
    }

    // ---- Layout and draft ----

    /** Shows [group] in the right pane, or opens its page in the one-column layout. */
    fun selectGroup(group: SettingsGroup) {
        state.update { it.copy(group = group, groupOpen = true) }
        if (group == SettingsGroup.Photos && !poolCollected) {
            poolCollected = true
            viewModelScope.launch { pool.state.collect { p -> state.update { it.copy(pool = p) } } }
        }
    }

    /** One-column layout: back from a group's page to the list of groups. */
    fun closeGroup() = state.update { it.copy(groupOpen = false) }

    /** Edits the draft. */
    fun edit(transform: (Settings) -> Settings) = state.update { it.copy(draft = transform(it.draft)) }

    /** Called on every resume: Home state (records a chooser choice, F11), overlays, cache use. */
    fun onResume() {
        val home = homeRole.isHome()
        state.update {
            it.copy(
                isHome = home,
                homeLabel = if (home) null else platform.currentHomeLabel(),
                canDrawOverlays = platform.canDrawOverlays(),
            )
        }
        refreshCacheBytes()
    }

    // ---- Server ----

    /** Runs Test connection with the draft server values; nothing is saved. */
    fun testConnection() {
        val draft = state.value.draft.server
        testJob?.cancel()
        testJob = viewModelScope.launch {
            state.update { it.copy(test = TestState.Running) }
            val done = runTest(draft)
            state.update { it.copy(test = done) }
        }
    }

    private suspend fun runTest(server: Settings.Server): TestState.Done {
        val valid = when (val v = SettingsDraft.validateServer(server)) {
            is Outcome.Ok -> v.value
            is Outcome.Err -> return TestState.Done(v, invalidInput = true)
        }
        val result = immich.testConnection(valid.url, valid.headers, valid.apiKey)
        if (result is Outcome.Ok) {
            passedServer = valid
            state.update { it.copy(serverVersion = result.value.version) }
        }
        return TestState.Done(result)
    }

    /** "Run setup again": applies the rest of the draft, then opens setup (which pre-fills). */
    fun runSetupAgain() {
        apply(null)
        events.trySend(SettingsEvent.ToSetup)
    }

    // ---- Leaving ----

    /**
     * Back or Close (F09 section 2). Without Server changes the draft is applied and the
     * screen leaves at once. With Server changes Test connection runs first; on success
     * everything is applied, on failure the leave dialog offers Fix or Discard.
     */
    fun leave() {
        val s = state.value
        if (s.leave == LeaveState.Testing) return
        if (!SettingsDraft.serverChanged(s.saved.server, s.draft.server)) {
            apply(null)
            events.trySend(SettingsEvent.Leave)
            return
        }
        val valid = SettingsDraft.validateServer(s.draft.server)
        if (valid is Outcome.Ok && valid.value == passedServer) {
            apply(valid.value.copy(isConfigured = true))
            events.trySend(SettingsEvent.Leave)
            return
        }
        state.update { it.copy(leave = LeaveState.Testing) }
        viewModelScope.launch {
            val done = runTest(s.draft.server)
            when (val result = done.result) {
                is Outcome.Ok -> {
                    val server = (SettingsDraft.validateServer(s.draft.server) as Outcome.Ok).value
                    apply(server.copy(isConfigured = true))
                    state.update { it.copy(leave = LeaveState.None, test = done) }
                    events.trySend(SettingsEvent.Leave)
                }
                is Outcome.Err -> state.update {
                    it.copy(leave = LeaveState.Failed(result.failure, done), test = done)
                }
            }
        }
    }

    /** "Fix" in the leave dialog: stay on the Server group. */
    fun fixServer() = state.update { it.copy(leave = LeaveState.None, group = SettingsGroup.Server, groupOpen = true) }

    /** "Discard server changes": apply the rest of the draft and leave. */
    fun discardServerChanges() {
        val saved = state.value.saved.server
        state.update { it.copy(leave = LeaveState.None, draft = it.draft.copy(server = saved)) }
        apply(null)
        events.trySend(SettingsEvent.Leave)
    }

    /**
     * Applies the draft in [applyScope] (outlives the screen), with [server] as the server
     * group, or the stored server when null.
     */
    private fun apply(server: Settings.Server?) {
        val draft = state.value.draft
        applyScope.launch {
            settingsRepository.update { current -> SettingsDraft.merge(current, draft, server ?: current.server) }
            Log.i(TAG, "Settings applied")
        }
    }

    // ---- Instant-apply settings ----

    /** Brightness mode or level: draft and store at once (F09 section 2). */
    fun setBrightness(brightness: Brightness, store: Boolean = true) {
        edit { it.copy(display = it.display.copy(brightness = brightness)) }
        if (store) applyScope.launch { settingsRepository.update { it.copy(display = it.display.copy(brightness = brightness)) } }
    }

    /**
     * Dedicated frame mode (phones and tablets): draft and store at once, so kiosk features,
     * the landscape lock and the rows shown here follow at once.
     */
    fun setFrameMode(mode: FrameMode) {
        edit { it.copy(system = it.system.copy(frameMode = mode)) }
        applyScope.launch { settingsRepository.update { it.copy(system = it.system.copy(frameMode = mode)) } }
    }

    /** Start on boot: draft and store at once. */
    fun setStartOnBoot(on: Boolean) {
        edit { it.copy(system = it.system.copy(startOnBoot = on)) }
        applyScope.launch { settingsRepository.update { it.copy(system = it.system.copy(startOnBoot = on)) } }
    }

    /**
     * Use as Home app (BOOT-7): `HomeRole.enable` or `disable`, which save `useAsHome`
     * themselves. On failure the switch keeps its old state and the reason is shown.
     */
    fun setUseAsHome(on: Boolean) {
        if (state.value.homeBusy) return
        state.update { it.copy(homeBusy = true, message = null) }
        viewModelScope.launch {
            val result = if (on) homeRole.enable() else homeRole.disable()
            val home = homeRole.isHome()
            state.update {
                it.copy(
                    homeBusy = false,
                    isHome = home,
                    homeLabel = if (home) null else platform.currentHomeLabel(),
                    message = (result as? Outcome.Err)?.let { e -> SystemMessage.HomeFailed(e.failure, chooserOpened = on) },
                )
            }
        }
    }

    /** Clears the image cache. */
    fun clearCache() {
        viewModelScope.launch {
            imageService.clearCache()
            state.update { it.copy(message = SystemMessage.CacheCleared) }
            refreshCacheBytes()
        }
    }

    private fun refreshCacheBytes() {
        viewModelScope.launch {
            val bytes = withContext(dispatchers.io) { imageService.cacheBytes() }
            state.update { it.copy(cacheBytes = bytes) }
        }
    }

    /** "Refresh now": rebuilds the pool from the stored settings. */
    fun refreshPool() {
        applyScope.launch { pool.rebuild("settings: refresh now") }
    }

    // ---- System actions ----

    /** Root "Grant": probes `su` again (F11). */
    fun grantRoot() {
        if (state.value.rootProbing) return
        state.update { it.copy(rootProbing = true) }
        viewModelScope.launch {
            platform.grantRoot()
            state.update { it.copy(rootProbing = false, canDrawOverlays = platform.canDrawOverlays()) }
        }
    }

    /** Opens Android Settings; tells the watchdog first so it does not pull PFrame back on top. */
    fun openAndroidSettings() {
        watchdog.exitOnPurpose()
        platform.openAndroidSettings()
    }

    /** Opens "Display over other apps"; tells the watchdog first. */
    fun openOverlaySettings() {
        watchdog.exitOnPurpose()
        platform.openOverlaySettings()
    }

    /** "Exact timing": opens Android's "Alarms & reminders" page for PFrame; tells the watchdog first. */
    fun openExactAlarmSettings() {
        watchdog.exitOnPurpose()
        platform.openExactAlarmSettings()
    }

    /** Opens Android's Home chooser (NAV-4); tells the watchdog first. */
    fun openHomeChooser() {
        watchdog.exitOnPurpose()
        homeRole.openHomeChooser()
    }

    /**
     * Exit PFrame (F09 section 4). If PFrame is the Home app, opens Android Settings instead
     * and says why. Otherwise applies the draft (without untested server changes), sets the
     * watchdog's "exited on purpose" flag, then calls [finish] (`finishAndRemoveTask`).
     */
    fun exit(finish: () -> Unit) {
        if (homeRole.isHome()) {
            state.update { it.copy(message = SystemMessage.ExitWhileHome, isHome = true) }
            openAndroidSettings()
            return
        }
        apply(null)
        watchdog.exitOnPurpose()
        finish()
    }

    /** Debug "Test crash" (F11 section 10). */
    fun testCrash() = platform.throwTestCrash()

    // ---- Export and import (F01) ----

    /** Opens or closes the export dialog. */
    fun showExportDialog(show: Boolean) = state.update { it.copy(exportDialog = show) }

    /**
     * Writes the stored settings to the settings file (Android 10), or asks the screen for the
     * system "create document" picker (Android 11+).
     */
    fun export(includeSecrets: Boolean) {
        state.update { it.copy(exportDialog = false) }
        start(FileAction.Export(includeSecrets))
    }

    /** Reads the settings file (or a picked document on Android 11+) and asks the owner to confirm. */
    fun import() = start(FileAction.Import)

    private fun start(action: FileAction) {
        if (documents.usePicker) {
            state.update { it.copy(documentRequest = DocumentRequest(action), message = null) }
        } else {
            run(action)
        }
    }

    /**
     * The screen is opening the picker of [SettingsUiState.documentRequest]. The picker is
     * outside PFrame, so the watchdog is told first.
     */
    fun onDocumentPickerOpened() {
        val request = state.value.documentRequest ?: return
        awaitingDocument = request.action
        state.update { it.copy(documentRequest = null) }
        watchdog.exitOnPurpose()
    }

    /** The picker's result: the document [uri], or null when the owner cancelled. */
    fun onDocumentPicked(uri: String?) {
        val action = awaitingDocument ?: return
        awaitingDocument = null
        if (uri == null) return
        viewModelScope.launch {
            val result: Outcome<Any> = when (action) {
                is FileAction.Export -> documents.exportTo(uri, action.includeSecrets)
                FileAction.Import -> documents.importFrom(uri)
            }
            state.update {
                when (result) {
                    is Outcome.Ok -> when (action) {
                        is FileAction.Export -> it.copy(message = SystemMessage.ExportedDocument)
                        FileAction.Import -> it.copy(pendingImport = result.value as Settings, message = null)
                    }
                    is Outcome.Err -> it.copy(message = SystemMessage.FileFailed(result.failure, ""))
                }
            }
        }
    }

    private fun run(action: FileAction) {
        val file = platform.settingsFile()
        viewModelScope.launch {
            val result: Outcome<Any> = when (action) {
                is FileAction.Export -> settingsRepository.exportTo(file, action.includeSecrets)
                FileAction.Import -> settingsRepository.importFrom(file)
            }
            when (result) {
                is Outcome.Ok -> state.update {
                    when (action) {
                        is FileAction.Export -> it.copy(message = SystemMessage.Exported(file.path))
                        FileAction.Import -> it.copy(pendingImport = result.value as Settings, message = null)
                    }
                }
                is Outcome.Err -> state.update {
                    val f = result.failure
                    if (f is Failure.MissingPermission && f.endpoint == STORAGE) {
                        it.copy(storagePrompt = action)
                    } else {
                        it.copy(message = SystemMessage.FileFailed(f, file.path))
                    }
                }
            }
        }
    }

    /** Result of the storage permission prompt: retries the waiting action when granted. */
    fun onStoragePermissionResult(granted: Boolean) {
        val action = state.value.storagePrompt ?: return
        state.update { it.copy(storagePrompt = null, message = if (granted) null else SystemMessage.StorageDenied) }
        if (granted) run(action)
    }

    /** Cancels a pending import. */
    fun cancelImport() = state.update { it.copy(pendingImport = null) }

    /**
     * Applies the pending import at once. Server details that differ from the stored ones go
     * into the draft only, so leaving settings tests them like any server change.
     */
    fun confirmImport() {
        val imported = state.value.pendingImport ?: return
        val merged = SettingsDraft.mergeImport(state.value.saved, imported)
        state.update { it.copy(pendingImport = null, draft = merged, message = SystemMessage.Imported) }
        applyScope.launch {
            settingsRepository.update { current -> SettingsDraft.merge(current, merged, current.server).copy(weather = merged.weather) }
        }
    }

    private companion object {
        const val TAG = "Settings"
        const val STORAGE = "storage"
    }
}
