package dev.maharshpatel.pframe.app

import dev.maharshpatel.pframe.core.model.PickerMode

/** Top-level navigation routes (F00 section 4). */
object Routes {
    /** First-run setup (F08). */
    const val SETUP = "setup"

    /** Full-screen slideshow (F05). */
    const val SLIDESHOW = "slideshow"

    /** Settings home (F09). */
    const val SETTINGS = "settings"

    /** Name of the picker mode argument. */
    const val ARG_MODE = "mode"

    /** Album picker pattern (F10). */
    const val ALBUMS_PATTERN = "settings/albums?$ARG_MODE={$ARG_MODE}"

    /** People picker pattern (F10). */
    const val PEOPLE_PATTERN = "settings/people?$ARG_MODE={$ARG_MODE}"

    /** City search (F07). */
    const val LOCATION = "settings/location"

    /** Log viewer (F09). */
    const val LOGS = "settings/logs"

    /** Album picker route for [mode], for example `settings/albums?mode=include`. */
    fun albums(mode: PickerMode): String = "settings/albums?$ARG_MODE=${modeArg(mode)}"

    /** People picker route for [mode]. */
    fun people(mode: PickerMode): String = "settings/people?$ARG_MODE=${modeArg(mode)}"

    /** `include` or `exclude`. */
    fun modeArg(mode: PickerMode): String = when (mode) {
        PickerMode.Include -> "include"
        PickerMode.Exclude -> "exclude"
    }

    /** Parses a mode argument; anything but `exclude` is [PickerMode.Include]. */
    fun parseMode(arg: String?): PickerMode =
        if (arg == "exclude") PickerMode.Exclude else PickerMode.Include

    /** Start destination: slideshow once a server is configured, else setup. */
    fun start(isConfigured: Boolean): String = if (isConfigured) SLIDESHOW else SETUP
}
