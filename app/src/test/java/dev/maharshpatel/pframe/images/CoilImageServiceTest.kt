package dev.maharshpatel.pframe.images

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.network.HttpException
import coil3.network.NetworkResponse
import coil3.request.Options
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.FitMode
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.OverlayStyle
import dev.maharshpatel.pframe.core.model.OverlayTextColor
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.net.NetModule
import dev.maharshpatel.pframe.core.net.TestNet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CoilImageServiceTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val settings = MutableStateFlow(Settings())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val loaders = mutableListOf<ImageLoader>()
    private var server: MockWebServer? = null

    /**
     * Loads Robolectric's native graphics runtime and its JNI class cache (JniConstants, filled
     * on the first NIO buffer access) on the test thread. Otherwise that cache is filled on a
     * Coil worker thread, and on Linux CI the lookup fails there and aborts the test JVM
     * ("JniConstants: Class not found: java/nio/ShortBuffer"). Creating a Bitmap alone does not
     * fill the cache.
     */
    @Before
    fun loadNativeGraphicsOnTestThread() {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsToBuffer(ByteBuffer.allocate(bitmap.byteCount))
        bitmap.recycle()
    }

    @After
    fun tearDown() {
        scope.cancel()
        loaders.forEach { it.shutdown() }
        server?.shutdown()
    }

    /** Serves bitmaps by asset id from the URL path, or throws a 404 for `missing`. */
    private class FakeFetcherFactory(private val sizes: Map<String, Pair<Int, Int>>) : Fetcher.Factory<Uri> {
        val fetched = mutableListOf<String>()

        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
            val id = data.toString().substringAfter("/assets/").substringBefore('/')
            synchronized(fetched) { fetched += id }
            val (w, h) = sizes[id] ?: throw HttpException(NetworkResponse(code = 404))
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
            ImageFetchResult(bitmap.asImage(), isSampled = false, dataSource = DataSource.NETWORK) as FetchResult
        }
    }

    private fun loader(callFactory: OkHttpClient = OkHttpClient(), fake: FakeFetcherFactory? = null): ImageLoader =
        ImagesModule.newImageLoader(
            context = context,
            callFactory = { callFactory },
            diskDir = temp.newFolder(),
            diskCacheBytes = { 10L * 1024 * 1024 },
            extraComponents = { if (fake != null) add(fake) },
        ).also { loaders += it }

    private fun service(loader: ImageLoader, baseUrl: String = "https://immich.test") = CoilImageService(
        context = context,
        imageLoader = loader,
        immich = FakeImmichRepository(baseUrl = baseUrl),
        settings = settings,
        appScope = scope,
        dispatchers = FakeDispatcherProvider(Dispatchers.IO),
        allowHardware = false,
    )

    private fun ref(id: String) = PhotoRef(id, 0, 0)

    private fun fakeService(): Pair<CoilImageService, FakeFetcherFactory> {
        val fake = FakeFetcherFactory(mapOf("tall" to (600 to 900), "wide" to (900 to 600)))
        return service(loader(fake = fake)) to fake
    }

    @Test
    fun `load reports portrait for 600x900 and landscape for 900x600`() = runBlocking {
        val (images, _) = fakeService()

        val tall = (images.load(ref("tall")) as Outcome.Ok).value
        assertEquals("tall", tall.id)
        assertTrue(tall.isPortrait)
        assertEquals(600, tall.sharp.width)
        assertEquals(900, tall.sharp.height)

        val wide = (images.load(ref("wide")) as Outcome.Ok).value
        assertFalse(wide.isPortrait)
        assertEquals(900, wide.sharp.width)
    }

    @Test
    fun `isPortrait follows the decoded bitmap, not the ref sizes`() = runBlocking {
        val (images, _) = fakeService()
        val loaded = (images.load(PhotoRef("tall", width = 900, height = 600)) as Outcome.Ok).value
        assertTrue(loaded.isPortrait)
    }

    @Test
    fun `404 maps to NotFound`() = runBlocking {
        val (images, _) = fakeService()
        assertEquals(Outcome.Err(Failure.NotFound), images.load(ref("missing")))
    }

    @Test
    fun `background is a darkened copy for FitBlur and absent for FillCrop without Blur overlays`() = runBlocking {
        val (images, _) = fakeService()

        val withBlur = (images.load(ref("wide")) as Outcome.Ok).value
        val background = checkNotNull(withBlur.background)
        val pixels = IntArray(background.width * background.height)
        background.readPixels(pixels)
        // White photo, darkened to 75 %.
        assertTrue(pixels.all { it == 0xFFBFBFBF.toInt() })

        settings.value = Settings().let {
            it.copy(
                slideshow = it.slideshow.copy(fitMode = FitMode.FillCrop),
                overlays = it.overlays.copy(style = OverlayStyle.Solid, textColor = OverlayTextColor.White),
            )
        }
        assertNull((images.load(ref("wide")) as Outcome.Ok).value.background)

        // Auto text colour reads the background, so it is made in FillCrop too.
        settings.value = settings.value.let { it.copy(overlays = it.overlays.copy(textColor = OverlayTextColor.Auto)) }
        assertNotNull((images.load(ref("wide")) as Outcome.Ok).value.background)
        settings.value = settings.value.let { it.copy(overlays = it.overlays.copy(textColor = OverlayTextColor.White)) }

        // Blur style overlays need the background even in FillCrop (F06).
        settings.value = settings.value.let { it.copy(overlays = it.overlays.copy(style = OverlayStyle.Blur)) }
        assertNotNull((images.load(ref("wide")) as Outcome.Ok).value.background)
    }

    @Test
    fun `second load of the same photo is a memory cache hit`() = runBlocking {
        val (images, fake) = fakeService()
        images.load(ref("tall"))
        val fetchesAfterFirst = fake.fetched.size
        images.load(ref("tall"))
        assertEquals(fetchesAfterFirst, fake.fetched.size)

        images.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        assertEquals(0L, images.imageLoader.memoryCache!!.size)
    }

    @Test
    fun `disk cache key is stable for the same id`() {
        val (images, _) = fakeService()
        assertEquals(images.previewKey("a1"), images.previewKey("a1"))
        assertEquals("https://immich.test/api/assets/a1/thumbnail#size=preview", images.previewKey("a1"))
        assertFalse(images.previewKey("a1") == images.previewKey("a2"))
    }

    // Real network path: immichHttp (F02) over HTTPS to MockWebServer.

    private fun httpsService(): Pair<CoilImageService, MockWebServer> {
        val mock = TestNet.httpsServer().also { server = it }
        settings.value = Settings(
            server = Settings.Server(url = TestNet.url(mock), apiKey = TestNet.KEY, isConfigured = true),
        )
        val immichHttp = NetModule.createImmichHttp(TestNet.baseHttp(), settings)
        return service(loader(callFactory = immichHttp), baseUrl = TestNet.url(mock)) to mock
    }

    private fun pngBody(width: Int, height: Int): Buffer {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        return Buffer().write(bytes)
    }

    @Test
    fun `http 404 from Immich maps to NotFound and the request carries the api key`() = runBlocking {
        val (images, mock) = httpsService()
        mock.enqueue(
            MockResponse().setResponseCode(404)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"message":"Asset not found"}"""),
        )
        assertEquals(Outcome.Err(Failure.NotFound), images.load(ref("gone")))
        val request = mock.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("/api/assets/gone/thumbnail?size=preview", request.path)
        assertEquals(TestNet.KEY, request.getHeader("x-api-key"))
    }

    @Test
    fun `downloaded preview is on disk, isCached sees it, clearCache removes it`() = runBlocking {
        val (images, mock) = httpsService()
        mock.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "image/png")
                .setHeader("Cache-Control", "no-store")
                .setBody(pngBody(90, 60)),
        )
        assertFalse(images.isCached("p1"))
        val loaded = images.load(ref("p1"))
        assertTrue("$loaded", loaded is Outcome.Ok)
        assertEquals(1, mock.requestCount)
        val photo = (loaded as Outcome.Ok).value
        assertEquals(90, photo.sharp.width)
        // Background: 64 px wide (Scale.FILL into 64x40), blurred from the same download.
        assertEquals(CoilImageService.BACKGROUND_WIDTH, photo.background!!.width)

        // Stored despite no-store (server cache headers ignored), and the background request
        // was served from disk.
        assertTrue(images.isCached("p1"))
        assertFalse(images.isCached("p2"))
        assertTrue(images.cacheBytes() > 0)

        images.clearCache()
        assertFalse(images.isCached("p1"))
        assertEquals(0L, images.imageLoader.memoryCache!!.size)
    }

    @Test
    fun `prefetch puts the next photos on disk`() = runBlocking {
        val (images, mock) = httpsService()
        repeat(3) {
            mock.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "image/png").setBody(pngBody(90, 60)))
        }
        images.prefetch(listOf(ref("n1"), ref("n2"), ref("n3"), ref("n4")))
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline &&
            !(images.isCached("n1") && images.isCached("n2") && images.isCached("n3"))
        ) {
            Thread.sleep(50)
        }
        assertTrue(images.isCached("n1"))
        assertTrue(images.isCached("n2"))
        assertTrue(images.isCached("n3"))
        assertFalse(images.isCached("n4"))
        assertEquals(3, mock.requestCount)
    }
}
