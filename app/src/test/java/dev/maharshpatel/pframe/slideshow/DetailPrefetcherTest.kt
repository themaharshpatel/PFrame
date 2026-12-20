package dev.maharshpatel.pframe.slideshow

import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoDetail
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Loads 20 ahead and loads again when 5 are left. */
class DetailPrefetcherTest {

    private class Counting(val fail: Boolean = false) : ImmichRepository by FakeImmichRepository() {
        val ids = mutableListOf<String>()
        override suspend fun detail(id: String): Outcome<PhotoDetail> {
            ids += id
            return if (fail) Outcome.Err(Failure.Timeout) else Outcome.Ok(PhotoDetail(id))
        }
    }

    private val refs = (0 until 100).map { landscape("p$it") }

    private fun upcoming(from: Int) = refs.drop(from).take(20)

    @Test
    fun loadsTheNext20ThenWaitsUntilFiveAreLeft() = runBlocking {
        val immich = Counting()
        val prefetcher = DetailPrefetcher(immich)
        assertEquals(20, prefetcher.topUp(upcoming(1), setOf("p0")))
        assertEquals((1..20).map { "p$it" }, immich.ids)

        // 14 more photos shown: 6 upcoming still have details, so nothing is loaded.
        for (shown in 1..14) {
            assertEquals(0, prefetcher.topUp(upcoming(shown + 1), setOf("p$shown")))
        }
        assertEquals(20, immich.ids.size)

        // The 15th leaves 5: the rest of the next 20 is loaded (15 new ones).
        assertEquals(15, prefetcher.topUp(upcoming(16), setOf("p15")))
        assertEquals((1..35).map { "p$it" }, immich.ids)
    }

    @Test
    fun stopsAtTheFirstFailure() = runBlocking {
        val immich = Counting(fail = true)
        val prefetcher = DetailPrefetcher(immich)
        assertEquals(1, prefetcher.topUp(upcoming(1), setOf("p0")))
        assertEquals(listOf("p1"), immich.ids)
        // Not remembered, so the next photo tries again.
        assertEquals(1, prefetcher.topUp(upcoming(2), setOf("p1")))
    }
}
