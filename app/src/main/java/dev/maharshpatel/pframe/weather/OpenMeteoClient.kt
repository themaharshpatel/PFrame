package dev.maharshpatel.pframe.weather

import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InterruptedIOException
import java.math.BigDecimal
import java.net.ConnectException
import java.net.UnknownHostException
import java.time.Instant
import javax.net.ssl.SSLException

/**
 * The two Open-Meteo calls PFrame makes (F07 section 1). Both are free and need no key.
 * Implemented by [OpenMeteoClient]; tests of the repository use a fake.
 */
interface WeatherApi {

    /**
     * Searches places by name with the geocoding API at [baseUrl].
     *
     * @param baseUrl `settings.weather.geocodingUrl`.
     * @param text the owner's text, already trimmed and at least 2 characters.
     */
    suspend fun search(baseUrl: String, text: String): Outcome<List<PlaceMatch>>

    /**
     * Fetches the current weather and today's high and low for [place] in [units].
     *
     * @param baseUrl `settings.weather.apiUrl`; PFrame appends the query.
     * @param fetchedAt stamped into the result.
     */
    suspend fun forecast(baseUrl: String, place: Place, units: Units, fetchedAt: Instant): Outcome<WeatherNow>
}

/**
 * [WeatherApi] over plain OkHttp. [http] must be `publicHttp` (F02), which never carries
 * Immich secrets (CON-4); this class adds no headers of its own.
 *
 * @param http client without Immich secrets.
 * @param dispatchers dispatchers; the blocking call runs on `io`.
 */
class OpenMeteoClient(
    private val http: OkHttpClient,
    private val dispatchers: DispatcherProvider,
) : WeatherApi {

    override suspend fun search(baseUrl: String, text: String): Outcome<List<PlaceMatch>> {
        val url = geocodingUrl(baseUrl, text) ?: return Outcome.Err(Failure.BadResponse(INVALID_URL))
        return when (val body = get(url)) {
            is Outcome.Ok -> parseGeocoding(body.value)
            is Outcome.Err -> body
        }
    }

    override suspend fun forecast(baseUrl: String, place: Place, units: Units, fetchedAt: Instant): Outcome<WeatherNow> {
        val url = forecastUrl(baseUrl, place, units) ?: return Outcome.Err(Failure.BadResponse(INVALID_URL))
        return when (val body = get(url)) {
            is Outcome.Ok -> parseForecast(body.value, units, fetchedAt)
            is Outcome.Err -> body
        }
    }

    private suspend fun get(url: HttpUrl): Outcome<String> {
        val request = Request.Builder().url(url).get().build()
        return try {
            runInterruptible(dispatchers.io) {
                http.newCall(request).execute().use { response ->
                    val body = response.body.string()
                    when {
                        response.isSuccessful -> Outcome.Ok(body)
                        else -> {
                            Log.w(TAG, "${url.encodedPath} failed: HTTP ${response.code}")
                            Outcome.Err(httpFailure(response.code, body))
                        }
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "${url.encodedPath} failed: ${e.javaClass.simpleName}")
            Outcome.Err(ioFailure(e))
        }
    }

    /** URL builders, parsers and error mapping; pure, so tests call them directly. */
    companion object {
        private const val TAG = "Weather"
        private const val INVALID_URL = "Invalid service URL"

        /** Number of geocoding results asked for (WTH-2). */
        const val RESULT_COUNT = 10

        private val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        /** Geocoding URL for [text], or null if [baseUrl] is not an http(s) URL. */
        fun geocodingUrl(baseUrl: String, text: String): HttpUrl? =
            baseUrl.trim().toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("name", text)
                ?.addQueryParameter("count", RESULT_COUNT.toString())
                ?.addQueryParameter("language", "en")
                ?.addQueryParameter("format", "json")
                ?.build()

        /**
         * Forecast URL for [place] in [units], or null if [baseUrl] is not an http(s) URL.
         * Uses the place's time zone, or `auto` (typed coordinates) so `daily` is local.
         */
        fun forecastUrl(baseUrl: String, place: Place, units: Units): HttpUrl? =
            baseUrl.trim().toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("latitude", plain(place.lat))
                ?.addQueryParameter("longitude", plain(place.lon))
                ?.addQueryParameter("current", "temperature_2m,weather_code,is_day")
                ?.addQueryParameter("daily", "temperature_2m_max,temperature_2m_min")
                ?.addQueryParameter("timezone", place.timezone?.takeIf { it.isNotBlank() } ?: "auto")
                ?.addQueryParameter("forecast_days", "1")
                ?.addQueryParameter(
                    "temperature_unit",
                    when (units) {
                        Units.Metric -> "celsius"
                        Units.Imperial -> "fahrenheit"
                    },
                )
                ?.build()

        /** A coordinate without exponent notation (`1.0E-4` would be rejected). */
        private fun plain(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

        /** Parses a geocoding body; no `results` key means no match. */
        fun parseGeocoding(body: String): Outcome<List<PlaceMatch>> = parse(body) {
            json.decodeFromString(GeocodingResponse.serializer(), body).results.orEmpty().map {
                PlaceMatch(
                    id = it.id,
                    name = it.name,
                    admin1 = it.admin1?.takeIf(String::isNotBlank),
                    country = it.country?.takeIf(String::isNotBlank),
                    lat = it.latitude,
                    lon = it.longitude,
                    timezone = it.timezone?.takeIf(String::isNotBlank),
                )
            }
        }

        /** Parses a forecast body: `current` and index 0 of `daily`. */
        fun parseForecast(body: String, units: Units, fetchedAt: Instant): Outcome<WeatherNow> = parse(body) {
            val response = json.decodeFromString(ForecastResponse.serializer(), body)
            val high = response.daily.max.firstOrNull() ?: throw SerializationException("no daily max")
            val low = response.daily.min.firstOrNull() ?: throw SerializationException("no daily min")
            WeatherNow(
                temp = response.current.temperature,
                high = high,
                low = low,
                unit = units,
                code = response.current.weatherCode,
                isDay = response.current.isDay != 0,
                fetchedAt = fetchedAt,
            )
        }

        /**
         * Maps an HTTP error. Open-Meteo answers 400 with `{"error": true, "reason": "..."}`;
         * the reason is shown to the owner as [Failure.BadResponse.detail].
         */
        fun httpFailure(code: Int, body: String): Failure {
            val reason = runCatching { json.decodeFromString(ErrorBody.serializer(), body).reason }
                .getOrNull()?.takeIf { it.isNotBlank() }
            return when {
                reason != null && code in 400..499 -> Failure.BadResponse(reason)
                code == 404 -> Failure.NotFound
                code >= 500 -> Failure.Server(code)
                else -> Failure.BadResponse("HTTP $code")
            }
        }

        /** Maps a network exception. */
        fun ioFailure(e: IOException): Failure = when (e) {
            is SSLException -> Failure.Tls(e)
            is UnknownHostException, is ConnectException -> Failure.Unreachable(e)
            is InterruptedIOException -> Failure.Timeout
            else -> Failure.Unreachable(e)
        }

        private inline fun <T> parse(body: String, block: () -> T): Outcome<T> = try {
            Outcome.Ok(block())
        } catch (e: SerializationException) {
            Outcome.Err(Failure.BadResponse(e.message ?: "Unreadable response (${body.length} bytes)"))
        } catch (e: IllegalArgumentException) {
            Outcome.Err(Failure.BadResponse(e.message ?: "Unreadable response (${body.length} bytes)"))
        }
    }
}

@Serializable
internal data class GeocodingResponse(val results: List<GeocodingResult>? = null)

@Serializable
internal data class GeocodingResult(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String? = null,
    val country: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
    val admin1: String? = null,
)

@Serializable
internal data class ErrorBody(val error: Boolean = false, val reason: String? = null)

@Serializable
internal data class ForecastResponse(val current: ForecastCurrent, val daily: ForecastDaily)

@Serializable
internal data class ForecastCurrent(
    val time: String? = null,
    val interval: Int? = null,
    @SerialName("temperature_2m") val temperature: Double,
    @SerialName("weather_code") val weatherCode: Int,
    @SerialName("is_day") val isDay: Int = 1,
)

@Serializable
internal data class ForecastDaily(
    val time: List<String> = emptyList(),
    @SerialName("temperature_2m_max") val max: List<Double> = emptyList(),
    @SerialName("temperature_2m_min") val min: List<Double> = emptyList(),
)
