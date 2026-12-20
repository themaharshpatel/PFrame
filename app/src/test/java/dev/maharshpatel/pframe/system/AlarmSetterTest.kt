package dev.maharshpatel.pframe.system

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import dev.maharshpatel.pframe.photos.AlarmManagerMidnightAlarm
import dev.maharshpatel.pframe.photos.MidnightReceiver
import dev.maharshpatel.pframe.schedule.AlarmManagerScheduleAlarm
import dev.maharshpatel.pframe.schedule.ScheduleReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Exact or inexact alarms by permission (F03, F11, F12; phones and tablets, 2026-12-20), on
 * the frame's Android 10 and on the newest SDK Robolectric 4.18.1 runs.
 */
@RunWith(RobolectricTestRunner::class)
class AlarmSetterTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val alarmManager = app.getSystemService(AlarmManager::class.java)
    private val shadow = shadowOf(alarmManager)

    /** The platform allows exact alarms unless a test denies them. */
    @Before
    fun allowPlatform() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    @After
    fun tearDown() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun operation(code: Int = 0): PendingIntent = PendingIntent.getBroadcast(
        app,
        code,
        Intent(app, LaunchReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun ShadowAlarmManager.ScheduledAlarm.isExact() = windowLengthMs == ShadowAlarmManager.WINDOW_EXACT

    /** Denies exact alarms at the platform level where Android has that permission. */
    private fun denyPlatform() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ShadowAlarmManager.setCanScheduleExactAlarms(false)
    }

    @Test
    @Config(sdk = [29])
    fun frameAlwaysExact29() {
        val setter = AlarmSetter(AndroidAlarmOps(app)) { true }
        assertTrue(setter.set("k", AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 60_000, operation()))
        assertTrue(shadow.scheduledAlarms.single().isExact())
        assertTrue(shadow.scheduledAlarms.single().isAllowWhileIdle)
    }

    @Test
    @Config(sdk = [29, MAX_SDK])
    fun exactWhenAllowed() {
        val setter = AlarmSetter(AndroidAlarmOps(app)) { true }
        assertTrue(setter.set("k", AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 60_000, operation()))
        assertTrue(shadow.scheduledAlarms.single().isExact())
    }

    @Test
    @Config(sdk = [29, MAX_SDK])
    fun inexactWhenDeviceModeSaysNo() {
        val setter = AlarmSetter(AndroidAlarmOps(app)) { false }
        assertFalse(setter.set("k", AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 60_000, operation()))
        val alarm = shadow.scheduledAlarms.single()
        assertFalse(alarm.isExact())
        assertTrue(alarm.isAllowWhileIdle)
        assertEquals(setOf("k"), setter.inexactKeys())
    }

    @Test
    @Config(sdk = [MAX_SDK])
    fun inexactWhenThePlatformDenies() {
        denyPlatform()
        val setter = AlarmSetter(AndroidAlarmOps(app)) { true }
        assertFalse(setter.set("k", AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 30_000, operation()))
        assertFalse(shadow.scheduledAlarms.single().isExact())
    }

    @Test
    @Config(sdk = [29, MAX_SDK])
    fun neverThrows() {
        var inexact = 0
        val throwing = object : AlarmOps {
            override fun canScheduleExact() = true
            override fun setExact(type: Int, triggerAtMs: Long, operation: PendingIntent) = throw SecurityException("denied")
            override fun setInexact(type: Int, triggerAtMs: Long, operation: PendingIntent) {
                inexact++
            }
            override fun cancel(operation: PendingIntent) = throw SecurityException("denied")
            override fun now(type: Int) = 0L
        }
        val setter = AlarmSetter(throwing) { true }
        assertFalse(setter.set("k", AlarmManager.RTC_WAKEUP, 1_000, operation()))
        assertEquals(1, inexact)
        setter.cancel("k", operation())

        val brokenCheck = object : AlarmOps by throwing {
            override fun canScheduleExact(): Boolean = throw IllegalStateException("no service")
        }
        assertFalse(AlarmSetter(brokenCheck) { true }.set("k", AlarmManager.RTC_WAKEUP, 1_000, operation()))
        assertEquals(2, inexact)
    }

    @Test
    @Config(sdk = [29, MAX_SDK])
    fun reschedulesPendingAlarmsAsExactOnGrant() {
        var allowed = false
        val setter = AlarmSetter(AndroidAlarmOps(app)) { allowed }
        val future = System.currentTimeMillis() + 3_600_000
        setter.set("future", AlarmManager.RTC_WAKEUP, future, operation(1))
        setter.set("past", AlarmManager.RTC_WAKEUP, System.currentTimeMillis() - 1_000, operation(2))
        setter.set("cancelled", AlarmManager.RTC_WAKEUP, future, operation(3))
        setter.cancel("cancelled", operation(3))
        assertTrue(shadow.scheduledAlarms.none { it.isExact() })

        allowed = true
        assertEquals(1, setter.rescheduleAll())
        val again = shadow.scheduledAlarms.single { it.operation == operation(1) }
        assertTrue(again.isExact())
        assertEquals(future, again.triggerAtTime)
        assertTrue(setter.inexactKeys().isEmpty())
        // Still pending, so set again (harmless) by a second grant event.
        assertEquals(1, setter.rescheduleAll())
    }

    @Test
    @Config(sdk = [29, MAX_SDK])
    fun permissionGrantedWhileRunningReschedules() = runTest {
        var allowed = false
        val setter = AlarmSetter(AndroidAlarmOps(app)) { allowed }
        setter.set("k", AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 3_600_000, operation())
        val flow = MutableStateFlow(false)
        SystemModule.rescheduleWhenExactAllowed(backgroundScope, flow) { setter }
        runCurrent()
        assertFalse(shadow.scheduledAlarms.single().isExact())

        allowed = true
        flow.value = true
        runCurrent()
        assertTrue(shadow.scheduledAlarms.single().isExact())
    }

    @Test
    @Config(sdk = [29, MAX_SDK])
    fun theThreeAlarmsFollowThePermission() {
        for (allowed in listOf(true, false)) {
            shadow.scheduledAlarms.toList().forEach { alarmManager.cancel(it.operation!!) }
            val setter = AlarmSetter(AndroidAlarmOps(app)) { allowed }
            AlarmManagerLaunchAlarms(app, setter).set(LaunchReason.Heartbeat, 30_000)
            val now = ZonedDateTime.now(ZoneId.of("Europe/London"))
            AlarmManagerScheduleAlarm(app, setter).setAt(now.plusHours(2))
            AlarmManagerMidnightAlarm(app, setter).scheduleAfter(now)

            val alarms = shadow.scheduledAlarms
            assertEquals(3, alarms.size)
            assertTrue("allowed=$allowed", alarms.all { it.isExact() == allowed && it.isAllowWhileIdle })
            val receivers = alarms.map { shadowOf(it.operation).savedIntent.component?.className }.toSet()
            assertEquals(
                setOf(LaunchReceiver::class.java.name, ScheduleReceiver::class.java.name, MidnightReceiver::class.java.name),
                receivers,
            )
        }
    }

    /** SDK levels. */
    companion object {
        /** Highest SDK Robolectric 4.18.1 runs (37, the target SDK). */
        const val MAX_SDK = 37
    }
}
