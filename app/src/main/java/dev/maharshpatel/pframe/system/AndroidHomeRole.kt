package dev.maharshpatel.pframe.system

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import android.provider.Settings as AndroidSettings

/** The parts of the package manager and activity starts that [AndroidHomeRole] needs. */
interface HomePlatform {

    /** Flattened short component the HOME intent resolves to now, or null. */
    fun currentHome(): String?

    /** Enables or disables PFrame's `HomeAlias` activity-alias (without killing the app). */
    fun setHomeAliasEnabled(enabled: Boolean)

    /** Starts an activity for [action] in a new task; false if no activity handles it. */
    fun openActivity(action: String): Boolean

    /** User-visible label of [component], or null. */
    fun labelOf(component: String): String?
}

/** [HomePlatform] backed by [PackageManager]. */
class AndroidHomePlatform(private val context: Context) : HomePlatform {

    private val pm: PackageManager get() = context.packageManager

    override fun currentHome(): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return null
        return ComponentName(info.packageName, info.name).flattenToShortString()
    }

    override fun setHomeAliasEnabled(enabled: Boolean) {
        val state = if (enabled) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        pm.setComponentEnabledSetting(
            ComponentName(context.packageName, RootCommands.HOME_ALIAS_CLASS),
            state,
            PackageManager.DONT_KILL_APP,
        )
    }

    override fun openActivity(action: String): Boolean {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (pm.resolveActivity(intent, 0) == null) return false
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    override fun labelOf(component: String): String? {
        val name = ComponentName.unflattenFromString(component)
        return try {
            if (name != null) {
                pm.getActivityInfo(name, 0).loadLabel(pm).toString()
            } else {
                pm.getApplicationInfo(component, 0).loadLabel(pm).toString()
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }
}

/**
 * [HomeRole] (F11 section 4, BOOT-7).
 *
 * `enable()` returns `Ok` only when the HOME intent resolves to PFrame afterwards. Otherwise it
 * has opened the Home chooser and returns `Err` (`RootUnavailable` without root); the owner
 * should pick PFrame and "Always". `useAsHome = true` is then saved by the next [isHome] call
 * that sees PFrame as Home (F09 calls it on resume for the status line).
 *
 * @param platform package manager and activity starts.
 * @param rootShell for `SetHome` and `RestoreHome`.
 * @param settingsRepository `useAsHome` and `previousHome`.
 * @param scope for the deferred `useAsHome` save in [isHome].
 * @param beforeLeavingApp called before opening Android's chooser, so the watchdog does not
 *   reopen PFrame on top of it.
 * @param frameModeActive `DeviceMode.frameModeActive`. Outside frame mode [enable] refuses
 *   with `Err(Unknown)`; [disable] still works. If PFrame is Home when frame mode turns off,
 *   it stays Home (the owner's launcher is never changed silently); see [watchFrameMode].
 */
class AndroidHomeRole(
    private val platform: HomePlatform,
    private val rootShell: RootShell,
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope,
    private val frameModeActive: StateFlow<Boolean> = MutableStateFlow(true),
    private val beforeLeavingApp: () -> Unit = {},
) : HomeRole {

    private val pendingEnable = AtomicBoolean(false)

    /**
     * Until [watchScope] ends: logs when frame mode turns off while PFrame is Home. Nothing is
     * changed (the owner turns "Use as Home app" off themselves). Started by `SystemModule`.
     */
    fun watchFrameMode(watchScope: CoroutineScope) {
        watchScope.launch {
            frameModeActive.drop(1).filter { !it }.collect {
                if (resolvesToPFrame()) {
                    Log.w(TAG, "Frame mode turned off while PFrame is the Home app: left as is")
                }
            }
        }
    }

    override suspend fun enable(): Outcome<Unit> {
        if (!frameModeActive.value) {
            Log.i(TAG, "Use as Home refused: not in frame mode")
            return Outcome.Err(Failure.Unknown(IllegalStateException("Not in frame mode")))
        }
        val current = platform.currentHome()
        if (current != null && !isOwn(current) && !isResolver(current)) {
            settingsRepository.update { it.copy(system = it.system.copy(previousHome = current)) }
            Log.i(TAG, "Previous Home saved")
        }
        platform.setHomeAliasEnabled(true)
        if (rootShell.status.value == RootStatus.Unknown) rootShell.probe()
        val rootResult: Outcome<String> = if (rootShell.status.value == RootStatus.Granted) {
            rootShell.run(RootCommand.SetHome(RootCommands.HOME_COMPONENT))
        } else {
            Outcome.Err(Failure.RootUnavailable)
        }
        if (resolvesToPFrame()) {
            pendingEnable.set(false)
            settingsRepository.update { it.copy(system = it.system.copy(useAsHome = true)) }
            Log.i(TAG, "PFrame is the Home app")
            return Outcome.Ok(Unit)
        }
        Log.i(TAG, "Home not set by root, opening chooser")
        pendingEnable.set(true)
        beforeLeavingApp()
        openHomeChooser()
        return when (rootResult) {
            is Outcome.Err -> rootResult
            is Outcome.Ok -> Outcome.Err(Failure.Unknown(IllegalStateException("HOME does not resolve to PFrame")))
        }
    }

    override suspend fun disable(): Outcome<Unit> {
        pendingEnable.set(false)
        if (rootShell.status.value == RootStatus.Unknown) rootShell.probe()
        val previous = settingsRepository.settings.value.system.previousHome
        val hasRoot = rootShell.status.value == RootStatus.Granted
        var restored = false
        if (hasRoot && previous != null) {
            restored = rootShell.run(RootCommand.RestoreHome(previous)) is Outcome.Ok
            Log.i(TAG, "Restore previous Home: ${if (restored) "ok" else "failed"}")
        }
        platform.setHomeAliasEnabled(false)
        if (!hasRoot || (previous != null && !restored)) {
            beforeLeavingApp()
            openHomeChooser()
        }
        settingsRepository.update { it.copy(system = it.system.copy(useAsHome = false)) }
        return Outcome.Ok(Unit)
    }

    override fun isHome(): Boolean {
        val home = resolvesToPFrame()
        if (home && pendingEnable.compareAndSet(true, false)) {
            scope.launch {
                settingsRepository.update { it.copy(system = it.system.copy(useAsHome = true)) }
                Log.i(TAG, "PFrame chosen as Home in the chooser")
            }
        }
        return home
    }

    override fun openHomeChooser() {
        if (!platform.openActivity(AndroidSettings.ACTION_HOME_SETTINGS)) {
            platform.openActivity(AndroidSettings.ACTION_SETTINGS)
        }
    }

    /** Label of the current Home app for the settings status line, or null. */
    fun currentHomeLabel(): String? = platform.currentHome()?.let { platform.labelOf(it) }

    private fun resolvesToPFrame(): Boolean = platform.currentHome()?.let(::isOwn) == true

    /** Helpers for flattened components. */
    companion object {
        private const val TAG = "HomeRole"

        /** True if [component] belongs to PFrame. */
        fun isOwn(component: String): Boolean = RootCommands.packageOf(component) == RootCommands.PACKAGE

        /** True for the system's resolver or chooser, or Settings' boot-time fallback Home. */
        fun isResolver(component: String): Boolean {
            val pkg = RootCommands.packageOf(component)
            val cls = component.substringAfter('/', "")
            return pkg == "android" ||
                cls.endsWith("ResolverActivity") ||
                cls.endsWith("ChooserActivity") ||
                cls.endsWith("FallbackHome")
        }
    }
}
