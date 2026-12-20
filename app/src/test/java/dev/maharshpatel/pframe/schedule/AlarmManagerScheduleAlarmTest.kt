package dev.maharshpatel.pframe.schedule

import android.app.AlarmManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import dev.maharshpatel.pframe.system.AlarmSetter
import dev.maharshpatel.pframe.system.AndroidAlarmOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.ZoneId
import java.time.ZonedDateTime

/** The schedule alarm is one exact `RTC_WAKEUP` alarm to [ScheduleReceiver], replaced on each set. */
@RunWith(RobolectricTestRunner::class)
class AlarmManagerScheduleAlarmTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val shadow = shadowOf(app.getSystemService(AlarmManager::class.java))

    @Test
    fun setsReplacesAndCancels() {
        val alarm = AlarmManagerScheduleAlarm(app, AlarmSetter(AndroidAlarmOps(app)) { true })
        val first = ZonedDateTime.of(2026, 12, 21, 22, 0, 0, 0, ZoneId.of("Europe/London"))
        alarm.setAt(first)
        alarm.setAt(first.plusHours(9))

        assertEquals(1, shadow.scheduledAlarms.size)
        val scheduled = shadow.nextScheduledAlarm!!
        assertEquals(AlarmManager.RTC_WAKEUP, scheduled.type)
        assertEquals(first.plusHours(9).toInstant().toEpochMilli(), scheduled.triggerAtTime)
        val intent = shadowOf(scheduled.operation).savedIntent
        assertEquals(ScheduleReceiver::class.java.name, intent.component?.className)
        assertEquals(ScheduleReceiver.ACTION, intent.action)

        alarm.cancel()
        assertNull(shadow.nextScheduledAlarm)
    }
}
