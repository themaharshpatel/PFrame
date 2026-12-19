package dev.maharshpatel.pframe.system

import org.junit.Assert.assertEquals
import org.junit.Test

class BootActionTest {

    @Test
    fun `autostart off does nothing`() {
        assertEquals(BootAction.None, bootAction(startOnBoot = false, isHome = false, delaySec = 5))
    }

    @Test
    fun `Home app does nothing because Android opens it`() {
        assertEquals(BootAction.None, bootAction(startOnBoot = true, isHome = true, delaySec = 5))
    }

    @Test
    fun `delay 0 starts at once`() {
        assertEquals(BootAction.StartNow, bootAction(startOnBoot = true, isHome = false, delaySec = 0))
    }

    @Test
    fun `delay schedules the start`() {
        assertEquals(BootAction.StartAfter(5), bootAction(startOnBoot = true, isHome = false, delaySec = 5))
        assertEquals(BootAction.StartAfter(30), bootAction(startOnBoot = true, isHome = false, delaySec = 30))
    }

    @Test
    fun `delay is clamped to 0 to 60`() {
        assertEquals(BootAction.StartAfter(60), bootAction(startOnBoot = true, isHome = false, delaySec = 600))
        assertEquals(BootAction.StartNow, bootAction(startOnBoot = true, isHome = false, delaySec = -3))
    }
}
