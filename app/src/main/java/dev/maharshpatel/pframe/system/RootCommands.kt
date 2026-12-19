package dev.maharshpatel.pframe.system

import dev.maharshpatel.pframe.core.model.RootCommand

/**
 * Shell text of one [RootCommand] (F11 section 2).
 *
 * @property steps commands run in order with `su -c`; all must succeed.
 * @property fallback run once if a step fails, or null.
 */
data class RootCommandText(val steps: List<String>, val fallback: String? = null)

/**
 * The exact shell text of every [RootCommand] (F11 section 2). The only place where root
 * shell strings exist. Components passed in by callers are checked against [SAFE_COMPONENT]
 * so they cannot add shell syntax.
 */
object RootCommands {

    /** PFrame's package. */
    const val PACKAGE = "dev.maharshpatel.pframe"

    /** PFrame's flattened Home component (the `HomeAlias` activity-alias). */
    const val HOME_COMPONENT = "$PACKAGE/.app.HomeAlias"

    /** Fully qualified class name of the `HomeAlias` activity-alias. */
    const val HOME_ALIAS_CLASS = "$PACKAGE.app.HomeAlias"

    /** A package or flattened `ComponentName`: letters, digits, `_`, `.` and one `/`. */
    private val SAFE_COMPONENT = Regex("^[A-Za-z0-9_.]+(/[A-Za-z0-9_.]+)?$")

    /**
     * Shell text of [cmd].
     *
     * @throws IllegalArgumentException if a component contains anything but a package or
     *   class name.
     */
    fun textOf(cmd: RootCommand): RootCommandText = when (cmd) {
        RootCommand.AllowOverlay -> one("appops set $PACKAGE SYSTEM_ALERT_WINDOW allow")
        RootCommand.GrantStorage -> RootCommandText(
            listOf(
                "pm grant $PACKAGE android.permission.WRITE_EXTERNAL_STORAGE",
                "pm grant $PACKAGE android.permission.READ_EXTERNAL_STORAGE",
            ),
        )
        RootCommand.StartApp -> one("am start -n $PACKAGE/.app.MainActivity")
        is RootCommand.SetHome -> homeText(cmd.component)
        is RootCommand.RestoreHome -> homeText(cmd.component)
        RootCommand.Sleep -> one("input keyevent KEYCODE_SLEEP")
        RootCommand.Wake -> one("input keyevent KEYCODE_WAKEUP")
        RootCommand.WhitelistDoze -> one("dumpsys deviceidle whitelist +$PACKAGE")
    }

    /** Package part of a flattened component (`pkg/.Cls` gives `pkg`), or [component] itself. */
    fun packageOf(component: String): String = component.substringBefore('/')

    private fun homeText(component: String): RootCommandText {
        require(SAFE_COMPONENT.matches(component)) { "Unsafe component" }
        return RootCommandText(
            steps = listOf("cmd role add-role-holder android.app.role.HOME ${packageOf(component)} 0"),
            fallback = "cmd package set-home-activity $component",
        )
    }

    private fun one(text: String) = RootCommandText(listOf(text))
}
