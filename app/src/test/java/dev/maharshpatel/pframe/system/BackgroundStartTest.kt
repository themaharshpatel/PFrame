package dev.maharshpatel.pframe.system

import android.app.Application
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import dev.maharshpatel.pframe.app.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The frame-mode launch path starts `MainActivity` on Android 10 and on the newest SDK. */
@RunWith(RobolectricTestRunner::class)
class BackgroundStartTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Test
    @Config(sdk = [29, AlarmSetterTest.MAX_SDK])
    fun launchStartsMainActivity() {
        AppLauncher.startActivity(app)
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(MainActivity::class.java.name, started.component?.className)
        assertTrue(started.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    @Config(sdk = [29])
    fun noOptInOnTheFrame() {
        assertNull(BackgroundStart.creatorOptions())
        assertNull(BackgroundStart.senderOptions())
    }

    @Test
    @Config(sdk = [AlarmSetterTest.MAX_SDK])
    fun optInOnNewAndroid() {
        assertEquals(AlarmSetterTest.MAX_SDK, Build.VERSION.SDK_INT)
        assertNotNull(BackgroundStart.creatorOptions())
        assertNotNull(BackgroundStart.senderOptions())
    }
}
