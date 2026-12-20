package dev.maharshpatel.pframe.immich

import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.model.AlbumSummary
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PersonSummary
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.SemVer
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.net.ErrorMapping
import dev.maharshpatel.pframe.core.net.NetModule
import dev.maharshpatel.pframe.core.net.TestNet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** F02 sections 2, 5, 6 and 7 against an HTTPS MockWebServer at `https://immich.test:<port>`. */
class RetrofitImmichRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var settings: MutableStateFlow<Settings>
    private lateinit var base: OkHttpClient
    private lateinit var clock: FakeAppClock
    private lateinit var repo: RetrofitImmichRepository

    @Before
    fun setUp() {
        server = TestNet.httpsServer()
        settings = MutableStateFlow(
            Settings(
                server = Settings.Server(
                    url = TestNet.url(server),
                    headers = listOf(HeaderPair("X-Gate", "gate-value")),
                    apiKey = TestNet.KEY,
                    isConfigured = true,
                ),
            ),
        )
        base = TestNet.baseHttp()
        clock = FakeAppClock()
        repo = newRepo(base)
    }

    private fun newRepo(baseHttp: OkHttpClient) = RetrofitImmichRepository(
        baseHttp = baseHttp,
        immichHttp = NetModule.createImmichHttp(baseHttp, settings),
        settings = settings,
        clock = clock,
        dispatchers = FakeDispatcherProvider(Dispatchers.IO),
    )

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json; charset=utf-8").setBody(body)

    private fun take(): RecordedRequest = server.takeRequest(5, TimeUnit.SECONDS)!!

    private fun RecordedRequest.assertAuthed() {
        assertEquals(TestNet.KEY, getHeader("x-api-key"))
        assertEquals("gate-value", getHeader("X-Gate"))
    }

    private fun resource(name: String) = javaClass.getResource(name)!!.readText()

    private fun assetJson(id: String, type: String = "IMAGE", width: Int? = 4000, height: Int? = 3000) =
        """{"id":"$id","type":"$type","width":${width ?: "null"},"height":${height ?: "null"},
           "localDateTime":"2020-12-19T14:30:00.000Z","fileCreatedAt":"2020-12-19T13:30:00.000Z"}"""

    // ---- Endpoints ----

    @Test
    fun `albums merges owned and shared by id`() = runBlocking {
        server.enqueue(json("""[{"id":"a1","albumName":"Trip","assetCount":10,"albumThumbnailAssetId":"c1","shared":false,"description":""}]"""))
        server.enqueue(json("""[{"id":"a1","albumName":"Trip","assetCount":10,"albumThumbnailAssetId":"c1","shared":false},
            {"id":"a2","albumName":"Family","assetCount":3,"albumThumbnailAssetId":null,"shared":true}]"""))
        val result = repo.albums()
        assertEquals(
            Outcome.Ok(listOf(AlbumSummary("a1", "Trip", 10, "c1", false), AlbumSummary("a2", "Family", 3, null, true))),
            result,
        )
        val owned = take()
        assertEquals("GET", owned.method)
        assertEquals("/api/albums", owned.path)
        owned.assertAuthed()
        val shared = take()
        assertEquals("/api/albums?isShared=true", shared.path)
        shared.assertAuthed()
    }

    @Test
    fun `albums are cached 5 minutes unless forced`() = runBlocking {
        repeat(3) { server.enqueue(json("[]")); server.enqueue(json("[]")) }
        repo.albums()
        repo.albums()
        assertEquals(2, server.requestCount)
        repo.albums(forceReload = true)
        assertEquals(4, server.requestCount)
        clock.advanceBy(Duration.ofMinutes(5))
        repo.albums()
        assertEquals(6, server.requestCount)
    }

    @Test
    fun `people pages until hasNextPage is false and drops hidden and unnamed`() = runBlocking {
        server.enqueue(json("""{"people":[{"id":"p1","name":"Ana","isHidden":false},{"id":"p2","name":"","isHidden":false}],
            "hasNextPage":true,"total":4,"hidden":1}"""))
        server.enqueue(json("""{"people":[{"id":"p3","name":"Bo","isHidden":true},{"id":"p4","name":"Cy","isHidden":false}],
            "hasNextPage":false,"total":4,"hidden":1}"""))
        assertEquals(Outcome.Ok(listOf(PersonSummary("p1", "Ana"), PersonSummary("p4", "Cy"))), repo.people())
        val first = take()
        assertEquals("/api/people?page=1&size=1000&withHidden=false", first.path)
        first.assertAuthed()
        assertEquals("/api/people?page=2&size=1000&withHidden=false", take().path)
        // cached
        repo.people()
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `searchPage posts the filter body and maps the page`() = runBlocking {
        server.enqueue(
            json(
                """{"albums":{"total":0,"count":0,"items":[],"facets":[]},
                "assets":{"total":2,"count":2,"facets":[],"nextPage":null,"nextCursor":"next-1",
                "items":[${assetJson("x1")},${assetJson("x2", width = null, height = null)}]}}""",
            ),
        )
        val result = repo.searchPage(PoolQuery(), cursor = null)
        val page = (result as Outcome.Ok).value
        assertEquals(
            listOf(
                PhotoRef("x1", 4000, 3000, LocalDateTime.of(2020, 12, 19, 14, 30), false),
                PhotoRef("x2", 0, 0, LocalDateTime.of(2020, 12, 19, 14, 30), false),
            ),
            page.items,
        )
        assertEquals("next-1", page.nextCursor)
        assertNull(page.total)
        val request = take()
        assertEquals("POST", request.method)
        assertEquals("/api/search/metadata", request.path)
        request.assertAuthed()
        assertEquals(
            Json.parseToJsonElement(resource("/golden/all-photos.json")),
            Json.parseToJsonElement(request.body.readUtf8()),
        )
    }

    @Test
    fun `searchPage sends cursor and page size`() = runBlocking {
        server.enqueue(json("""{"albums":{"total":0,"count":0,"items":[],"facets":[]},"assets":{"total":0,"count":0,"facets":[],"items":[],"nextCursor":null}}"""))
        val page = (repo.searchPage(PoolQuery(), cursor = "c-50", pageSize = 5000) as Outcome.Ok).value
        assertNull(page.nextCursor)
        val body = Json.parseToJsonElement(take().body.readUtf8()).toString()
        assertTrue(body, body.contains("\"cursor\":\"c-50\""))
        assertTrue(body, body.contains("\"size\":1000"))
    }

    @Test
    fun `countMatches posts the filter to search statistics`() = runBlocking {
        server.enqueue(json("""{"total":1234}"""))
        assertEquals(Outcome.Ok(1234), repo.countMatches(PoolQuery(includeArchived = true)))
        val request = take()
        assertEquals("POST", request.method)
        assertEquals("/api/search/statistics", request.path)
        request.assertAuthed()
        assertEquals(
            Json.parseToJsonElement("""{"filter":{"type":{"eq":"IMAGE"},"visibility":{"in":["timeline","archive"]}}}"""),
            Json.parseToJsonElement(request.body.readUtf8()),
        )
    }

    @Test
    fun `countMatches without asset_statistics counts by paging`() = runBlocking {
        server.enqueue(json("""{"message":"Missing required permission: asset.statistics"}""", 403))
        server.enqueue(json("""{"albums":{"total":0,"count":0,"items":[],"facets":[]},"assets":{"total":2,"count":2,"facets":[],
            "items":[${assetJson("x1")},${assetJson("x2")}],"nextCursor":"n"}}"""))
        server.enqueue(json("""{"albums":{"total":0,"count":0,"items":[],"facets":[]},"assets":{"total":1,"count":1,"facets":[],
            "items":[${assetJson("x3")}],"nextCursor":null}}"""))
        assertEquals(Outcome.Ok(3), repo.countMatches(PoolQuery()))
        assertEquals("/api/search/statistics", take().path)
        assertEquals("/api/search/metadata", take().path)
        assertEquals("/api/search/metadata", take().path)
        assertNull(repo.lastCallFailure.value)
    }

    @Test
    fun `memoriesFor asks for on_this_day and keeps images only`() = runBlocking {
        server.enqueue(
            json(
                """[{"id":"m1","type":"on_this_day","data":{"year":2020},"assets":[${assetJson("i1")},${assetJson("v1", type = "VIDEO")}]},
                   {"id":"m2","type":"on_this_day","data":{"year":2019},"assets":[${assetJson("i2")},${assetJson("i1")}]}]""",
            ),
        )
        val result = (repo.memoriesFor(LocalDate.of(2026, 12, 19)) as Outcome.Ok).value
        assertEquals(listOf("i1", "i2"), result.map { it.id })
        assertTrue(result.all { it.isMemory })
        val request = take()
        assertEquals("/api/memories?for=2026-12-19&type=on_this_day", request.path)
        request.assertAuthed()
    }

    @Test
    fun `detail maps exif and people and is cached`() = runBlocking {
        server.enqueue(
            json(
                """{"id":"d1","type":"IMAGE","localDateTime":"2020-12-19T14:30:00.000Z",
                "exifInfo":{"dateTimeOriginal":"2020-12-19T13:30:00.000Z","city":"Porto","state":"Porto","country":"Portugal",
                "description":"  ","orientation":"6"},
                "people":[{"id":"p1","name":"Ana","isHidden":false},{"id":"p2","name":"","isHidden":false}]}""",
            ),
        )
        val expected = PhotoDetail(
            id = "d1",
            takenAt = LocalDateTime.of(2020, 12, 19, 14, 30),
            city = "Porto",
            state = "Porto",
            country = "Portugal",
            description = null,
            people = listOf("Ana"),
            orientation = 6,
        )
        assertEquals(Outcome.Ok(expected), repo.detail("d1"))
        assertEquals(Outcome.Ok(expected), repo.detail("d1"))
        assertEquals(1, server.requestCount)
        val request = take()
        assertEquals("/api/assets/d1", request.path)
        request.assertAuthed()
    }

    @Test
    fun `detail flags a hidden person`() = runBlocking {
        server.enqueue(
            json("""{"id":"d2","type":"IMAGE","people":[{"id":"p1","name":"Ana","isHidden":false},{"id":"p2","name":"","isHidden":true}]}"""),
        )
        assertEquals(true, (repo.detail("d2") as Outcome.Ok).value.hasHiddenPerson)
        server.enqueue(json("""{"id":"d3","type":"IMAGE","people":[{"id":"p1","name":"Ana","isHidden":false}]}"""))
        assertEquals(false, (repo.detail("d3") as Outcome.Ok).value.hasHiddenPerson)
        take()
        take()
        Unit
    }

    @Test
    fun `detail 404 is NotFound and sets lastCallFailure`() = runBlocking {
        server.enqueue(json("""{"message":"Asset not found"}""", 404))
        assertEquals(Outcome.Err(Failure.NotFound), repo.detail("gone"))
        assertEquals(Failure.NotFound, repo.lastCallFailure.value)
        server.enqueue(json("[]"))
        server.enqueue(json("[]"))
        repo.albums()
        assertNull(repo.lastCallFailure.value)
    }

    @Test
    fun `server errors are reported, not thrown`() = runBlocking {
        server.enqueue(json("""{"message":"Internal server error"}""", 503))
        assertEquals(Outcome.Err(Failure.Server(503)), repo.searchPage(PoolQuery(), null))
        assertEquals(Failure.Server(503), repo.lastCallFailure.value)
    }

    @Test
    fun `broken JSON is BadResponse`() = runBlocking {
        server.enqueue(json("""{"albums":"""))
        assertTrue((repo.searchPage(PoolQuery(), null) as Outcome.Err).failure is Failure.BadResponse)
    }

    @Test
    fun `untrusted certificate is Tls`() = runBlocking {
        val untrusting = newRepo(TestNet.baseHttp(trustTestCert = false))
        assertTrue((untrusting.albums() as Outcome.Err).failure is Failure.Tls)
    }

    @Test
    fun `http server URL is refused without a request`() = runBlocking {
        settings.value = settings.value.copy(server = settings.value.server.copy(url = "http://immich.test:${server.port}"))
        assertEquals(Outcome.Err(Failure.BadResponse("https required")), repo.albums())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `URL builders are absolute on the configured host`() {
        val base = TestNet.url(server)
        assertEquals("$base/api/assets/x1/thumbnail?size=preview", repo.previewUrl("x1"))
        assertEquals("$base/api/assets/x1/thumbnail?size=thumbnail", repo.thumbnailUrl("x1"))
        assertEquals("$base/api/people/p1/thumbnail", repo.personFaceUrl("p1"))
        settings.value = settings.value.copy(server = settings.value.server.copy(url = "https://immich.test/photos/api/"))
        assertEquals("https://immich.test/photos/api/assets/x1/thumbnail?size=preview", repo.previewUrl("x1"))
    }

    // ---- Test connection (section 5) ----

    private val pong = """{"res":"pong"}"""
    private val version = """{"major":3,"minor":4,"patch":2,"prerelease":null,"featureLevel":0}"""
    private val me = """{"id":"u1","name":"Owner","email":"owner@immich.test"}"""

    private suspend fun testWithUnsaved(): Outcome<ServerInfo> {
        // Saved settings point elsewhere with another key: Test connection must use the values passed in.
        settings.value = Settings()
        return repo.testConnection(" immich.test:${server.port}/api/ ", listOf(HeaderPair("X-Gate", "gate-value")), TestNet.KEY)
    }

    @Test
    fun `testConnection runs the steps in order with the unsaved values`() = runBlocking {
        server.enqueue(json(pong))
        server.enqueue(json(version))
        server.enqueue(json(me))
        server.enqueue(json("""{"id":"k1","name":"frame","permissions":["asset.read","asset.view","album.read","user.read"]}"""))
        val result = testWithUnsaved()
        assertEquals(
            Outcome.Ok(ServerInfo(SemVer(3, 4, 2), "Owner", "owner@immich.test", listOf("person.read", "memory.read", "asset.statistics"))),
            result,
        )
        val ping = take()
        assertEquals("/api/server/ping", ping.path)
        assertNull("ping sends headers only", ping.getHeader("x-api-key"))
        assertEquals("gate-value", ping.getHeader("X-Gate"))
        val versionRequest = take()
        assertEquals("/api/server/version", versionRequest.path)
        assertNull(versionRequest.getHeader("x-api-key"))
        val user = take()
        assertEquals("/api/users/me", user.path)
        user.assertAuthed()
        val key = take()
        assertEquals("/api/api-keys/me", key.path)
        key.assertAuthed()
    }

    @Test
    fun `testConnection with permission all reports nothing missing`() = runBlocking {
        server.enqueue(json(pong))
        server.enqueue(json(version))
        server.enqueue(json(me))
        server.enqueue(json("""{"id":"k1","name":"frame","permissions":["all"]}"""))
        assertEquals(emptyList<String>(), (testWithUnsaved() as Outcome.Ok).value.missingPermissions)
    }

    @Test
    fun `testConnection stops when ping is redirected`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://other.test/login"))
        assertEquals(Outcome.Err(Failure.RejectedBeforeImmich(302, ErrorMapping.HINT_LOGIN_PAGE)), testWithUnsaved())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `testConnection stops when a gate refuses ping`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403).setHeader("Content-Type", "text/html").setBody("<html>denied</html>"))
        assertEquals(Outcome.Err(Failure.RejectedBeforeImmich(403, ErrorMapping.HINT_GATE)), testWithUnsaved())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `testConnection stops on an old server`() = runBlocking {
        server.enqueue(json(pong))
        server.enqueue(json("""{"major":3,"minor":3,"patch":9}"""))
        assertEquals(Outcome.Err(Failure.ServerTooOld(SemVer(3, 3, 9), SemVer.MIN_IMMICH)), testWithUnsaved())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `testConnection stops on an invalid key`() = runBlocking {
        server.enqueue(json(pong))
        server.enqueue(json(version))
        server.enqueue(json(resource("/immich-401.json"), 401))
        assertEquals(Outcome.Err(Failure.InvalidApiKey), testWithUnsaved())
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `testConnection passes when key permissions cannot be read`() = runBlocking {
        server.enqueue(json(pong))
        server.enqueue(json(version))
        server.enqueue(json(me))
        server.enqueue(json("""{"message":"Internal server error"}""", 500))
        assertEquals(emptyList<String>(), (testWithUnsaved() as Outcome.Ok).value.missingPermissions)
    }

    @Test
    fun `testConnection unreachable host`() = runBlocking {
        val port = server.port
        server.shutdown()
        val result = repo.testConnection("https://immich.test:$port", emptyList(), TestNet.KEY)
        assertTrue(result.toString(), (result as Outcome.Err).failure is Failure.Unreachable)
    }

    @Test
    fun `testConnection refuses http and bad URLs`() = runBlocking {
        assertEquals(Outcome.Err(Failure.BadResponse("https required")), repo.testConnection("http://immich.test", emptyList(), TestNet.KEY))
        assertTrue((repo.testConnection("", emptyList(), TestNet.KEY) as Outcome.Err).failure is Failure.BadResponse)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `testConnection does not change lastCallFailure`() = runBlocking {
        server.enqueue(json(pong))
        server.enqueue(json("""{"major":2,"minor":0,"patch":0}"""))
        testWithUnsaved()
        assertNull(repo.lastCallFailure.value)
    }
}
