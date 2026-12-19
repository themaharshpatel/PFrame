package dev.maharshpatel.pframe.core.model

import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * Current weather for the overlay (WTH-1, WTH-3). Values are in [unit], the unit they were
 * fetched in; F06 hides a value whose unit differs from the setting.
 *
 * @property temp current temperature.
 * @property high today's maximum.
 * @property low today's minimum.
 * @property unit unit of the three temperatures.
 * @property code WMO weather code.
 * @property isDay true in daylight (picks day or night icons).
 * @property fetchedAt when it was fetched; F06 hides it after 2 hours (WTH-6).
 */
@Serializable
data class WeatherNow(
    val temp: Double,
    val high: Double,
    val low: Double,
    val unit: Units,
    val code: Int,
    val isDay: Boolean,
    @Serializable(with = InstantSerializer::class) val fetchedAt: Instant,
)

/**
 * One geocoding search result (WTH-2).
 *
 * @property id Open-Meteo place id.
 * @property name place name.
 * @property admin1 region or state, if any.
 * @property country country, if any.
 * @property lat latitude.
 * @property lon longitude.
 * @property timezone IANA time zone, if any.
 */
@Serializable
data class PlaceMatch(
    val id: Long,
    val name: String,
    val admin1: String? = null,
    val country: String? = null,
    val lat: Double,
    val lon: Double,
    val timezone: String? = null,
) {
    /** This match as a [Place] to save in [Settings.Weather.place]. */
    fun toPlace(): Place = Place(name, admin1, country, lat, lon, timezone)
}
