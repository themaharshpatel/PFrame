package dev.maharshpatel.pframe.overlays

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.TextSize
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import dev.maharshpatel.pframe.core.ui.WindowWidth
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure formatting rules of the overlays (F06 section 3). No Compose, no Android, so they are
 * unit tested on the JVM.
 */
object OverlayFormat {

    /** Weather older than this is hidden (WTH-6). */
    val WEATHER_MAX_AGE: Duration = Duration.ofHours(2)

    /** People names shown before `+N` in single view. */
    const val MAX_PEOPLE = 4

    /** People names shown before `+N` in split view. */
    const val MAX_PEOPLE_SPLIT = 3

    /** Pattern of the photo date (OVL-3). */
    const val PHOTO_DATE_PATTERN = "d MMM yyyy"

    /**
     * The clock text (OVL-1): `h:mm` with a separate `a` marker for 12 hour, `HH:mm` for
     * 24 hour.
     */
    fun time(now: ZonedDateTime, use24h: Boolean, locale: Locale): ClockText =
        if (use24h) {
            ClockText(now.format(DateTimeFormatter.ofPattern("HH:mm", locale)), marker = null)
        } else {
            ClockText(
                now.format(DateTimeFormatter.ofPattern("h:mm", locale)),
                marker = now.format(DateTimeFormatter.ofPattern("a", locale)),
            )
        }

    /**
     * The date under the clock with the user's [pattern]. A blank or bad pattern falls back
     * to [Settings.Overlays.DEFAULT_DATE_PATTERN].
     */
    fun date(now: ZonedDateTime, pattern: String, locale: Locale): String {
        if (pattern.isNotBlank()) {
            try {
                return now.format(DateTimeFormatter.ofPattern(pattern, locale))
            } catch (_: IllegalArgumentException) {
                // Bad pattern: fall back below.
            } catch (_: DateTimeException) {
                // Pattern asks for a field the time cannot give: fall back below.
            }
        }
        return now.format(DateTimeFormatter.ofPattern(Settings.Overlays.DEFAULT_DATE_PATTERN, locale))
    }

    /** The photo date `d MMM yyyy` (OVL-3), or null without a date. */
    fun photoDate(takenAt: LocalDateTime?, locale: Locale): String? =
        takenAt?.format(DateTimeFormatter.ofPattern(PHOTO_DATE_PATTERN, locale))

    /** `city, state, country` with empty parts skipped; null when all are empty. */
    fun place(city: String?, state: String?, country: String?): String? =
        listOfNotNull(city, state, country)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(", ")
            .ifEmpty { null }

    /** Names joined with `, `, at most [max] then ` +N`; null when there are none. */
    fun people(names: List<String>, max: Int): String? {
        val clean = names.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return null
        val shown = clean.take(max).joinToString(", ")
        val rest = clean.size - max
        return if (rest > 0) "$shown +$rest" else shown
    }

    /** A temperature rounded to a whole degree with `°`, for example `12°` or `-3°`. */
    fun degrees(value: Double): String = "${value.roundToInt()}°"

    /** The current temperature with its unit, for example `18°C` or `65°F`. */
    fun currentTemp(value: Double, units: Units): String =
        degrees(value) + if (units == Units.Imperial) "F" else "C"

    /** Today's range, `H 12° L 4°`. */
    fun highLow(high: Double, low: Double): String = "H ${degrees(high)} L ${degrees(low)}"

    /**
     * True when the weather row may show [weather] (OVL-2, WTH-6): it exists, was fetched in
     * the unit the settings ask for, and is at most 2 hours old at [now].
     */
    fun isWeatherShown(weather: WeatherNow?, units: Units, now: Instant): Boolean {
        if (weather == null || weather.unit != units) return false
        return Duration.between(weather.fetchedAt, now) <= WEATHER_MAX_AGE
    }

    /** The memory label's year count (SRC-13), or null when it is hidden (null or 0). */
    fun memoryYears(yearsAgo: Int?): Int? = yearsAgo?.takeIf { it > 0 }

    /**
     * The lines of one info block (OVL-3, SRC-13). Each item is null when its switch is off
     * or its value is empty. The memory label shows even when the photo date switch is off.
     */
    fun infoLines(
        detail: PhotoDetail?,
        yearsAgo: Int?,
        settings: Settings.Overlays,
        maxPeople: Int,
        locale: Locale,
    ): InfoLines = InfoLines(
        memoryYears = memoryYears(yearsAgo),
        date = if (settings.photoDate) photoDate(detail?.takenAt, locale) else null,
        place = if (settings.photoPlace && detail != null) place(detail.city, detail.state, detail.country) else null,
        people = if (settings.photoPeople && detail != null) people(detail.people, maxPeople) else null,
        description = if (settings.photoDescription) {
            detail?.description?.lines()?.joinToString(" ")?.trim()?.ifEmpty { null }
        } else {
            null
        },
    )

    /**
     * Second weather line: condition text, a middle dot, then `H 12° L 4°`; the range alone
     * when the condition has no text.
     */
    fun weatherDetail(condition: String?, high: Double, low: Double): String =
        listOfNotNull(condition?.takeIf { it.isNotBlank() }, highLow(high, low)).joinToString(" · ")

    /**
     * Text sizes in sp for [size] (F06 section 5, enlarged in the cosmetic pass of
     * 2026-12-20: time about 35 % bigger, date slightly bigger).
     */
    fun textSizes(size: TextSize): OverlayTextSizes = when (size) {
        TextSize.Small -> OverlayTextSizes(time = 64f, date = 22f, info = 16f)
        TextSize.Medium -> OverlayTextSizes(time = 88f, date = 28f, info = 20f)
        TextSize.Large -> OverlayTextSizes(time = 112f, date = 34f, info = 24f)
    }

    /**
     * Text sizes for [size] in a window whose text class is [textClass] (phones and tablets,
     * 2026-12-20): Expanded (the frame) is [textSizes] unchanged; Medium and Compact scale the
     * time most and the info lines least, so details stay readable on a phone.
     */
    fun textSizes(size: TextSize, textClass: WindowWidth): OverlayTextSizes {
        val base = textSizes(size)
        val scale = WindowScale.of(textClass)
        if (scale == WindowScale.Expanded) return base
        return OverlayTextSizes(time = base.time * scale.time, date = base.date * scale.date, info = base.info * scale.info)
    }

    /**
     * Maps a WMO weather code to an icon and text (F06 section 4). [isDay] picks the day or
     * night icon for clear and partly cloudy.
     */
    fun weatherKind(code: Int, isDay: Boolean): WeatherKind = when (code) {
        0 -> if (isDay) WeatherKind.ClearDay else WeatherKind.ClearNight
        1, 2 -> if (isDay) WeatherKind.PartlyDay else WeatherKind.PartlyNight
        3 -> WeatherKind.Cloudy
        45, 48 -> WeatherKind.Fog
        51, 53, 55, 56, 57 -> WeatherKind.Drizzle
        61, 63, 65, 66, 67, 80, 81, 82 -> WeatherKind.Rain
        71, 73, 75, 77, 85, 86 -> WeatherKind.Snow
        95, 96, 97, 99 -> WeatherKind.Thunderstorm
        else -> WeatherKind.Unknown
    }

    /**
     * The part of a blurred background bitmap that lies under a panel, for Blur style panels.
     * The bitmap ([imageWidth] x [imageHeight]) is assumed drawn with crop scaling, centred,
     * over an area of [areaWidth] x [areaHeight] px; the panel is at [panelX], [panelY] with
     * size [panelWidth] x [panelHeight] px in that area. The result is clamped to the bitmap
     * and at least 1x1 px.
     */
    fun backdropSource(
        imageWidth: Int,
        imageHeight: Int,
        areaWidth: Float,
        areaHeight: Float,
        panelX: Float,
        panelY: Float,
        panelWidth: Float,
        panelHeight: Float,
    ): SourceRect {
        if (imageWidth <= 0 || imageHeight <= 0 || areaWidth <= 0f || areaHeight <= 0f) {
            return SourceRect(0, 0, imageWidth.coerceAtLeast(1), imageHeight.coerceAtLeast(1))
        }
        val scale = maxOf(areaWidth / imageWidth, areaHeight / imageHeight)
        val dx = (areaWidth - imageWidth * scale) / 2f
        val dy = (areaHeight - imageHeight * scale) / 2f
        val left = ((panelX - dx) / scale).roundToInt().coerceIn(0, imageWidth - 1)
        val top = ((panelY - dy) / scale).roundToInt().coerceIn(0, imageHeight - 1)
        val width = (panelWidth / scale).roundToInt().coerceIn(1, imageWidth - left)
        val height = (panelHeight / scale).roundToInt().coerceIn(1, imageHeight - top)
        return SourceRect(left, top, width, height)
    }
}

/**
 * Clock text.
 *
 * @property time `h:mm` or `HH:mm`.
 * @property marker the smaller AM/PM marker for 12 hour, null for 24 hour.
 */
data class ClockText(val time: String, val marker: String?)

/**
 * The visible lines of one info block; null items are hidden.
 *
 * @property memoryYears "N years ago" value (SRC-13).
 * @property date photo date.
 * @property place `city, state, country`.
 * @property people people names with `+N`.
 * @property description one-line description.
 */
data class InfoLines(
    val memoryYears: Int?,
    val date: String?,
    val place: String?,
    val people: String?,
    val description: String?,
) {
    /** True when no line is visible. */
    val isEmpty: Boolean
        get() = memoryYears == null && date == null && place == null && people == null && description == null
}

/**
 * Size factors of one window text class (phones and tablets, 2026-12-20).
 *
 * @property time factor of the time (and AM/PM marker).
 * @property date factor of the date and weather.
 * @property info factor of the info lines.
 * @property marginDp margin of every block from its screen edge.
 */
enum class WindowScale(val time: Float, val date: Float, val info: Float, val marginDp: Int) {
    /** The frame and tablets on their side: today's sizes. */
    Expanded(1f, 1f, 1f, 32),

    /** Small and upright tablets, wide phones. */
    Medium(0.8f, 0.85f, 0.9f, 24),

    /** Phones (upright, or on their side: short windows are Compact too). */
    Compact(0.6f, 0.7f, 0.8f, 16),
    ;

    /** Lookup. */
    companion object {
        /** The scale of [textClass]. */
        fun of(textClass: WindowWidth): WindowScale = when (textClass) {
            WindowWidth.Expanded -> Expanded
            WindowWidth.Medium -> Medium
            WindowWidth.Compact -> Compact
        }
    }
}

/** Overlay text sizes in sp (F06 section 5). */
data class OverlayTextSizes(val time: Float, val date: Float, val info: Float) {
    /** AM/PM marker, scaled with the time. */
    val marker: Float get() = time * 0.36f

    /** Weather line 1 (icon and current temperature), about 1.4 x the date. */
    val weatherNow: Float get() = date * 1.4f
}

/** A source rectangle in bitmap pixels. */
data class SourceRect(val left: Int, val top: Int, val width: Int, val height: Int)

/**
 * Weather condition groups of the WMO code table (F06 section 4).
 *
 * @property icon white Material Symbols drawable.
 * @property text short English text, or null for unknown codes.
 */
enum class WeatherKind(@param:DrawableRes val icon: Int, @param:StringRes val text: Int?) {
    /** Code 0 by day. */
    ClearDay(R.drawable.overlays_wx_clear_day, R.string.overlays_wx_clear),

    /** Code 0 by night. */
    ClearNight(R.drawable.overlays_wx_clear_night, R.string.overlays_wx_clear),

    /** Codes 1, 2 by day. */
    PartlyDay(R.drawable.overlays_wx_partly_day, R.string.overlays_wx_partly_cloudy),

    /** Codes 1, 2 by night. */
    PartlyNight(R.drawable.overlays_wx_partly_night, R.string.overlays_wx_partly_cloudy),

    /** Code 3. */
    Cloudy(R.drawable.overlays_wx_cloud, R.string.overlays_wx_cloudy),

    /** Codes 45, 48. */
    Fog(R.drawable.overlays_wx_fog, R.string.overlays_wx_fog),

    /** Codes 51 to 57. */
    Drizzle(R.drawable.overlays_wx_drizzle, R.string.overlays_wx_drizzle),

    /** Codes 61 to 67 and 80 to 82. */
    Rain(R.drawable.overlays_wx_rain, R.string.overlays_wx_rain),

    /** Codes 71 to 77, 85, 86. */
    Snow(R.drawable.overlays_wx_snow, R.string.overlays_wx_snow),

    /** Codes 95 to 99. */
    Thunderstorm(R.drawable.overlays_wx_storm, R.string.overlays_wx_thunderstorm),

    /** Any other code: cloud icon, no text. */
    Unknown(R.drawable.overlays_wx_cloud, null),
}
