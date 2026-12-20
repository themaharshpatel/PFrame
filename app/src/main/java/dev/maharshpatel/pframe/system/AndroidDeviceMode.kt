package dev.maharshpatel.pframe.system

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import dev.maharshpatel.pframe.core.contracts.DeviceMode
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The last root probe result, kept across process starts so `Auto` is right before probing. */
interface LastRootStore {
    /** Last probe result other than `Unknown`, or `Unknown` if root was never probed. */
    var last: RootStatus
}

/** [LastRootStore] in the private `pframe_system` preferences file. */
class SharedPrefsLastRootStore(context: Context) : LastRootStore {
    private val prefs = context.getSharedPreferences("pframe_system", Context.MODE_PRIVATE)

    override var last: RootStatus
        get() = prefs.getString(KEY, null)?.let { name -> RootStatus.entries.firstOrNull { it.name == name } }
            ?: RootStatus.Unknown
        set(value) = prefs.edit { putString(KEY, value.name) }

    private companion object {
        const val KEY = "lastRootStatus"
    }
}

/**
 * [DeviceMode] from `system.frameMode`, the root status and the exact alarm permission.
 *
 * @param scope app-lifetime scope.
 * @param settings current settings.
 * @param rootStatus F11's root status.
 * @param lastRoot saved last probe result, used while [rootStatus] is `Unknown`.
 * @param canScheduleExact reads the exact alarm permission.
 */
class AndroidDeviceMode(
    scope: CoroutineScope,
    settings: StateFlow<Settings>,
    rootStatus: StateFlow<RootStatus>,
    private val lastRoot: LastRootStore,
    private val canScheduleExact: () -> Boolean,
) : DeviceMode {

    private val exact = MutableStateFlow(canScheduleExact())

    override val exactAlarmsAllowed: StateFlow<Boolean> = exact.asStateFlow()

    override val frameModeActive: StateFlow<Boolean> =
        combine(settings, rootStatus) { s, root -> active(s, root) }
            .stateIn(scope, SharingStarted.Eagerly, active(settings.value, rootStatus.value))

    init {
        scope.launch {
            rootStatus.collect { if (it != RootStatus.Unknown) lastRoot.last = it }
        }
    }

    override fun refresh() {
        exact.value = canScheduleExact()
    }

    private fun active(settings: Settings, root: RootStatus): Boolean {
        val known = if (root == RootStatus.Unknown) lastRoot.last else root
        return settings.system.frameMode.isActive(known)
    }

    /** Platform reads. */
    companion object {
        /** True below Android 12 (always allowed there), else `AlarmManager.canScheduleExactAlarms`. */
        fun canScheduleExactAlarms(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return true
            return alarms.canScheduleExactAlarms()
        }
    }
}
