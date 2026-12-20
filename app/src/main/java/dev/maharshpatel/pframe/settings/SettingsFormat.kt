package dev.maharshpatel.pframe.settings

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Pure text formatting for settings values. */
object SettingsFormat {

    /** [pattern] applied to [now], or null if the pattern does not format (OVL-1 sample). */
    fun datePattern(pattern: String, now: ZonedDateTime, locale: Locale): String? = try {
        now.format(DateTimeFormatter.ofPattern(pattern, locale))
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: java.time.DateTimeException) {
        null
    }

    /** Count with a no-break space between groups of three ("12 345"), like F10's match line. */
    fun count(n: Int): String = n.toString().reversed().chunked(3).joinToString("\u00A0").reversed()

    /** Local date and time of [instant], for example "20 Dec 14:05". */
    fun dateTime(instant: Instant, locale: Locale, zone: ZoneId = ZoneId.systemDefault()): String =
        instant.atZone(zone).format(DateTimeFormatter.ofPattern("d MMM HH:mm", locale))

    /** 24 hour time, "07:00". */
    fun time(t: LocalTime): String = "%02d:%02d".format(Locale.ROOT, t.hour, t.minute)

    /** Coordinate with 4 decimals and a `.` separator. */
    fun coordinate(value: Double): String = "%.4f".format(Locale.ROOT, value)

    /** 0.05 → "5 %". */
    fun percent(level: Float): String = "${(level * 100).roundToInt()} %"

    /** 500 → "500 MB", 1500 → "1.5 GB", 4096 → "4 GB". */
    fun megabytes(mb: Int): String = when {
        mb < 1000 -> "$mb MB"
        mb == 4096 -> "4 GB"
        else -> "%s GB".format(Locale.ROOT, trim(mb / 1000.0))
    }

    /** Bytes as MB or GB with one decimal at most. */
    fun bytes(bytes: Long): String {
        val mb = bytes / 1_000_000.0
        return if (mb < 1000) "${trim(mb)} MB" else "${trim(mb / 1000)} GB"
    }

    private fun trim(v: Double): String {
        val s = "%.1f".format(Locale.ROOT, v)
        return if (s.endsWith(".0")) s.dropLast(2) else s
    }
}
