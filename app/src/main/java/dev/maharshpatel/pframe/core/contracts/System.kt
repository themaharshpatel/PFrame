package dev.maharshpatel.pframe.core.contracts

import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import kotlinx.coroutines.flow.StateFlow

/**
 * Runs the fixed list of root commands (implemented by F11 in `system`).
 */
interface RootShell {

    /** Root availability; [RootStatus.Unknown] until [probe] ran. */
    val status: StateFlow<RootStatus>

    /** Runs [cmd] with `su`; returns its output, or `Err(RootUnavailable)` without root. */
    suspend fun run(cmd: RootCommand): Outcome<String>

    /** Checks for root and updates [status]; may show the root manager's prompt. */
    suspend fun probe()
}

/**
 * Makes PFrame the Home app or stops it being one (implemented by F11, BOOT-7).
 */
interface HomeRole {

    /** Makes PFrame the Home app, remembering the previous one. */
    suspend fun enable(): Outcome<Unit>

    /** Stops PFrame being the Home app, restoring the previous one if possible. */
    suspend fun disable(): Outcome<Unit>

    /** True if the HOME intent resolves to PFrame now. */
    fun isHome(): Boolean

    /** Opens Android's Home app chooser (or Android Settings if there is none). */
    fun openHomeChooser()
}

/**
 * Restart after crash or kill (implemented by F11, BOOT-4). `MainActivity` and the settings
 * screen report to it; F11 decides when to schedule or cancel restarts.
 *
 * Added by F00 beyond the section 6 table: F09 (Exit) and `MainActivity` need a way to reach
 * F11's heartbeat and "exited on purpose" flag (see `docs/DECISIONS.md`).
 */
interface AppWatchdog {

    /** `MainActivity` became visible (true, `onStart`) or hidden (false, `onStop`). */
    fun setInForeground(inForeground: Boolean)

    /** The owner left with the Home key (`onUserLeaveHint`); counts as leaving on purpose. */
    fun onUserLeaveHint()

    /** The owner chose Exit in settings: cancel restarts until the next start. */
    fun exitOnPurpose()
}

/**
 * What kind of device PFrame runs on (implemented by F11 in `system`; added by F00 for
 * phones and tablets, 2026-12-20). Kiosk features (F11 boot start, watchdog, crash restart,
 * Home app; F12 root screen off; the landscape lock) run only when [frameModeActive].
 */
interface DeviceMode {

    /**
     * True when `system.frameMode` is `On`, or `Auto` with root granted. While root has not
     * been probed yet, `Auto` uses the last probe result saved on the device.
     */
    val frameModeActive: StateFlow<Boolean>

    /** False only on Android 12+ when exact alarms are not allowed for PFrame. */
    val exactAlarmsAllowed: StateFlow<Boolean>

    /** Reads [exactAlarmsAllowed] again (call on resume, and when the permission changes). */
    fun refresh()
}
