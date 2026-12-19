package dev.maharshpatel.pframe.photos

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import dev.maharshpatel.pframe.core.contracts.fakes.FakePhotoPool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Periodic refresh worker and midnight alarm (F03 sections 2 and 3). */
@RunWith(RobolectricTestRunner::class)
class SchedulingTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private fun infos(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.WORK_NAME).get()

    @Test
    fun `worker is enqueued with KEEP and a network constraint`() {
        val scheduler = WorkManagerRefreshScheduler(context)
        scheduler.schedule(12, replace = false)
        val first = infos().single()
        assertEquals(NetworkType.CONNECTED, first.constraints.requiredNetworkType)
        assertEquals(TimeUnit.HOURS.toMillis(12), first.periodicityInfo!!.repeatIntervalMillis)

        // KEEP: a second enqueue at start does not replace the work.
        scheduler.schedule(6, replace = false)
        val second = infos().single()
        assertEquals(first.id, second.id)
        assertEquals(TimeUnit.HOURS.toMillis(12), second.periodicityInfo!!.repeatIntervalMillis)

        // A changed interval updates it.
        scheduler.schedule(24, replace = true)
        assertEquals(TimeUnit.HOURS.toMillis(24), infos().single().periodicityInfo!!.repeatIntervalMillis)
    }

    @Test
    fun `worker factory builds the refresh worker, which rebuilds the pool`() = runBlocking {
        val pool = FakePhotoPool()
        val factory = PhotosModule.createWorkerFactory { pool }
        val worker = TestListenableWorkerBuilder<PoolRefreshWorker>(context).setWorkerFactory(factory).build()
        assertTrue(worker is PoolRefreshWorker)
        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(listOf("periodic"), pool.rebuilds)
    }

    @Test
    fun `midnight alarm is the next 00_00_30`() {
        val zone = ZoneId.of("Europe/Lisbon")
        assertEquals(
            ZonedDateTime.of(2026, 12, 20, 0, 0, 30, 0, zone),
            AlarmManagerMidnightAlarm.nextAlarmTime(ZonedDateTime.of(2026, 12, 19, 9, 0, 0, 0, zone)),
        )
        assertEquals(
            ZonedDateTime.of(2026, 12, 20, 0, 0, 30, 0, zone),
            AlarmManagerMidnightAlarm.nextAlarmTime(ZonedDateTime.of(2026, 12, 20, 0, 0, 10, 0, zone)),
        )
        assertEquals(
            ZonedDateTime.of(2026, 12, 21, 0, 0, 30, 0, zone),
            AlarmManagerMidnightAlarm.nextAlarmTime(ZonedDateTime.of(2026, 12, 20, 0, 0, 30, 0, zone)),
        )
    }
}
