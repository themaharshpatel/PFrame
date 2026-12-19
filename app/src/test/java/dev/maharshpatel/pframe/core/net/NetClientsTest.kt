package dev.maharshpatel.pframe.core.net

import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/** F02 section 1 and 7: client wiring, shared pools, and where secrets go (CON-1, CON-4). */
class NetClientsTest {

    private lateinit var server: MockWebServer
    private lateinit var settings: MutableStateFlow<Settings>
    private lateinit var base: OkHttpClient
    private lateinit var immich: OkHttpClient

    @Before
    fun setUp() {
        server = TestNet.httpsServer()
        settings = MutableStateFlow(
            Settings(
                server = Settings.Server(
                    url = TestNet.url(server),
                    headers = listOf(HeaderPair("CF-Access-Client-Id", "id-value"), HeaderPair("X-Gate", "gate-value")),
                    apiKey = TestNet.KEY,
                ),
            ),
        )
        base = TestNet.baseHttp()
        immich = NetModule.createImmichHttp(base, settings)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun get(client: OkHttpClient, url: String) =
        client.newCall(Request.Builder().url(url).build()).execute().use { it.code }

    @Test
    fun `all clients share the base dispatcher and connection pool`() {
        val realBase = NetModule.buildBaseHttp()
        val clients = listOf(
            NetModule.createImmichHttp(realBase, settings),
            NetModule.createPublicHttp(realBase),
            ImmichClients.testClient(realBase, settings.value.server, sendApiKey = true),
            ImmichClients.testClient(realBase, settings.value.server, sendApiKey = false),
        )
        for (client in clients) {
            assertSame(realBase.dispatcher, client.dispatcher)
            assertSame(realBase.connectionPool, client.connectionPool)
        }
        assertEquals(16, realBase.dispatcher.maxRequests)
        assertEquals(6, realBase.dispatcher.maxRequestsPerHost)
    }

    @Test
    fun `interceptor lists - only Immich clients carry the auth interceptor`() {
        val realBase = NetModule.buildBaseHttp()
        assertEquals(listOf(LoggingInterceptor::class), realBase.interceptors.map { it::class })
        assertEquals(
            listOf(LoggingInterceptor::class, ImmichAuthInterceptor::class),
            NetModule.createImmichHttp(realBase, settings).interceptors.map { it::class },
        )
        assertEquals(listOf(LoggingInterceptor::class), NetModule.createPublicHttp(realBase).interceptors.map { it::class })
        assertEquals(
            listOf(LoggingInterceptor::class, ImmichAuthInterceptor::class),
            ImmichClients.testClient(realBase, settings.value.server, true).interceptors.map { it::class },
        )
        assertTrue(realBase.networkInterceptors.isEmpty())
    }

    @Test
    fun `timeouts and redirect settings`() {
        val realBase = NetModule.buildBaseHttp()
        assertEquals(10_000, realBase.connectTimeoutMillis)
        assertEquals(15_000, realBase.readTimeoutMillis)
        assertTrue(realBase.retryOnConnectionFailure)
        for (client in listOf(
            NetModule.createImmichHttp(realBase, settings),
            ImmichClients.testClient(realBase, settings.value.server, true),
        )) {
            assertEquals(30_000, client.readTimeoutMillis)
            assertEquals(60_000, client.callTimeoutMillis)
            assertFalse(client.followRedirects)
            assertFalse(client.followSslRedirects)
        }
        val public = NetModule.createPublicHttp(realBase)
        assertEquals(15_000, public.readTimeoutMillis)
    }

    @Test
    fun `immichHttp sends key and custom headers to the configured host`() {
        server.enqueue(MockResponse())
        get(immich, "${TestNet.url(server)}/api/users/me")
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals(TestNet.KEY, request.getHeader("x-api-key"))
        assertEquals("id-value", request.getHeader("CF-Access-Client-Id"))
        assertEquals("gate-value", request.getHeader("X-Gate"))
    }

    @Test
    fun `immichHttp sends no secrets to another host`() {
        server.enqueue(MockResponse())
        get(immich, "${TestNet.url(server, host = "other.test")}/api/users/me")
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertNoSecrets(request.headers.names(), request.getHeader("x-api-key"))
    }

    @Test
    fun `immichHttp sends no secrets to the same host on another port`() {
        val other = TestNet.httpsServer()
        try {
            other.enqueue(MockResponse())
            get(immich, "${TestNet.url(other)}/api/users/me")
            val request = other.takeRequest(5, TimeUnit.SECONDS)!!
            assertNoSecrets(request.headers.names(), request.getHeader("x-api-key"))
        } finally {
            other.shutdown()
        }
    }

    @Test
    fun `a redirect is returned, not followed, so secrets never reach the target`() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "${TestNet.url(server, "other.test")}/login"))
        assertEquals(302, get(immich, "${TestNet.url(server)}/api/users/me"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `publicHttp never carries secrets, even to the Immich host`() {
        server.enqueue(MockResponse())
        get(NetModule.createPublicHttp(base), "${TestNet.url(server)}/api/users/me")
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertNoSecrets(request.headers.names(), request.getHeader("x-api-key"))
    }

    @Test
    fun `settings changes apply on the next request without a new client`() {
        server.enqueue(MockResponse())
        server.enqueue(MockResponse())
        get(immich, "${TestNet.url(server)}/api/users/me")
        assertEquals(TestNet.KEY, server.takeRequest(5, TimeUnit.SECONDS)!!.getHeader("x-api-key"))
        settings.value = settings.value.copy(server = settings.value.server.copy(apiKey = "test-key-2", headers = emptyList()))
        get(immich, "${TestNet.url(server)}/api/users/me")
        val second = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("test-key-2", second.getHeader("x-api-key"))
        assertNull(second.getHeader("X-Gate"))
    }

    @Test
    fun `test client without key sends custom headers only`() {
        server.enqueue(MockResponse())
        get(ImmichClients.testClient(base, settings.value.server, sendApiKey = false), "${TestNet.url(server)}/api/server/ping")
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertNull(request.getHeader("x-api-key"))
        assertEquals("gate-value", request.getHeader("X-Gate"))
    }

    @Test
    fun `plain http to the configured host fails before sending`() {
        val httpSettings = MutableStateFlow(Settings(server = Settings.Server(url = "http://immich.test", apiKey = TestNet.KEY)))
        val client = NetModule.createImmichHttp(base, httpSettings)
        try {
            get(client, "http://immich.test/api/users/me")
            fail("expected HttpsRequiredException")
        } catch (e: HttpsRequiredException) {
            assertEquals("https required", e.message)
        }
    }

    private fun assertNoSecrets(names: Set<String>, apiKey: String?) {
        assertNull(apiKey)
        val lower = names.map { it.lowercase() }
        assertFalse("x-api-key" in lower)
        assertFalse("cf-access-client-id" in lower)
        assertFalse("x-gate" in lower)
    }
}
