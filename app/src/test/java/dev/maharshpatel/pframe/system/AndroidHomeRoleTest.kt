package dev.maharshpatel.pframe.system

import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.RootCommand
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidHomeRoleTest {

    private class FakePlatform(var home: String?) : HomePlatform {
        var aliasEnabled = false
        val opened = mutableListOf<String>()
        var availableActions = setOf(HOME_SETTINGS, SETTINGS)
        override fun currentHome() = home
        override fun setHomeAliasEnabled(enabled: Boolean) {
            aliasEnabled = enabled
        }
        override fun openActivity(action: String): Boolean {
            if (action !in availableActions) return false
            opened += action
            return true
        }
        override fun labelOf(component: String) = "Launcher"
    }

    /** Root shell whose commands act on the fake platform. */
    private class FakeRoot(
        status: RootStatus,
        private val onRun: (RootCommand) -> Outcome<String>,
    ) : RootShell {
        val commands = mutableListOf<RootCommand>()
        override val status: StateFlow<RootStatus> = MutableStateFlow(status)
        override suspend fun run(cmd: RootCommand): Outcome<String> {
            commands += cmd
            return if (status.value == RootStatus.Granted) onRun(cmd) else Outcome.Err(Failure.RootUnavailable)
        }
        override suspend fun probe() = Unit
    }

    private val launcher = "com.android.launcher3/.Launcher"
    private val pframe = "dev.maharshpatel.pframe/.app.HomeAlias"

    private fun TestScope.role(platform: FakePlatform, root: RootShell, settings: FakeSettingsRepository) =
        AndroidHomeRole(platform, root, settings, this)

    @Test
    fun `enable with root saves previous Home, sets PFrame and verifies`() = runTest {
        val platform = FakePlatform(launcher)
        val root = FakeRoot(RootStatus.Granted) { cmd ->
            if (cmd is RootCommand.SetHome) platform.home = cmd.component
            Outcome.Ok("")
        }
        val settings = FakeSettingsRepository()
        val role = role(platform, root, settings)

        assertEquals(Outcome.Ok(Unit), role.enable())
        assertTrue(platform.aliasEnabled)
        assertEquals(listOf<RootCommand>(RootCommand.SetHome(pframe)), root.commands)
        assertEquals(launcher, settings.settings.value.system.previousHome)
        assertTrue(settings.settings.value.system.useAsHome)
        assertTrue(platform.opened.isEmpty())
        assertTrue(role.isHome())
    }

    @Test
    fun `resolver activity is not saved as previous Home`() = runTest {
        val platform = FakePlatform("android/com.android.internal.app.ResolverActivity")
        val root = FakeRoot(RootStatus.Granted) { cmd ->
            if (cmd is RootCommand.SetHome) platform.home = cmd.component
            Outcome.Ok("")
        }
        val settings = FakeSettingsRepository()
        role(platform, root, settings).enable()
        assertNull(settings.settings.value.system.previousHome)
    }

    @Test
    fun `failed check falls back to the chooser and saves useAsHome on next isHome`() = runTest {
        val platform = FakePlatform(launcher)
        val root = FakeRoot(RootStatus.Granted) { Outcome.Ok("") } // succeeds but changes nothing
        val settings = FakeSettingsRepository()
        val role = role(platform, root, settings)

        val result = role.enable()
        assertTrue(result is Outcome.Err)
        assertEquals(listOf(HOME_SETTINGS), platform.opened)
        assertFalse(settings.settings.value.system.useAsHome)
        assertEquals(launcher, settings.settings.value.system.previousHome)

        // Owner picks PFrame and "Always", then comes back.
        platform.home = pframe
        assertTrue(role.isHome())
        testScheduler.advanceUntilIdle()
        assertTrue(settings.settings.value.system.useAsHome)
    }

    @Test
    fun `enable without root opens the chooser`() = runTest {
        val platform = FakePlatform(launcher)
        val root = FakeRoot(RootStatus.Missing) { Outcome.Ok("") }
        val settings = FakeSettingsRepository()
        var left = 0
        val role = AndroidHomeRole(platform, root, settings, this) { left++ }

        assertEquals(Outcome.Err(Failure.RootUnavailable), role.enable())
        assertTrue(root.commands.isEmpty())
        assertTrue(platform.aliasEnabled)
        assertEquals(listOf(HOME_SETTINGS), platform.opened)
        assertEquals(1, left)
        assertFalse(settings.settings.value.system.useAsHome)
    }

    @Test
    fun `chooser falls back to Android Settings`() = runTest {
        val platform = FakePlatform(launcher).apply { availableActions = setOf(SETTINGS) }
        role(platform, FakeRoot(RootStatus.Missing) { Outcome.Ok("") }, FakeSettingsRepository()).openHomeChooser()
        assertEquals(listOf(SETTINGS), platform.opened)
    }

    @Test
    fun `disable with root restores the previous Home`() = runTest {
        val platform = FakePlatform(pframe).apply { aliasEnabled = true }
        val root = FakeRoot(RootStatus.Granted) { cmd ->
            if (cmd is RootCommand.RestoreHome) platform.home = cmd.component
            Outcome.Ok("")
        }
        val settings = FakeSettingsRepository(
            Settings().let { it.copy(system = it.system.copy(useAsHome = true, previousHome = launcher)) },
        )
        val role = role(platform, root, settings)

        assertEquals(Outcome.Ok(Unit), role.disable())
        assertEquals(listOf<RootCommand>(RootCommand.RestoreHome(launcher)), root.commands)
        assertFalse(platform.aliasEnabled)
        assertTrue(platform.opened.isEmpty())
        assertFalse(settings.settings.value.system.useAsHome)
        assertEquals(launcher, platform.home)
    }

    @Test
    fun `disable without root opens the chooser`() = runTest {
        val platform = FakePlatform(pframe).apply { aliasEnabled = true }
        val root = FakeRoot(RootStatus.Denied) { Outcome.Ok("") }
        val settings = FakeSettingsRepository(
            Settings().let { it.copy(system = it.system.copy(useAsHome = true, previousHome = launcher)) },
        )
        role(platform, root, settings).disable()
        assertFalse(platform.aliasEnabled)
        assertEquals(listOf(HOME_SETTINGS), platform.opened)
        assertFalse(settings.settings.value.system.useAsHome)
    }

    @Test
    fun `resolver detection`() {
        assertTrue(AndroidHomeRole.isResolver("android/com.android.internal.app.ResolverActivity"))
        assertTrue(AndroidHomeRole.isResolver("com.android.settings/.FallbackHome"))
        assertFalse(AndroidHomeRole.isResolver(launcher))
        assertTrue(AndroidHomeRole.isOwn(pframe))
        assertFalse(AndroidHomeRole.isOwn(launcher))
    }

    private companion object {
        const val HOME_SETTINGS = "android.settings.HOME_SETTINGS"
        const val SETTINGS = "android.settings.SETTINGS"
    }
}
