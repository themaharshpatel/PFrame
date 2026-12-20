package dev.maharshpatel.pframe.photos

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.PoolState
import dev.maharshpatel.pframe.system.AlarmSetter
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** Schedules the periodic pool refresh (SRC-10). */
interface RefreshScheduler {

    /**
     * Enqueues the unique periodic work [WorkManagerRefreshScheduler.WORK_NAME] every [hours].
     *
     * @param replace false at app start (`KEEP`); true when the owner changed the interval
     *   (`UPDATE`, so the new interval applies).
     */
    fun schedule(hours: Int, replace: Boolean)
}

/** [RefreshScheduler] with WorkManager: network constraint, unique name `pool-refresh`. */
class WorkManagerRefreshScheduler(private val context: Context) : RefreshScheduler {

    /** Enqueues [PoolRefreshWorker]; the first run is one interval from now. */
    override fun schedule(hours: Int, replace: Boolean) {
        val period = hours.coerceAtLeast(1).toLong()
        val request = PeriodicWorkRequestBuilder<PoolRefreshWorker>(period, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(period, TimeUnit.HOURS)
            .build()
        val policy = if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, policy, request)
        Log.i(TAG, "pool refresh every $period h ($policy)")
    }

    /** Companion with the work name. */
    companion object {
        /** Unique work name of the periodic refresh. */
        const val WORK_NAME = "pool-refresh"
        private const val TAG = "PoolRefresh"
    }
}

/**
 * Periodic pool rebuild (SRC-10). Built by [PhotosModule.createWorkerFactory] with the pool.
 * Retries when the build failed (WorkManager backoff); the old pool keeps serving.
 */
class PoolRefreshWorker(
    context: Context,
    params: WorkerParameters,
    private val pool: PhotoPool,
) : CoroutineWorker(context, params) {

    /** Rebuilds the pool. */
    override suspend fun doWork(): Result {
        pool.rebuild("periodic")
        return if (pool.state.value is PoolState.Failed) Result.retry() else Result.success()
    }
}

/** Wakes the app at 00:00:30 local time for the new day's memories (F03 section 3). */
interface MidnightAlarm {

    /** Sets the alarm for the first 00:00:30 after [now], replacing any earlier one. */
    fun scheduleAfter(now: ZonedDateTime)
}

/**
 * [MidnightAlarm] with an `RTC_WAKEUP` alarm through F11's [AlarmSetter]: exact when allowed
 * (always on the frame), else inexact, so on a phone without "Alarms & reminders" it may fire
 * a few minutes late (the in-app midnight coroutine still runs while the app is open).
 */
class AlarmManagerMidnightAlarm(private val context: Context, private val setter: AlarmSetter) : MidnightAlarm {

    /** Sets the alarm delivering to [MidnightReceiver]. */
    override fun scheduleAfter(now: ZonedDateTime) {
        val at = nextAlarmTime(now)
        val intent = Intent(context, MidnightReceiver::class.java)
        val pending = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        setter.set(KEY, AlarmManager.RTC_WAKEUP, at.toInstant().toEpochMilli(), pending)
    }

    /** Companion with the pure time rule. */
    companion object {
        private const val KEY = "midnight"

        /** The first local 00:00:30 after [now]. */
        fun nextAlarmTime(now: ZonedDateTime): ZonedDateTime {
            val today = now.toLocalDate().atTime(0, 0, 30).atZone(now.zone)
            return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(0, 0, 30).atZone(now.zone)
        }
    }
}
