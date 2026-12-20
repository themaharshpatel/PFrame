package dev.maharshpatel.pframe.slideshow

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.contracts.fakes.FakePhotoPool
import dev.maharshpatel.pframe.core.contracts.fakes.FakeScheduleService
import dev.maharshpatel.pframe.core.contracts.fakes.FakeScreenController
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.Transition
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.core.ui.PHONE_LANDSCAPE_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.PHONE_QUALIFIERS
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Rotation (activity recreation, phones and tablets, 2026-12-20) neither skips nor repeats a
 * photo: the same ViewModel keeps the photo on screen and the pool is not asked for another.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE_QUALIFIERS)
class SlideshowRotationTest {

    /** [FakePhotoPool] counting how often the slideshow takes a photo. */
    private class CountingPool(private val inner: FakePhotoPool) : PhotoPool by inner {
        var taken = 0

        override suspend fun next(): PhotoRef? = inner.next().also { taken++ }

        override suspend fun nextCached(): PhotoRef? = inner.nextCached()?.also { taken++ }
    }

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private var refs = (0 until 6).map { landscape("p$it") }
    private val fakePool by lazy { FakePhotoPool(refs) }
    private val pool by lazy { CountingPool(fakePool) }
    private val settings = FakeSettingsRepository(
        Settings(
            server = Settings.Server(url = "https://immich.test", apiKey = "test-key", isConfigured = true),
            slideshow = Settings.Slideshow(intervalSec = 10, transition = Transition.None),
        ),
    )
    private val immich = RecordingImmich(kotlinx.coroutines.test.TestScope())
    private val now = ZonedDateTime.of(2026, 12, 20, 9, 0, 0, 0, ZoneOffset.UTC)
    private val models = mutableListOf<SlideshowViewModel>()
    private val activities = mutableListOf<Activity>()

    private val factory = viewModelFactory {
        initializer {
            SlideshowViewModel(
                pool = pool,
                images = TestImages { w, h -> ImageBitmap(w, h) },
                immich = immich,
                settingsRepository = settings,
                screen = FakeScreenController(),
                schedule = FakeScheduleService(),
                recovery = OfflineRecovery(pool, immich, settings, FakeAppClock()),
                networkAvailable = emptyFlow(),
            )
        }
    }

    /** Puts the slideshow into every [ComponentActivity] created, as `MainActivity` does in `onCreate`. */
    private val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            activities += activity
            (activity as ComponentActivity).setContent {
                PFrameTheme {
                    val vm: SlideshowViewModel = viewModel(factory = factory)
                    if (models.lastOrNull() !== vm) models += vm
                    SlideshowRunner(vm, Settings(), now, weather = null, onOpenSettings = {})
                }
            }
        }

        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    @After
    fun tearDown() = app.unregisterActivityLifecycleCallbacks(callbacks)

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun rotationKeepsThePhotoAndDoesNotAdvanceThePool() {
        app.registerActivityLifecycleCallbacks(callbacks)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        idle()
        val vm = models.single()
        assertEquals(listOf("p0"), vm.state.value.ids)
        assertEquals(listOf("p0"), fakePool.shown)
        assertEquals(1, pool.taken)

        // Half an interval later the phone is turned on its side.
        shadowOf(Looper.getMainLooper()).idleFor(5, TimeUnit.SECONDS)
        RuntimeEnvironment.setQualifiers(PHONE_LANDSCAPE_QUALIFIERS)
        controller.recreate()
        idle()

        assertEquals(2, activities.size)
        assertNotSame(activities[0], activities[1])
        assertSame("the ViewModel survives the rotation", vm, models.last())
        assertEquals(listOf("p0"), vm.state.value.ids)
        assertEquals(listOf("p0"), fakePool.shown)
        assertEquals("no photo taken from the pool", 1, pool.taken)

        // And back upright: still the same photo.
        RuntimeEnvironment.setQualifiers(PHONE_QUALIFIERS)
        controller.recreate()
        idle()
        assertEquals(listOf("p0"), vm.state.value.ids)
        assertEquals(1, pool.taken)

        // The loop runs again in the new activity: the next photo after one interval.
        shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)
        assertEquals(listOf("p1"), vm.state.value.ids)
        assertEquals(listOf("p0", "p1"), fakePool.shown)
        assertEquals(2, pool.taken)
        controller.pause().stop().destroy()
    }

    @Test
    fun portraitWindowShowsTheFirstPortraitAlone() {
        // Split view would pair p0 and p1 on a landscape screen; upright it is off from the first photo.
        refs = listOf(portrait("p0"), portrait("p1"), portrait("p2"))
        app.registerActivityLifecycleCallbacks(callbacks)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        idle()
        val vm = models.single()
        assertTrue(vm.state.value.current is Frame.Single)
        assertEquals(listOf("p0"), fakePool.shown)
        controller.pause().stop().destroy()
    }
}
