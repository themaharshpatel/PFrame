package dev.maharshpatel.pframe.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {

    @Test
    fun comparesMajorThenMinorThenPatch() {
        assertTrue(SemVer(3, 4, 2) > SemVer(3, 4, 0))
        assertTrue(SemVer(3, 4, 0) < SemVer(3, 5, 0))
        assertTrue(SemVer(4, 0, 0) > SemVer(3, 99, 99))
        assertTrue(SemVer(2, 9, 9) < SemVer.MIN_IMMICH)
        assertEquals(0, SemVer(3, 4, 0).compareTo(SemVer.MIN_IMMICH))
        assertEquals(
            listOf(SemVer(1, 0, 0), SemVer(1, 0, 10), SemVer(1, 2, 0), SemVer(10, 0, 0)),
            listOf(SemVer(10, 0, 0), SemVer(1, 2, 0), SemVer(1, 0, 10), SemVer(1, 0, 0)).sorted(),
        )
    }

    @Test
    fun parsesAndPrints() {
        assertEquals(SemVer(3, 4, 2), SemVer.parse("3.4.2"))
        assertEquals(SemVer(3, 4, 2), SemVer.parse("v3.4.2"))
        assertEquals(SemVer(3, 4, 0), SemVer.parse("3.4"))
        assertEquals(SemVer(3, 4, 2), SemVer.parse("3.4.2-rc.1"))
        assertNull(SemVer.parse("abc"))
        assertNull(SemVer.parse("1.2.3.4"))
        assertNull(SemVer.parse(""))
        assertEquals("3.4.2", SemVer(3, 4, 2).toString())
    }
}
