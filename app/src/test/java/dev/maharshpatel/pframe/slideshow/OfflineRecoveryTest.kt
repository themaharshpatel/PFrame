package dev.maharshpatel.pframe.slideshow

import org.junit.Assert.assertEquals
import org.junit.Test

/** F05 section 7: the backoff schedule. */
class OfflineRecoveryTest {

    @Test
    fun backoffIsFiveTenTwentyFortyThenSixty() {
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L, 60_000L, 60_000L), (0..6).map(OfflineRecovery::backoffMs))
    }
}
