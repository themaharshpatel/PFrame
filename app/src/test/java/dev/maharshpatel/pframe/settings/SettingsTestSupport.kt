package dev.maharshpatel.pframe.settings

import coil3.ImageLoader
import dev.maharshpatel.pframe.core.contracts.AppWatchdog
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDeviceMode
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.contracts.fakes.FakeHomeRole
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakePhotoPool
import dev.maharshpatel.pframe.core.contracts.fakes.FakeRootShell
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.LoadedPhoto
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.store.FakeSettingsDocuments
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import java.io.File

/** Records every call that leaves the app or ends it, in order. */
internal class CallLog {
    val calls = mutableListOf<String>()
}

/** [ImmichRepository] whose `testConnection` answers [answer] and records its arguments. */
internal class ScriptedImmich(
    var answer: Outcome<ServerInfo> = Outcome.Ok(ServerInfo(dev.maharshpatel.pframe.core.model.SemVer(3, 4, 2), "Ana", "ana@example.com")),
) : ImmichRepository by FakeImmichRepository() {
    val tests = mutableListOf<Triple<String, List<HeaderPair>, String>>()
    override suspend fun testConnection(url: String, headers: List<HeaderPair>, apiKey: String): Outcome<ServerInfo> {
        tests += Triple(url, headers, apiKey)
        return answer
    }
}

/** [ImageService] without Coil, for JVM tests. */
internal class StubImageService : ImageService {
    var bytes = 42_000_000L
    var cleared = 0
    override val imageLoader: ImageLoader get() = error("not used")
    override suspend fun load(ref: PhotoRef): Outcome<LoadedPhoto> = Outcome.Err(Failure.NotFound)
    override fun prefetch(refs: List<PhotoRef>) = Unit
    override suspend fun isCached(id: String): Boolean = false
    override suspend fun clearCache() {
        cleared++
        bytes = 0
    }
    override fun cacheBytes(): Long = bytes
}

/** [AppWatchdog] that writes to [log]. */
internal class LoggingWatchdog(private val log: CallLog) : AppWatchdog {
    override fun setInForeground(inForeground: Boolean) = Unit
    override fun onUserLeaveHint() = Unit
    override fun exitOnPurpose() {
        log.calls += "exitOnPurpose"
    }
}

/** [HomeRole] that fails [enable] when [enableFails] and writes to [log]. */
internal class ScriptedHomeRole(private val log: CallLog) : HomeRole by FakeHomeRole() {
    var home = false
    var enableFails: Failure? = null
    override suspend fun enable(): Outcome<Unit> {
        enableFails?.let { return Outcome.Err(it) }
        home = true
        return Outcome.Ok(Unit)
    }
    override suspend fun disable(): Outcome<Unit> {
        home = false
        return Outcome.Ok(Unit)
    }
    override fun isHome(): Boolean = home
    override fun openHomeChooser() {
        log.calls += "homeChooser"
    }
}

/** [SettingsPlatform] that writes to [log]. */
internal class FakePlatform(private val log: CallLog, private val file: File = File("pframe-settings.json")) : SettingsPlatform {
    var overlays = false
    override fun openAndroidSettings() {
        log.calls += "androidSettings"
    }
    override fun openOverlaySettings() {
        log.calls += "overlaySettings"
    }
    override fun openExactAlarmSettings() {
        log.calls += "exactAlarmSettings"
    }
    override fun canDrawOverlays(): Boolean = overlays
    override suspend fun grantRoot() {
        log.calls += "grantRoot"
    }
    override fun currentHomeLabel(): String? = "Launcher3"
    override fun deviceId(): String = "abc123"
    override fun settingsFile(): File = file
    override fun throwTestCrash() = Unit
    override val appVersion: String = "0.1.0 (1)"
    override val isDebug: Boolean = true
}

/** All fakes of one [SettingsViewModel]. */
internal class SettingsFixture(
    initial: Settings,
    dispatcher: CoroutineDispatcher,
    applyScope: CoroutineScope,
    file: File = File("pframe-settings.json"),
    usePicker: Boolean = false,
) {
    val log = CallLog()
    val repo = FakeSettingsRepository(initial)
    val immich = ScriptedImmich()
    val pool = FakePhotoPool()
    val images = StubImageService()
    val root = FakeRootShell(RootStatus.Granted).also { it.rootStatus.value = RootStatus.Granted }
    val home = ScriptedHomeRole(log)
    val watchdog = LoggingWatchdog(log)
    val platform = FakePlatform(log, file)
    val deviceMode = FakeDeviceMode(frameMode = true, exactAlarms = true)
    val documents = FakeSettingsDocuments(repo, usePicker)
    val vm = SettingsViewModel(
        settingsRepository = repo,
        immich = immich,
        photoPool = { pool },
        imageService = images,
        rootShell = root,
        homeRole = home,
        watchdog = watchdog,
        platform = platform,
        applyScope = applyScope,
        dispatchers = FakeDispatcherProvider(dispatcher),
        deviceMode = deviceMode,
        documents = documents,
    )
}

/** Settings with a configured server. */
internal val CONFIGURED = Settings(
    server = Settings.Server(url = "https://immich.test", apiKey = "test-key", isConfigured = true),
)
