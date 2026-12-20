package dev.maharshpatel.pframe.images

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.request.CachePolicy
import coil3.size.Size
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.FRAME_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.PHONE_LANDSCAPE_QUALIFIERS
import dev.maharshpatel.pframe.core.ui.PHONE_QUALIFIERS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDisplay

/**
 * The sharp request is sized to the screen in the current orientation (phones and tablets,
 * 2026-12-20): 1280x800 on the frame, the phone's pixels upright and on its side.
 */
@RunWith(RobolectricTestRunner::class)
class ScreenSizeTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loader by lazy {
        ImagesModule.newImageLoader(context, { okhttp3.OkHttpClient() }, temp.newFolder(), { 1024L * 1024 })
    }

    @After
    fun tearDown() {
        scope.cancel()
        loader.shutdown()
    }

    private fun service() = CoilImageService(
        context = context,
        imageLoader = loader,
        immich = FakeImmichRepository(baseUrl = "https://immich.test"),
        settings = MutableStateFlow(Settings()),
        appScope = scope,
        dispatchers = FakeDispatcherProvider(Dispatchers.IO),
        allowHardware = false,
    )

    private fun requestSizeAt(qualifiers: String?): Pair<Size, String?> {
        qualifiers?.let { RuntimeEnvironment.setQualifiers(it) }
        val request = service().sharpRequest("https://immich.test/api/assets/a/thumbnail?size=preview", CachePolicy.ENABLED)
        val size = runBlocking { request.sizeResolver.size() }
        return size to request.memoryCacheKeyExtras[CoilImageService.SCREEN_KEY_EXTRA]
    }

    @Test
    fun `frame decodes at 1280x800`() {
        // Robolectric truncates 711 dp x 1.125 to 799 px; the frame's panel is 1280x800.
        RuntimeEnvironment.setQualifiers("$FRAME_QUALIFIERS-$FRAME_DPI")
        shadowOf(ShadowDisplay.getDefaultDisplay()).apply {
            setRealWidth(1280)
            setRealHeight(800)
        }
        val (size, key) = requestSizeAt(null)
        assertEquals(Size(1280, 800), size)
        assertEquals("1280x800", key)
    }

    @Test
    fun `phone portrait decodes at its upright pixels`() {
        val (size, key) = requestSizeAt("$PHONE_QUALIFIERS-$PHONE_DPI")
        assertEquals(Size(PHONE_SHORT_PX, PHONE_LONG_PX), size)
        assertEquals("${PHONE_SHORT_PX}x$PHONE_LONG_PX", key)
    }

    @Test
    fun `phone landscape decodes at its sideways pixels`() {
        val (size, key) = requestSizeAt("$PHONE_LANDSCAPE_QUALIFIERS-$PHONE_DPI")
        assertEquals(Size(PHONE_LONG_PX, PHONE_SHORT_PX), size)
        assertEquals("${PHONE_LONG_PX}x$PHONE_SHORT_PX", key)
    }

    @Test
    fun `rotation changes the memory cache key`() {
        val (_, upright) = requestSizeAt("$PHONE_QUALIFIERS-$PHONE_DPI")
        val (_, sideways) = requestSizeAt("$PHONE_LANDSCAPE_QUALIFIERS-$PHONE_DPI")
        assertNotEquals(upright, sideways)
    }

    @Test
    fun `background request size does not follow the screen`() {
        RuntimeEnvironment.setQualifiers("$PHONE_QUALIFIERS-$PHONE_DPI")
        val request = service().backgroundRequest("https://immich.test/api/assets/a/thumbnail?size=preview", 8)
        assertEquals(
            Size(CoilImageService.BACKGROUND_WIDTH, CoilImageService.BACKGROUND_HEIGHT),
            runBlocking { request.sizeResolver.size() },
        )
    }

    private companion object {
        /** The frame: 1138x711 dp at 180 dpi is 1280x800 px. */
        const val FRAME_DPI = "180dpi"

        /** The phone of `PHONE_QUALIFIERS`: 411x891 dp at 420 dpi. */
        const val PHONE_DPI = "420dpi"

        /** 411 dp at 420 dpi, as Robolectric rounds it. */
        const val PHONE_SHORT_PX = 1078

        /** 891 dp at 420 dpi, as Robolectric rounds it. */
        const val PHONE_LONG_PX = 2338
    }
}
