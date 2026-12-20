package dev.maharshpatel.pframe.photos

import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.MemoriesMode
import dev.maharshpatel.pframe.core.model.PhotoOrder
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolState
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId
import java.time.ZonedDateTime

/** F03 section 7 against an in-memory Room database. */
@RunWith(RobolectricTestRunner::class)
class RoomPhotoPoolTest {

    private var harness: PoolHarness? = null

    private fun TestScope.harness(settings: Settings = configuredSettings(), start: ZonedDateTime? = null): PoolHarness =
        (if (start != null) PoolHarness(this, settings, dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock(start)) else PoolHarness(this, settings))
            .also { harness = it }

    @After
    fun tearDown() {
        harness?.db?.close()
    }

    // ---- Building ----

    @Test
    fun `rebuild loads 2500 assets over 3 pages and replaces the generation`() = runTest {
        val h = harness()
        h.immich.photos = photos(2500)
        h.pool.rebuild("test")
        val first = h.pool.state.value as PoolState.Ready
        assertEquals(2500, first.count)
        val dao = h.db.poolDao()
        val gen1 = dao.meta()!!.generation

        h.immich.photos = photos(1200, prefix = "n")
        h.clock.advanceBy(java.time.Duration.ofMinutes(1))
        h.pool.rebuild("again")
        val meta = dao.meta()!!
        assertEquals(gen1 + 1, meta.generation)
        assertEquals(1200, (h.pool.state.value as PoolState.Ready).count)
        assertEquals(0, dao.countNormal(gen1))
        assertEquals(1200, dao.countNormal(meta.generation))
        assertTrue(h.pool.peekNext(50).all { it.id.startsWith("n") })
    }

    @Test
    fun `rebuild failure on page 2 keeps the old pool`() = runTest {
        val h = harness()
        h.immich.photos = photos(2500)
        h.pool.rebuild("first")
        val dao = h.db.poolDao()
        val gen1 = dao.meta()!!.generation

        h.immich.photos = photos(2500, prefix = "n")
        h.immich.failAtCursor = "1000"
        h.pool.rebuild("fails")
        assertEquals(PoolState.Failed(Failure.Unreachable(null), 2500), h.pool.state.value)
        assertEquals(gen1, dao.meta()!!.generation)
        assertEquals(2500, dao.countNormal(gen1))
        assertEquals(0, dao.countNormal(gen1 + 1))
        assertTrue(h.pool.next()!!.id.startsWith("p"))
    }

    @Test
    fun `no matches gives Empty and next returns null`() = runTest {
        val h = harness()
        h.pool.rebuild("empty")
        assertEquals(PoolState.Empty, h.pool.state.value)
        assertNull(h.pool.next())
    }

    @Test
    fun `newest first orders by taken time`() = runTest {
        val h = harness(configuredSettings(Settings.Photos(order = PhotoOrder.NewestFirst)))
        h.immich.photos = photos(20).shuffled(java.util.Random(1))
        h.pool.rebuild("test")
        assertEquals((19 downTo 0).map { "p$it" }, h.take(20).map { it.id })
    }

    // ---- Choosing ----

    @Test
    fun `next returns each id once per cycle, then a new cycle avoids the last 10 shown`() = runTest {
        val h = harness()
        h.immich.photos = photos(25)
        h.pool.rebuild("test")
        val cycle1 = h.take(25).map { it.id }
        assertEquals(25, cycle1.toSet().size)
        val lastTen = cycle1.takeLast(10).toSet()

        val cycle2 = h.take(25).map { it.id }
        assertEquals(25, cycle2.toSet().size)
        assertTrue(cycle2.take(10).none { it in lastTen })
        assertEquals(1, h.db.poolDao().meta()!!.cycle)
    }

    @Test
    fun `next does not advance until markShown`() = runTest {
        val h = harness()
        h.immich.photos = photos(5)
        h.pool.rebuild("test")
        val a = h.pool.next()
        assertEquals(a, h.pool.next())
        assertEquals(a, h.pool.peekNext(3).first())
        h.pool.markShown(a!!.id)
        assertFalse(h.pool.next() == a)
    }

    @Test
    fun `previous then next returns the same sequence`() = runTest {
        val h = harness()
        h.immich.photos = photos(20)
        h.pool.rebuild("test")
        val shown = h.take(5)
        assertEquals(shown[3], h.pool.previous())
        assertEquals(shown[2], h.pool.previous())
        assertEquals(listOf(shown[3], shown[4]), h.pool.peekNext(2).take(2))
        assertEquals(shown[3], h.take())
        assertEquals(shown[4], h.take())
        val fresh = h.take()!!
        assertTrue(fresh !in shown)
        assertEquals(fresh, h.pool.previous().let { h.pool.next() })
    }

    @Test
    fun `previous at the start of the back stack returns null`() = runTest {
        val h = harness()
        h.immich.photos = photos(5)
        h.pool.rebuild("test")
        assertNull(h.pool.previous())
        h.take()
        assertNull(h.pool.previous())
    }

    @Test
    fun `drop removes the photo`() = runTest {
        val h = harness()
        h.immich.photos = photos(5)
        h.pool.rebuild("test")
        val a = h.pool.next()!!
        h.pool.drop(a.id)
        assertFalse(h.pool.next() == a)
        assertEquals(4, (h.pool.state.value as PoolState.Ready).count)
        assertTrue(h.take(4).none { it.id == a.id })
    }

    // ---- Memories ----

    private val memory1 = PhotoRef("m1", 3000, 4000, java.time.LocalDateTime.of(2016, 12, 19, 10, 0))
    private val memory2 = PhotoRef("m2", 3000, 4000, java.time.LocalDateTime.of(2018, 12, 19, 10, 0))
    private val memory3 = PhotoRef("m3", 3000, 4000, java.time.LocalDateTime.of(2019, 12, 19, 10, 0))

    @Test
    fun `memories are added only for today and excluded ids are skipped`() = runTest {
        val h = harness(configuredSettings(Settings.Photos(excludedAlbumIds = setOf("hidden"), excludedPersonIds = setOf("ex"))))
        h.immich.photos = photos(10)
        h.immich.albumAssets["hidden"] = listOf("m2")
        h.immich.personAssets["ex"] = listOf("m3")
        h.immich.memories[h.today] = listOf(memory1, memory2, memory3)
        h.immich.memories[h.today.plusDays(1)] = listOf(PhotoRef("tomorrow", 1, 1))
        h.pool.rebuild("test")

        assertEquals(listOf(h.today), h.immich.memoryCalls.distinct())
        val rows = h.db.poolDao().allMemories()
        assertEquals(listOf("mem:m1"), rows.map { it.id })
        assertEquals(h.today.toString(), rows.single().memoryDate)
        assertEquals(setOf("m2", "m3"), h.db.poolDao().excludedIds().toSet())
    }

    @Test
    fun `memories failure keeps none for today and retries with backoff`() = runTest {
        val h = harness(configuredSettings(Settings.Photos(memories = MemoriesMode.First)))
        h.immich.photos = photos(5)
        h.immich.memories[h.today] = listOf(memory1)
        h.immich.memoriesFail = true
        h.pool.rebuild("test")
        assertTrue(h.db.poolDao().allMemories().isEmpty())
        assertFalse(h.pool.next()!!.isMemory)

        val calls = h.immich.memoryCalls.size
        advanceTimeBy(59_000)
        assertEquals(calls, h.immich.memoryCalls.size)
        advanceTimeBy(2_000)
        assertEquals(calls + 1, h.immich.memoryCalls.size)
        h.immich.memoriesFail = false
        advanceTimeBy(5 * 60_000L)
        assertEquals(calls + 2, h.immich.memoryCalls.size)
        assertTrue(h.pool.next()!!.isMemory)
        advanceTimeBy(120 * 60_000L)
        assertEquals(calls + 2, h.immich.memoryCalls.size)
    }

    @Test
    fun `MixIn shows each memory once among normal photos`() = runTest {
        val h = harness()
        h.immich.photos = photos(30)
        h.immich.memories[h.today] = listOf(memory1, memory2)
        h.pool.rebuild("test")
        val cycle = h.take(32)
        assertEquals(32, cycle.map { it.id }.toSet().size)
        assertEquals(listOf("m1", "m2"), cycle.filter { it.isMemory }.map { it.id }.sorted())
        assertEquals(30, cycle.count { !it.isMemory })
    }

    @Test
    fun `First shows only memories and repeats them`() = runTest {
        val h = harness(configuredSettings(Settings.Photos(memories = MemoriesMode.First)))
        h.immich.photos = photos(30)
        h.immich.memories[h.today] = listOf(memory1, memory2, memory3)
        h.pool.rebuild("test")
        val shown = h.take(9)
        assertTrue(shown.all { it.isMemory })
        assertEquals(setOf("m1", "m2", "m3"), shown.take(3).map { it.id }.toSet())
        assertEquals(setOf("m1", "m2", "m3"), shown.drop(3).take(3).map { it.id }.toSet())
        assertEquals(3, shown.count { it.id == "m1" })
    }

    @Test
    fun `First on a day without memories uses the pool`() = runTest {
        val h = harness(configuredSettings(Settings.Photos(memories = MemoriesMode.First)))
        h.immich.photos = photos(30)
        h.pool.rebuild("test")
        assertTrue(h.take(5).none { it.isMemory })
    }

    @Test
    fun `Off deletes memory rows`() = runTest {
        val h = harness()
        h.immich.photos = photos(10)
        h.immich.memories[h.today] = listOf(memory1)
        h.pool.rebuild("test")
        assertEquals(1, h.db.poolDao().allMemories().size)
        h.settings.update { it.copy(photos = it.photos.copy(memories = MemoriesMode.Off)) }
        h.pool.refreshMemories()
        assertTrue(h.db.poolDao().allMemories().isEmpty())
        assertTrue(h.take(10).none { it.isMemory })
    }

    @Test
    fun `a photo that is both normal and a memory shows once that day`() = runTest {
        val h = harness()
        h.immich.photos = photos(20)
        h.immich.memories[h.today] = listOf(PhotoRef("p5", 4000, 3000))
        h.pool.rebuild("test")
        val cycle = h.take(20)
        assertEquals(20, cycle.map { it.id }.toSet().size)
        assertEquals(1, cycle.count { it.id == "p5" })
        assertTrue(cycle.single { it.id == "p5" }.isMemory)
        assertTrue(h.pool.peekNext(50).none { it.id == "p5" })
    }

    @Test
    fun `crossing midnight replaces yesterday's memories once`() = runTest {
        val zone = ZoneId.of("Europe/Lisbon")
        val h = harness(start = ZonedDateTime.of(2026, 12, 19, 23, 58, 0, 0, zone))
        val day1 = h.today
        val day2 = day1.plusDays(1)
        h.immich.photos = photos(10)
        h.immich.memories[day1] = listOf(memory1)
        h.immich.memories[day2] = listOf(memory2, memory3)
        h.pool.rebuild("test")
        h.pool.start()
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(listOf("mem:m1"), h.db.poolDao().allMemories().map { it.id })
        assertEquals(0, h.immich.memoryCalls.count { it == day2 })

        h.clock.set(ZonedDateTime.of(2026, 12, 20, 0, 0, 0, 0, zone))
        runCurrent()
        h.clock.set(ZonedDateTime.of(2026, 12, 20, 0, 0, 30, 0, zone))
        runCurrent()
        h.pool.onMidnightAlarm()
        h.clock.set(ZonedDateTime.of(2026, 12, 20, 0, 1, 0, 0, zone))
        runCurrent()

        assertEquals(1, h.immich.memoryCalls.count { it == day2 })
        assertEquals(setOf("mem:m2", "mem:m3"), h.db.poolDao().allMemories().map { it.id }.toSet())
        assertTrue(h.db.poolDao().allMemories().all { it.memoryDate == day2.toString() })
        assertTrue(h.scheduling.alarms.size >= 2)
    }

    // ---- Triggers ----

    @Test
    fun `start builds an empty pool once after the debounce`() = runTest {
        val h = harness()
        h.immich.photos = photos(10)
        h.pool.start()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(0, h.immich.poolBuilds)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(1, h.immich.poolBuilds)
        assertEquals(listOf(12 to false), h.scheduling.schedules)
    }

    @Test
    fun `query hash change triggers one rebuild after debounce, other changes none`() = runTest {
        val h = harness()
        h.immich.photos = photos(10)
        h.pool.rebuild("first")
        h.pool.start()
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(1, h.immich.poolBuilds)

        h.settings.update { it.copy(photos = it.photos.copy(includeArchived = true)) }
        advanceTimeBy(500)
        h.settings.update { it.copy(photos = it.photos.copy(minRating = 3)) }
        advanceTimeBy(1_900)
        runCurrent()
        assertEquals(1, h.immich.poolBuilds)
        advanceTimeBy(200)
        runCurrent()
        assertEquals(2, h.immich.poolBuilds)

        h.settings.update { it.copy(slideshow = it.slideshow.copy(intervalSec = 60)) }
        h.settings.update { it.copy(photos = it.photos.copy(refreshHours = 24)) }
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(2, h.immich.poolBuilds)
        assertEquals(24 to true, h.scheduling.schedules.last())
    }

    @Test
    fun `query hash ignores memories and refresh hours but not order`() {
        val base = Settings.Photos()
        assertEquals(RoomPhotoPool.queryHash(base), RoomPhotoPool.queryHash(base.copy(memories = MemoriesMode.Off, refreshHours = 6)))
        assertFalse(RoomPhotoPool.queryHash(base) == RoomPhotoPool.queryHash(base.copy(order = PhotoOrder.NewestFirst)))
        assertFalse(RoomPhotoPool.queryHash(base) == RoomPhotoPool.queryHash(base.copy(minRating = 3)))
    }

    @Test
    fun `a rebuild while building is dropped`() = runTest {
        val h = harness()
        h.immich.photos = photos(10)
        val a = async { h.pool.rebuild("one") }
        val b = async { h.pool.rebuild("two") }
        a.await()
        b.await()
        assertEquals(1, h.immich.poolBuilds)
    }

    // ---- Offline ----

    private suspend fun PoolHarness.goOffline() {
        immich.inner.failWith = Failure.Unreachable(null)
        immich.inner.albums()
        immich.inner.failWith = null
    }

    @Test
    fun `offline returns only cached photos`() = runTest {
        val h = harness()
        h.immich.photos = photos(50)
        h.pool.rebuild("test")
        h.goOffline()
        runCurrent()
        assertTrue(h.pool.offlineMode.value)
        h.images.cached += setOf("p3", "p17", "p41")
        val shown = h.take(3).map { it.id }
        assertEquals(setOf("p3", "p17", "p41"), shown.toSet())
        assertTrue(h.pool.peekNext(5).all { it.id in h.images.cached })
    }

    @Test
    fun `offline with an empty cache returns null`() = runTest {
        val h = harness()
        h.immich.photos = photos(50)
        h.pool.rebuild("test")
        h.goOffline()
        runCurrent()
        assertNull(h.pool.next())
        assertTrue(h.pool.peekNext(3).isEmpty())
    }

    @Test
    fun `nextCached returns the first cached unshown photo in order, or null`() = runTest {
        val h = harness()
        h.immich.photos = photos(50)
        h.pool.rebuild("test")
        runCurrent()
        assertNull(h.pool.nextCached())
        val order = h.pool.peekNext(50).map { it.id }
        h.images.cached += setOf(order[7], order[30])
        assertEquals(order[7], h.pool.nextCached()?.id)
        h.pool.markShown(order[7])
        assertEquals(order[30], h.pool.nextCached()?.id)
    }

    @Test
    fun `offline clears after the next successful call`() = runTest {
        val h = harness()
        h.goOffline()
        runCurrent()
        assertTrue(h.pool.offlineMode.value)
        h.immich.inner.albums()
        runCurrent()
        assertFalse(h.pool.offlineMode.value)
    }
}
