package dev.maharshpatel.pframe.core.net

import dev.maharshpatel.pframe.core.model.Failure
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/** Every row of F02 section 4's error table (CON-6). */
class ErrorMappingTest {

    private val immich401 = resource("/immich-401.json")
    private val immich403 = resource("/immich-403.json")
    private val json = "application/json; charset=utf-8"

    private fun resource(name: String) = ErrorMappingTest::class.java.getResource(name)!!.readText()

    @Test
    fun `unreachable exceptions`() {
        assertTrue(ErrorMapping.mapError(UnknownHostException("immich.test")) is Failure.Unreachable)
        assertTrue(ErrorMapping.mapError(ConnectException("refused")) is Failure.Unreachable)
        assertTrue(ErrorMapping.mapError(NoRouteToHostException("no route")) is Failure.Unreachable)
    }

    @Test
    fun `TLS exceptions and subclasses`() {
        assertTrue(ErrorMapping.mapError(SSLException("x")) is Failure.Tls)
        assertTrue(ErrorMapping.mapError(SSLHandshakeException("x")) is Failure.Tls)
        assertTrue(ErrorMapping.mapError(SSLPeerUnverifiedException("x")) is Failure.Tls)
    }

    @Test
    fun `timeouts`() {
        assertEquals(Failure.Timeout, ErrorMapping.mapError(SocketTimeoutException("read")))
        assertEquals(Failure.Timeout, ErrorMapping.mapError(InterruptedIOException("call timeout")))
    }

    @Test
    fun `JSON parse error is BadResponse`() {
        assertTrue(ErrorMapping.mapError(SerializationException("bad")) is Failure.BadResponse)
    }

    @Test
    fun `https required`() {
        assertEquals(Failure.BadResponse("https required"), ErrorMapping.mapError(HttpsRequiredException()))
    }

    @Test
    fun `other exceptions are Unknown`() {
        assertTrue(ErrorMapping.mapError(IOException("eof")) is Failure.Unknown)
        assertTrue(ErrorMapping.mapError(IllegalStateException("x")) is Failure.Unknown)
    }

    @Test
    fun `3xx on any Immich path is a login page`() {
        for (code in listOf(301, 302, 303, 307, 308)) {
            assertEquals(
                Failure.RejectedBeforeImmich(code, ErrorMapping.HINT_LOGIN_PAGE),
                ErrorMapping.mapError(code, "text/html", "<html></html>", "/server/ping"),
            )
        }
    }

    @Test
    fun `2xx with HTML is a login page`() {
        assertEquals(
            Failure.RejectedBeforeImmich(200, ErrorMapping.HINT_LOGIN_PAGE),
            ErrorMapping.mapError(200, "text/html; charset=utf-8", "<html>login</html>", "/albums"),
        )
    }

    @Test
    fun `2xx JSON is fine`() {
        assertNull(ErrorMapping.mapError(200, json, "{}", "/albums"))
        assertNull(ErrorMapping.mapError(204, null, null, "/albums"))
    }

    @Test
    fun `401 with an Immich body is InvalidApiKey`() {
        assertEquals(Failure.InvalidApiKey, ErrorMapping.mapError(401, json, immich401, "/users/me"))
        // Older servers also send NestJS's error and statusCode.
        val older = """{"message":"Invalid API key","error":"Unauthorized","statusCode":401}"""
        assertEquals(Failure.InvalidApiKey, ErrorMapping.mapError(401, json, older, "/users/me"))
    }

    @Test
    fun `403 with an Immich body is MissingPermission with endpoint and permission`() {
        assertEquals(
            Failure.MissingPermission("/albums", "album.read"),
            ErrorMapping.mapError(403, json, immich403, "/albums"),
        )
        assertEquals(
            Failure.MissingPermission("/memories", null),
            ErrorMapping.mapError(403, json, """{"message":"Forbidden"}""", "/memories"),
        )
    }

    @Test
    fun `401 or 403 without an Immich body was refused before Immich`() {
        for (code in listOf(401, 403)) {
            val expected = Failure.RejectedBeforeImmich(code, ErrorMapping.HINT_GATE)
            assertEquals(expected, ErrorMapping.mapError(code, "text/html", "<html>Access denied</html>", "/users/me"))
            assertEquals(expected, ErrorMapping.mapError(code, null, null, "/users/me"))
            assertEquals(expected, ErrorMapping.mapError(code, json, """{"error":"denied"}""", "/users/me"))
            assertEquals(expected, ErrorMapping.mapError(code, "text/plain", "Unauthorized", "/users/me"))
        }
    }

    @Test
    fun `404 on an asset path is NotFound`() {
        assertEquals(Failure.NotFound, ErrorMapping.mapError(404, json, """{"message":"Not found"}""", "/assets/abc"))
        assertEquals(Failure.NotFound, ErrorMapping.mapError(404, json, null, "/assets/abc/thumbnail"))
    }

    @Test
    fun `404 elsewhere is BadResponse`() {
        assertEquals(Failure.BadResponse("HTTP 404"), ErrorMapping.mapError(404, "text/html", "nope", "/server/ping"))
    }

    @Test
    fun `5xx is Server`() {
        for (code in listOf(500, 502, 503, 504)) {
            assertEquals(Failure.Server(code), ErrorMapping.mapError(code, json, """{"message":"Internal server error"}""", "/albums"))
        }
    }

    @Test
    fun `apiPath strips host prefix and keeps paths after api`() {
        assertEquals("/albums", ServerUrls.apiPath("/api/albums"))
        assertEquals("/api-keys/me", ServerUrls.apiPath("/api/api-keys/me"))
        assertEquals("/assets/1", ServerUrls.apiPath("/photos/api/assets/1"))
    }

    @Test
    fun `normalize server URLs`() {
        assertEquals("https://immich.test", ServerUrls.normalize(" immich.test/ "))
        assertEquals("https://immich.test", ServerUrls.normalize("https://IMMICH.test/api/"))
        assertEquals("https://immich.test:8443/photos", ServerUrls.normalize("https://immich.test:8443/photos/api?x=1"))
        assertEquals("http://immich.test", ServerUrls.normalize("http://immich.test"))
        assertEquals("https://immich.test", ServerUrls.normalize("https://immich.test:443"))
        assertNull(ServerUrls.normalize(""))
        assertNull(ServerUrls.normalize("ftp://immich.test"))
    }
}
