package dev.maharshpatel.pframe.system

import dev.maharshpatel.pframe.core.model.RootCommand
import org.junit.Assert.assertEquals
import org.junit.Test

class RootCommandsTest {

    private fun text(cmd: RootCommand) = RootCommands.textOf(cmd)

    @Test
    fun `every command has its exact shell text`() {
        assertEquals(
            RootCommandText(listOf("appops set dev.maharshpatel.pframe SYSTEM_ALERT_WINDOW allow")),
            text(RootCommand.AllowOverlay),
        )
        assertEquals(
            RootCommandText(
                listOf(
                    "pm grant dev.maharshpatel.pframe android.permission.WRITE_EXTERNAL_STORAGE",
                    "pm grant dev.maharshpatel.pframe android.permission.READ_EXTERNAL_STORAGE",
                ),
            ),
            text(RootCommand.GrantStorage),
        )
        assertEquals(
            RootCommandText(listOf("am start -n dev.maharshpatel.pframe/.app.MainActivity")),
            text(RootCommand.StartApp),
        )
        assertEquals(
            RootCommandText(
                listOf("cmd role add-role-holder android.app.role.HOME dev.maharshpatel.pframe 0"),
                "cmd package set-home-activity dev.maharshpatel.pframe/.app.HomeAlias",
            ),
            text(RootCommand.SetHome(RootCommands.HOME_COMPONENT)),
        )
        assertEquals(
            RootCommandText(
                listOf("cmd role add-role-holder android.app.role.HOME com.android.launcher3 0"),
                "cmd package set-home-activity com.android.launcher3/.Launcher",
            ),
            text(RootCommand.RestoreHome("com.android.launcher3/.Launcher")),
        )
        assertEquals(RootCommandText(listOf("input keyevent KEYCODE_SLEEP")), text(RootCommand.Sleep))
        assertEquals(RootCommandText(listOf("input keyevent KEYCODE_WAKEUP")), text(RootCommand.Wake))
        assertEquals(
            RootCommandText(listOf("dumpsys deviceidle whitelist +dev.maharshpatel.pframe")),
            text(RootCommand.WhitelistDoze),
        )
    }

    @Test
    fun `restore to a package only uses it in both forms`() {
        assertEquals(
            RootCommandText(
                listOf("cmd role add-role-holder android.app.role.HOME com.example.home 0"),
                "cmd package set-home-activity com.example.home",
            ),
            text(RootCommand.RestoreHome("com.example.home")),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `components with shell syntax are refused`() {
        text(RootCommand.RestoreHome("com.evil/.X; reboot"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `components with dollar signs are refused`() {
        text(RootCommand.SetHome("com.evil/.X\$(id)"))
    }
}
