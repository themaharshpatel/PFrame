package dev.maharshpatel.pframe.system

import android.content.pm.ActivityInfo
import dev.maharshpatel.pframe.app.orientationFor
import dev.maharshpatel.pframe.core.model.FrameMode
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Frame mode and the exact alarm permission (phones and tablets, 2026-12-20). */
@OptIn(ExperimentalCoroutinesApi::class)
class DeviceModeTest {

    private class MemoryLastRoot(override var last: RootStatus = RootStatus.Unknown) : LastRootStore

    private fun settings(mode: FrameMode) = Settings(system = Settings.System(frameMode = mode))

    @Test
    fun frameModeTable() {
        for (root in RootStatus.entries) {
            assertTrue(FrameMode.On.isActive(root))
            assertFalse(FrameMode.Off.isActive(root))
            assertEquals(root == RootStatus.Granted, FrameMode.Auto.isActive(root))
        }
    }

    @Test
    fun autoFollowsRootAndSavesTheProbeResult() = runTest(UnconfinedTestDispatcher()) {
        val settings = MutableStateFlow(settings(FrameMode.Auto))
        val root = MutableStateFlow(RootStatus.Unknown)
        val store = MemoryLastRoot()
        val mode = AndroidDeviceMode(backgroundScope, settings, root, store) { true }
        assertFalse(mode.frameModeActive.value)
        root.value = RootStatus.Granted
        assertTrue(mode.frameModeActive.value)
        assertEquals(RootStatus.Granted, store.last)
        settings.value = settings(FrameMode.Off)
        assertFalse(mode.frameModeActive.value)
    }

    @Test
    fun beforeTheProbeAutoUsesTheSavedResult() = runTest(UnconfinedTestDispatcher()) {
        val mode = AndroidDeviceMode(
            backgroundScope,
            MutableStateFlow(settings(FrameMode.Auto)),
            MutableStateFlow(RootStatus.Unknown),
            MemoryLastRoot(RootStatus.Granted),
        ) { true }
        assertTrue(mode.frameModeActive.value)
    }

    @Test
    fun aDeniedProbeTurnsAutoOff() = runTest(UnconfinedTestDispatcher()) {
        val root = MutableStateFlow(RootStatus.Unknown)
        val store = MemoryLastRoot(RootStatus.Granted)
        val mode = AndroidDeviceMode(backgroundScope, MutableStateFlow(settings(FrameMode.Auto)), root, store) { true }
        root.value = RootStatus.Denied
        assertFalse(mode.frameModeActive.value)
        assertEquals(RootStatus.Denied, store.last)
    }

    @Test
    fun refreshReadsTheExactAlarmPermissionAgain() = runTest(UnconfinedTestDispatcher()) {
        var allowed = false
        val mode = AndroidDeviceMode(
            backgroundScope,
            MutableStateFlow(settings(FrameMode.Off)),
            MutableStateFlow(RootStatus.Missing),
            MemoryLastRoot(),
        ) { allowed }
        assertFalse(mode.exactAlarmsAllowed.value)
        allowed = true
        assertFalse(mode.exactAlarmsAllowed.value)
        mode.refresh()
        assertTrue(mode.exactAlarmsAllowed.value)
    }

    @Test
    fun orientationIsLockedOnlyInFrameMode() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, orientationFor(true))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, orientationFor(false))
    }
}
