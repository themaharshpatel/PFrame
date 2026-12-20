package dev.maharshpatel.pframe.photos

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImageService
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.net.NetModule
import dev.maharshpatel.pframe.core.net.TestNet
import dev.maharshpatel.pframe.immich.RetrofitImmichRepository
import dev.maharshpatel.pframe.photos.db.PFrameDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Memories through the real F02 repository against an HTTPS MockWebServer: videos in an
 * Immich memory never reach the pool (F03 section 3 "keeps only IMAGE assets").
 */
@RunWith(RobolectricTestRunner::class)
class MemoriesWithImmichTest {

    private lateinit var server: MockWebServer
    private lateinit var db: PFrameDb
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before
    fun setUp() {
        server = TestNet.httpsServer()
        val context: Context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PFrameDb::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        server.shutdown()
    }

    private fun asset(id: String, type: String) =
        """{"id":"$id","type":"$type","width":3000,"height":4000,
           "localDateTime":"2020-12-19T14:30:00.000Z","fileCreatedAt":"2020-12-19T13:30:00.000Z"}"""

    @Test
    fun `videos in memories are skipped`() = runBlocking {
        val settings = Settings(
            server = Settings.Server(url = TestNet.url(server), apiKey = TestNet.KEY, isConfigured = true),
        )
        val flow = MutableStateFlow(settings)
        val base = TestNet.baseHttp()
        val clock = FakeAppClock()
        val immich = RetrofitImmichRepository(
            baseHttp = base,
            immichHttp = NetModule.createImmichHttp(base, flow),
            settings = flow,
            clock = clock,
            dispatchers = FakeDispatcherProvider(Dispatchers.IO),
        )
        val context: Context = ApplicationProvider.getApplicationContext()
        val scheduling = RecordingScheduling()
        val pool = RoomPhotoPool(
            db = db,
            scope = scope,
            settingsRepository = FakeSettingsRepository(settings),
            immich = immich,
            images = FakeImageService(ImageLoader.Builder(context).build()),
            clock = clock,
            dispatchers = FakeDispatcherProvider(Dispatchers.IO),
            refreshScheduler = scheduling,
            midnightAlarm = scheduling,
        )
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                """[{"id":"m1","type":"on_this_day","data":{"year":2020},
                    "assets":[${asset("i1", "IMAGE")},${asset("v1", "VIDEO")}]}]""",
            ),
        )

        pool.refreshMemories()

        assertEquals(listOf("mem:i1"), db.poolDao().allMemories().map { it.id })
        assertEquals(clock.now().toLocalDate().toString(), db.poolDao().meta()!!.memoriesDate)
    }
}
