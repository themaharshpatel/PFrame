package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.contracts.AppWatchdog
import dev.maharshpatel.pframe.core.contracts.DeviceMode
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [RootShell] that records commands. With [statusAfterProbe] other than `Granted`, [run]
 * fails with `RootUnavailable`.
 *
 * @param statusAfterProbe status set by [probe].
 */
class FakeRootShell(var statusAfterProbe: RootStatus = RootStatus.Missing) : RootShell {

    /** Settable status. */
    val rootStatus = MutableStateFlow(RootStatus.Unknown)

    /** Commands passed to [run], in order. */
    val commands = mutableListOf<RootCommand>()

    /** Root status. */
    override val status: StateFlow<RootStatus> = rootStatus.asStateFlow()

    /** Records [cmd]; succeeds with empty output only when status is `Granted`. */
    override suspend fun run(cmd: RootCommand): Outcome<String> {
        commands += cmd
        return if (rootStatus.value == RootStatus.Granted) Outcome.Ok("") else Outcome.Err(Failure.RootUnavailable)
    }

    /** Sets status to [statusAfterProbe]. */
    override suspend fun probe() {
        rootStatus.value = statusAfterProbe
    }
}

/** In-memory [HomeRole]. */
class FakeHomeRole : HomeRole {

    /** Whether PFrame is Home. */
    var home: Boolean = false

    /** Number of [openHomeChooser] calls. */
    var chooserOpened: Int = 0
        private set

    /** Sets [home]. */
    override suspend fun enable(): Outcome<Unit> {
        home = true
        return Outcome.Ok(Unit)
    }

    /** Clears [home]. */
    override suspend fun disable(): Outcome<Unit> {
        home = false
        return Outcome.Ok(Unit)
    }

    /** [home]. */
    override fun isHome(): Boolean = home

    /** Counts calls. */
    override fun openHomeChooser() {
        chooserOpened++
    }
}

/** [AppWatchdog] that records what it was told. */
class FakeAppWatchdog : AppWatchdog {

    /** Last value passed to [setInForeground]. */
    var inForeground: Boolean = false
        private set

    /** True after [onUserLeaveHint] or [exitOnPurpose]. */
    var leftOnPurpose: Boolean = false
        private set

    /** Records [inForeground]; becoming visible clears [leftOnPurpose]. */
    override fun setInForeground(inForeground: Boolean) {
        this.inForeground = inForeground
        if (inForeground) leftOnPurpose = false
    }

    /** Sets [leftOnPurpose]. */
    override fun onUserLeaveHint() {
        leftOnPurpose = true
    }

    /** Sets [leftOnPurpose]. */
    override fun exitOnPurpose() {
        leftOnPurpose = true
    }
}

/**
 * Settable [DeviceMode].
 *
 * @param frameMode initial [DeviceMode.frameModeActive].
 * @param exactAlarms initial [DeviceMode.exactAlarmsAllowed].
 */
class FakeDeviceMode(frameMode: Boolean = true, exactAlarms: Boolean = true) : DeviceMode {

    /** Settable frame mode. */
    val frameMode = MutableStateFlow(frameMode)

    /** Settable exact alarm permission. */
    val exactAlarms = MutableStateFlow(exactAlarms)

    /** Number of [refresh] calls. */
    var refreshes: Int = 0
        private set

    /** [frameMode]. */
    override val frameModeActive: StateFlow<Boolean> = this.frameMode.asStateFlow()

    /** [exactAlarms]. */
    override val exactAlarmsAllowed: StateFlow<Boolean> = this.exactAlarms.asStateFlow()

    /** Counts calls. */
    override fun refresh() {
        refreshes++
    }
}
