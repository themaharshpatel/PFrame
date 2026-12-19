package dev.maharshpatel.pframe.core.net

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockWebServer
import java.net.InetAddress
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * HTTPS test plumbing: a self-signed certificate for `immich.test`, `other.test` and
 * `localhost` (test-only keystore in `src/test/resources/tls`, never used by the app), and a
 * DNS that resolves the `.test` names to the loopback address, so tests talk to MockWebServer
 * at `https://immich.test:<port>` like the app talks to a real server.
 */
object TestNet {
    /** Fake API key used in every test (index rule 9). */
    const val KEY = "test-key"

    private const val PASSWORD = "test-only"

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance("PKCS12").apply {
            TestNet::class.java.getResourceAsStream("/tls/immich-test.p12")!!.use { load(it, PASSWORD.toCharArray()) }
        }
    }

    private val serverContext: SSLContext by lazy {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, PASSWORD.toCharArray())
        SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, null, null) }
    }

    private val trustManager: X509TrustManager by lazy {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        tmf.init(keyStore)
        tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    private val clientContext: SSLContext by lazy {
        SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustManager), null) }
    }

    /** Resolves `*.test` to loopback. */
    val dns = Dns { host ->
        if (host.endsWith(".test")) listOf(InetAddress.getLoopbackAddress()) else Dns.SYSTEM.lookup(host)
    }

    /** A started HTTPS MockWebServer. */
    fun httpsServer(): MockWebServer = MockWebServer().apply {
        useHttps(serverContext.socketFactory, false)
        start()
    }

    /** The app's `baseHttp`, plus the test DNS and trust of the test certificate. */
    fun baseHttp(trustTestCert: Boolean = true): OkHttpClient {
        val builder = NetModule.buildBaseHttp().newBuilder().dns(dns)
        if (trustTestCert) builder.sslSocketFactory(clientContext.socketFactory, trustManager)
        return builder.build()
    }

    /** `https://<host>:<port>` of [server]. */
    fun url(server: MockWebServer, host: String = "immich.test"): String = "https://$host:${server.port}"
}
