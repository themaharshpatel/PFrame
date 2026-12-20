package dev.maharshpatel.pframe.pickers

import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.MemoriesMode
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** F10 section 4 and 6: debounced live count. */
@OptIn(ExperimentalCoroutinesApi::class)
class MatchCounterTest {

    private val immich = FakeImmichRepository()
    private val base = Settings.Photos(useAllPhotos = false)

    @Test
    fun fiveFastChangesGiveOneCall() = runTest {
        val counter = MatchCounter(immich, backgroundScope)
        repeat(5) { i ->
            counter.update(base.copy(albumIds = setOf("album-$i")))
            advanceTimeBy(100)
        }
        assertTrue(counter.state.value.loading)
        assertEquals(0, immich.queries.size)
        advanceTimeBy(MatchCounter.DEBOUNCE_MS)
        runCurrent()
        assertEquals(1, immich.queries.size)
        assertEquals(listOf("album-4"), immich.queries.single().albumIds)
        assertEquals(MatchCountState(count = immich.photos.count { !it.isMemory }), counter.state.value)
    }

    @Test
    fun changeThatKeepsTheQueryDoesNotCountAgain() = runTest {
        val counter = MatchCounter(immich, backgroundScope)
        counter.update(base)
        advanceTimeBy(MatchCounter.DEBOUNCE_MS + 1)
        counter.update(base.copy(memories = MemoriesMode.First))
        advanceTimeBy(MatchCounter.DEBOUNCE_MS + 1)
        assertEquals(1, immich.queries.size)
        assertFalse(counter.state.value.loading)
    }

    @Test
    fun failureShowsRetryAndRetryCountsAgain() = runTest {
        val counter = MatchCounter(immich, backgroundScope)
        immich.failWith = Failure.Timeout
        counter.update(base)
        advanceTimeBy(MatchCounter.DEBOUNCE_MS + 1)
        assertTrue(counter.state.value.failed)
        assertFalse(counter.state.value.loading)

        immich.failWith = null
        counter.retry()
        assertTrue(counter.state.value.loading)
        advanceTimeBy(MatchCounter.DEBOUNCE_MS + 1)
        assertFalse(counter.state.value.failed)
        assertEquals(immich.photos.count { !it.isMemory }, counter.state.value.count)
    }

    @Test
    fun newerChangeCancelsARunningCount() = runTest {
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<PoolQuery>()
        val slow = object : dev.maharshpatel.pframe.core.contracts.ImmichRepository by immich {
            override suspend fun countMatches(query: PoolQuery): Outcome<Int> {
                calls += query
                if (calls.size == 1) gate.await()
                return Outcome.Ok(if (calls.size == 1) 1 else 2)
            }
        }
        val counter = MatchCounter(slow, backgroundScope)
        counter.update(base.copy(favoritesOnly = true))
        advanceTimeBy(MatchCounter.DEBOUNCE_MS + 1)
        assertEquals(1, calls.size)
        counter.update(base.copy(albumIds = setOf("a")))
        advanceTimeBy(MatchCounter.DEBOUNCE_MS + 1)
        gate.complete(Unit)
        runCurrent()
        assertEquals(2, calls.size)
        assertEquals(2, counter.state.value.count)
        assertFalse(counter.state.value.loading)
    }
}
