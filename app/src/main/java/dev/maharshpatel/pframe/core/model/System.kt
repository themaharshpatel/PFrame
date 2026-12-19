package dev.maharshpatel.pframe.core.model

/** Whether root (`su`) can be used (BOOT-6, F11). */
enum class RootStatus {
    /** Not probed yet. */
    Unknown,

    /** `su -c id` returned uid 0. */
    Granted,

    /** `su` exists but the root manager refused. */
    Denied,

    /** No `su` binary. */
    Missing,
}

/**
 * The only root commands PFrame may run (F11 section 2). No free-form root strings exist
 * anywhere; F11 maps each command to its exact shell text in the `system` package.
 */
sealed interface RootCommand {

    /** Allow "display over other apps" for PFrame, for background starts after boot. */
    data object AllowOverlay : RootCommand

    /** Grant storage permissions for settings export and import (F01). */
    data object GrantStorage : RootCommand

    /** Start `MainActivity`. */
    data object StartApp : RootCommand

    /** Make PFrame the Home app; [component] is PFrame's flattened Home component. */
    data class SetHome(val component: String) : RootCommand

    /** Make [component] (flattened `ComponentName` or package) the Home app again. */
    data class RestoreHome(val component: String) : RootCommand

    /** Turn the screen off. */
    data object Sleep : RootCommand

    /** Turn the screen on. */
    data object Wake : RootCommand

    /** Exempt PFrame from Doze so alarms and network are not deferred. */
    data object WhitelistDoze : RootCommand
}

/** What the screen is doing (F12). */
sealed interface ScreenState {

    /** Normal. */
    data object On : ScreenState

    /** Inactive hours in dimmed mode at window brightness [level]. */
    data class Dimmed(val level: Float) : ScreenState

    /** Inactive hours with screen off (or a black layer when there is no root). */
    data object Off : ScreenState
}

/** Whether a picker chooses sources to include or to exclude (F10). */
enum class PickerMode {
    /** Choose sources to show. */
    Include,

    /** Choose sources to never show. */
    Exclude,
}
