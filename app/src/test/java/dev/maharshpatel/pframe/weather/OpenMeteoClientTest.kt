package dev.maharshpatel.pframe.weather

import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.model.Units
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.concurrent.TimeUnit

/** F07 section 4: Open-Meteo calls against MockWebServer. */
class OpenMeteoClientTest {

    private lateinit var server: MockWebServer
    private val fetchedAt = Instant.parse("2026-12-19T22:20:00Z")
    private val paris = Place("Paris", "Île-de-France Region", "France", 48.85341, 2.3488, "Europe/Paris")

    /** Like the app: `publicHttp` comes from a shared base client and adds nothing. */
    private val publicHttp = OkHttpClient.Builder().build().newBuilder()
        .connectTimeout(2, TimeUnit.SECONDS).readTimeout(2, TimeUnit.SECONDS).build()
    private val client = OpenMeteoClient(publicHttp, FakeDispatcherProvider(Dispatchers.IO))

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun base(path: String) = server.url(path).toString()

    private fun enqueue(body: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body))
    }

    private fun take(): RecordedRequest = server.takeRequest(2, TimeUnit.SECONDS)!!

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResource(name)!!.readText()

    // Geocoding

    @Test
    fun geocodingQueryString() = runTest {
        enqueue("""{"generationtime_ms":0.05}""")
        client.search(base("/v1/search"), "Paris, France")
        val url = take().requestUrl!!
        assertEquals("/v1/search", url.encodedPath)
        assertEquals("Paris, France", url.queryParameter("name"))
        assertEquals("10", url.queryParameter("count"))
        assertEquals("en", url.queryParameter("language"))
        assertEquals("json", url.queryParameter("format"))
        assertEquals(setOf("name", "count", "language", "format"), url.queryParameterNames)
    }

    @Test
    fun geocodingParsesFullAndSparseResults() = runTest {
        // First result trimmed from a live answer; the second omits every optional field.
        enqueue(
            """
            {"results":[
              {"id":2988507,"name":"Paris","latitude":48.85341,"longitude":2.3488,"elevation":42.0,
               "feature_code":"PPLC","country_code":"FR","admin1_id":3012874,"timezone":"Europe/Paris",
               "population":2138551,"postcodes":["75001"],"country_id":3017382,"country":"France",
               "admin1":"Île-de-France Region","admin2":"Paris Department"},
              {"id":42,"name":"Nowhere","latitude":-10.5,"longitude":170.25}
            ],"generationtime_ms":0.9}
            """.trimIndent(),
        )
        val result = client.search(base("/v1/search"), "Par")
        assertEquals(
            Outcome.Ok(
                listOf(
                    PlaceMatch(2988507, "Paris", "Île-de-France Region", "France", 48.85341, 2.3488, "Europe/Paris"),
                    PlaceMatch(42, "Nowhere", null, null, -10.5, 170.25, null),
                ),
            ),
            result,
        )
    }

    @Test
    fun geocodingWithoutResultsKeyIsEmpty() = runTest {
        enqueue("""{"generationtime_ms":0.050236}""")
        assertEquals(Outcome.Ok(emptyList<PlaceMatch>()), client.search(base("/v1/search"), "Qx"))
    }

    @Test
    fun geocoding400GivesItsReason() = runTest {
        enqueue("""{"error":true,"reason":"Parameter count must be between 1 and 100."}""", code = 400)
        assertEquals(
            Outcome.Err(Failure.BadResponse("Parameter count must be between 1 and 100.")),
            client.search(base("/v1/search"), "Paris"),
        )
    }

    @Test
    fun serverErrorAndUnreachableAreMapped() = runTest {
        enqueue("oops", code = 503)
        assertEquals(Outcome.Err(Failure.Server(503)), client.search(base("/v1/search"), "Paris"))

        val deadUrl = base("/v1/search")
        server.shutdown()
        val result = client.search(deadUrl, "Paris")
        assertTrue(result is Outcome.Err && result.failure is Failure.Unreachable)
    }

    @Test
    fun invalidBaseUrlIsAnError() = runTest {
        val result = client.search("not a url", "Paris")
        assertTrue(result is Outcome.Err && result.failure is Failure.BadResponse)
    }

    // Forecast

    @Test
    fun forecastQueryStringCelsiusWithTimezone() = runTest {
        enqueue(resource("openmeteo-forecast.json"))
        client.forecast(base("/v1/forecast"), paris, Units.Metric, fetchedAt)
        val url = take().requestUrl!!
        assertEquals("/v1/forecast", url.encodedPath)
        assertEquals("48.85341", url.queryParameter("latitude"))
        assertEquals("2.3488", url.queryParameter("longitude"))
        assertEquals("temperature_2m,weather_code,is_day", url.queryParameter("current"))
        assertEquals("temperature_2m_max,temperature_2m_min", url.queryParameter("daily"))
        assertEquals("Europe/Paris", url.queryParameter("timezone"))
        assertEquals("1", url.queryParameter("forecast_days"))
        assertEquals("celsius", url.queryParameter("temperature_unit"))
        assertEquals(
            setOf("latitude", "longitude", "current", "daily", "timezone", "forecast_days", "temperature_unit"),
            url.queryParameterNames,
        )
    }

    @Test
    fun forecastQueryStringFahrenheitWithAutoTimezone() = runTest {
        enqueue(resource("openmeteo-forecast.json"))
        val typed = LocationViewModel.coordinatePlace(-33.8688, 151.2093)
        client.forecast(base("/v1/forecast"), typed, Units.Imperial, fetchedAt)
        val url = take().requestUrl!!
        assertEquals("-33.8688", url.queryParameter("latitude"))
        assertEquals("151.2093", url.queryParameter("longitude"))
        assertEquals("auto", url.queryParameter("timezone"))
        assertEquals("fahrenheit", url.queryParameter("temperature_unit"))
    }

    @Test
    fun forecastCoordinatesNeverUseExponents() {
        val url = OpenMeteoClient.forecastUrl("https://api.open-meteo.com/v1/forecast", paris.copy(lat = 0.0001, lon = -0.00005), Units.Metric)!!
        assertEquals("0.0001", url.queryParameter("latitude"))
        assertEquals("-0.00005", url.queryParameter("longitude"))
    }

    @Test
    fun forecastParsesCapturedResponse() = runTest {
        enqueue(resource("openmeteo-forecast.json"))
        val result = client.forecast(base("/v1/forecast"), paris, Units.Metric, fetchedAt)
        assertEquals(
            Outcome.Ok(
                dev.maharshpatel.pframe.core.model.WeatherNow(
                    temp = 9.2, high = 12.0, low = 8.4, unit = Units.Metric, code = 3, isDay = false, fetchedAt = fetchedAt,
                ),
            ),
            result,
        )
    }

    @Test
    fun forecastParseRecordsTheUnitAskedFor() {
        val result = OpenMeteoClient.parseForecast(resource("openmeteo-forecast.json"), Units.Imperial, fetchedAt)
        assertEquals(Units.Imperial, (result as Outcome.Ok).value.unit)
    }

    @Test
    fun forecastWithoutDailyValuesIsBadResponse() {
        val body = """{"current":{"time":"2026-12-19T23:15","interval":900,"temperature_2m":9.2,"weather_code":3,"is_day":1},"daily":{"time":[]}}"""
        val result = OpenMeteoClient.parseForecast(body, Units.Metric, fetchedAt)
        assertTrue(result is Outcome.Err && result.failure is Failure.BadResponse)
    }

    @Test
    fun forecast400GivesItsReason() = runTest {
        enqueue("""{"error":true,"reason":"Latitude must be in range of -90 to 90°. Given: 148.0."}""", code = 400)
        val result = client.forecast(base("/v1/forecast"), paris.copy(lat = 148.0), Units.Metric, fetchedAt)
        assertEquals(Outcome.Err(Failure.BadResponse("Latitude must be in range of -90 to 90°. Given: 148.0.")), result)
    }

    // CON-4: no Immich secrets

    @Test
    fun requestsCarryNoImmichHeaders() = runTest {
        // Header names an owner might configure for Immich (CON-1, CON-2).
        val immichHeaders = listOf(
            HeaderPair("CF-Access-Client-Id", "test-id"),
            HeaderPair("CF-Access-Client-Secret", "test-secret"),
        )
        val forbidden = (listOf("x-api-key", "authorization", "cookie") + immichHeaders.map { it.name }).map { it.lowercase() }

        enqueue("""{"generationtime_ms":0.05}""")
        enqueue(resource("openmeteo-forecast.json"))
        client.search(base("/v1/search"), "Paris")
        client.forecast(base("/v1/forecast"), paris, Units.Metric, fetchedAt)

        repeat(2) {
            val names = take().headers.names().map { it.lowercase() }
            forbidden.forEach { assertFalse("$it was sent", it in names) }
            assertTrue(names.all { it in setOf("host", "connection", "accept-encoding", "user-agent") })
        }
    }
}
