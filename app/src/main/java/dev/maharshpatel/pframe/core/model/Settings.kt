package dev.maharshpatel.pframe.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * Every setting of PFrame, as one immutable value (F00 section 5). Defaults are the product
 * spec's settings catalog. F01 stores it; everyone else reads it from
 * `SettingsRepository.settings` and changes it with `SettingsRepository.update`.
 *
 * Numeric limits are in [SettingsLimits]; F01 clamps to them when storing.
 *
 * `toString()` of [Server] and [HeaderPair] masks secrets, so a [Settings] can be logged by
 * accident without leaking the API key (CON-7).
 */
@Serializable
data class Settings(
    /** Immich server connection. */
    val server: Server = Server(),
    /** Which photos to show. */
    val photos: Photos = Photos(),
    /** Slideshow timing and look. */
    val slideshow: Slideshow = Slideshow(),
    /** Clock, date, weather and photo info overlays. */
    val overlays: Overlays = Overlays(),
    /** Weather place, units and service URLs. */
    val weather: Weather = Weather(),
    /** Active hours. */
    val schedule: Schedule = Schedule(),
    /** Screen brightness. */
    val display: Display = Display(),
    /** Startup, restart, Home app and cache. */
    val system: System = System(),
) {

    /**
     * Immich server connection (CON-1, CON-2, CON-7).
     *
     * @property url normalised server URL without `/api`, for example `https://photos.example.com`;
     *   empty until setup.
     * @property headers custom headers sent with every Immich request, in order. Values are secret.
     * @property apiKey Immich API key. Secret: kept in memory and stored only encrypted (F01).
     * @property isConfigured true once Test connection passed with the saved values.
     */
    @Serializable
    data class Server(
        val url: String = "",
        val headers: List<HeaderPair> = emptyList(),
        val apiKey: String = "",
        val isConfigured: Boolean = false,
    ) {
        /** Masks the API key and header values. */
        override fun toString(): String =
            "Server(url=$url, headers=$headers, apiKey=${if (apiKey.isEmpty()) "" else "***"}, isConfigured=$isConfigured)"
    }

    /**
     * Photo sources and order (SRC-1 to SRC-13, SLD-9). Turned into a search with
     * [PoolQuery.from].
     *
     * @property useAllPhotos show every photo (SRC-1); album, people and favorites are ignored.
     * @property albumIds albums to show (SRC-2).
     * @property personIds people to show (SRC-3).
     * @property favoritesOnly favorites as a source (SRC-4).
     * @property memories "On this day" memories (SRC-13).
     * @property includeArchived also show archived photos (SRC-4).
     * @property excludedAlbumIds never show photos in these albums (SRC-5).
     * @property excludedPersonIds never show photos of these people (SRC-11).
     * @property skipHiddenPeople skip photos that show a person hidden in Immich. Checked per photo
     *   at display time from the photo's details, so it does not change the pool query.
     * @property dateFilter optional date filter (SRC-6).
     * @property minRating optional minimum star rating 1..5 (SRC-7), null for off.
     * @property order shuffle or newest first (SLD-9).
     * @property refreshHours pool refresh interval in hours (SRC-10).
     */
    @Serializable
    data class Photos(
        val useAllPhotos: Boolean = true,
        val albumIds: Set<String> = emptySet(),
        val personIds: Set<String> = emptySet(),
        val favoritesOnly: Boolean = false,
        val memories: MemoriesMode = MemoriesMode.MixIn,
        val includeArchived: Boolean = false,
        val excludedAlbumIds: Set<String> = emptySet(),
        val excludedPersonIds: Set<String> = emptySet(),
        val skipHiddenPeople: Boolean = true,
        val dateFilter: DateFilter = DateFilter.None,
        val minRating: Int? = null,
        val order: PhotoOrder = PhotoOrder.Shuffle,
        val refreshHours: Int = 12,
    )

    /**
     * Slideshow timing and look (SLD-2 to SLD-6).
     *
     * @property intervalSec seconds each photo is shown, [SettingsLimits.INTERVAL_SEC].
     * @property transition transition between photos.
     * @property transitionMs transition length in ms, [SettingsLimits.TRANSITION_MS].
     * @property fitMode how photos fill the screen.
     * @property blurStrength blur of the background fill for [FitMode.FitBlur].
     * @property splitPortraits show two portrait photos side by side.
     */
    @Serializable
    data class Slideshow(
        val intervalSec: Int = 45,
        val transition: Transition = Transition.Crossfade,
        val transitionMs: Int = 2000,
        val fitMode: FitMode = FitMode.FitBlur,
        val blurStrength: BlurStrength = BlurStrength.Medium,
        val splitPortraits: Boolean = true,
    )

    /**
     * Overlays (OVL-1 to OVL-6).
     *
     * @property clock show the clock block.
     * @property use24h 24 hour clock.
     * @property datePattern `DateTimeFormatter` pattern for the date under the clock.
     * @property weather show the weather row.
     * @property photoDate show the date a photo was taken.
     * @property photoPlace show where a photo was taken.
     * @property photoPeople show the people in a photo.
     * @property photoDescription show a photo's description.
     * @property clockCorner corner of the clock block.
     * @property infoCorner corner of the photo info block.
     * @property style background behind overlay text.
     * @property textSize overlay text size.
     * @property textColor overlay text colour: plain white, or picked per block from the photo.
     */
    @Serializable
    data class Overlays(
        val clock: Boolean = true,
        val use24h: Boolean = false,
        val datePattern: String = DEFAULT_DATE_PATTERN,
        val weather: Boolean = true,
        val photoDate: Boolean = true,
        val photoPlace: Boolean = true,
        val photoPeople: Boolean = false,
        val photoDescription: Boolean = false,
        val clockCorner: Corner = Corner.BottomLeft,
        val infoCorner: Corner = Corner.BottomRight,
        val style: OverlayStyle = OverlayStyle.Blur,
        val textSize: TextSize = TextSize.Medium,
        val textColor: OverlayTextColor = OverlayTextColor.Auto,
    ) {
        /** Companion with the default date pattern. */
        companion object {
            /** Default and fallback date pattern (OVL-1, F06). */
            const val DEFAULT_DATE_PATTERN = "EEE, d MMM"
        }
    }

    /**
     * Weather (WTH-1 to WTH-6).
     *
     * @property place chosen place, null until set (weather hidden while null).
     * @property units metric or imperial.
     * @property apiUrl Open-Meteo forecast base URL; PFrame appends the query.
     * @property geocodingUrl Open-Meteo geocoding base URL.
     */
    @Serializable
    data class Weather(
        val place: Place? = null,
        val units: Units = Units.Metric,
        val apiUrl: String = DEFAULT_API_URL,
        val geocodingUrl: String = DEFAULT_GEOCODING_URL,
    ) {
        /** Companion with the default service URLs. */
        companion object {
            /** Default forecast URL (WTH-1). */
            const val DEFAULT_API_URL = "https://api.open-meteo.com/v1/forecast"

            /** Default geocoding URL (WTH-2). */
            const val DEFAULT_GEOCODING_URL = "https://geocoding-api.open-meteo.com/v1/search"
        }
    }

    /**
     * Active hours (SCH-1).
     *
     * @property enabled false means always active.
     * @property days window per day; null means inactive all that day. Used only when [enabled].
     * @property inactiveMode what happens outside the windows.
     * @property dimLevel window brightness while dimmed, [SettingsLimits.DIM_LEVEL].
     */
    @Serializable
    data class Schedule(
        val enabled: Boolean = false,
        val days: Map<DayOfWeek, ActiveWindow?> = DEFAULT_DAYS,
        val inactiveMode: InactiveMode = InactiveMode.ScreenOff,
        val dimLevel: Float = 0.05f,
    ) {
        /** Companion with the default week. */
        companion object {
            /** 07:00 to 22:00 every day. */
            val DEFAULT_DAYS: Map<DayOfWeek, ActiveWindow?> = DayOfWeek.entries.associateWith {
                ActiveWindow(LocalTime.of(7, 0), LocalTime.of(22, 0))
            }
        }
    }

    /**
     * Display (SCH-3).
     *
     * @property brightness brightness while PFrame is in front.
     */
    @Serializable
    data class Display(
        val brightness: Brightness = Brightness.System,
    )

    /**
     * System behaviour (BOOT-1 to BOOT-7, OFF-1).
     *
     * @property startOnBoot open PFrame after the frame boots.
     * @property bootDelaySec seconds to wait after boot, [SettingsLimits.BOOT_DELAY_SEC].
     * @property restartAfterCrash reopen after a crash or kill.
     * @property useAsHome PFrame is the Home app.
     * @property previousHome flattened `ComponentName` of the Home app before PFrame, or null.
     * @property cacheMb image disk cache size in MB, [SettingsLimits.CACHE_MB].
     * @property setupHintShown the "swipe down for settings" hint was dismissed.
     * @property frameMode dedicated frame (kiosk) behaviour; see
     *   [dev.maharshpatel.pframe.core.contracts.DeviceMode].
     */
    @Serializable
    data class System(
        val startOnBoot: Boolean = true,
        val bootDelaySec: Int = 5,
        val restartAfterCrash: Boolean = true,
        val useAsHome: Boolean = false,
        val previousHome: String? = null,
        val cacheMb: Int = 500,
        val setupHintShown: Boolean = false,
        val frameMode: FrameMode = FrameMode.Auto,
    )
}

/**
 * Allowed ranges of numeric settings (F00 section 5). F01 clamps stored values to these;
 * F09 uses them for sliders.
 */
object SettingsLimits {
    /** [Settings.Slideshow.intervalSec]. */
    val INTERVAL_SEC = 10..600

    /** [Settings.Slideshow.transitionMs]. */
    val TRANSITION_MS = 500..5000

    /** [Settings.Photos.minRating] when set. */
    val MIN_RATING = 1..5

    /** [Settings.Photos.refreshHours]. */
    val REFRESH_HOURS = 1..168

    /** [Settings.Schedule.dimLevel]. */
    val DIM_LEVEL = 0.01f..0.5f

    /** [Brightness.Manual.level]. */
    val BRIGHTNESS = 0.01f..1f

    /** [Settings.System.bootDelaySec]. */
    val BOOT_DELAY_SEC = 0..60

    /** [Settings.System.cacheMb]. */
    val CACHE_MB = 100..4096
}

/**
 * One custom HTTP header sent to the Immich host (CON-2). The value is secret.
 *
 * @property name header name (RFC 7230 token, validated by F01).
 * @property value header value, stored encrypted.
 */
@Serializable
data class HeaderPair(val name: String, val value: String) {
    /** Masks the value. */
    override fun toString(): String = "HeaderPair(name=$name, value=***)"
}

/** Memories ("On this day") mode (SRC-13). */
@Serializable
enum class MemoriesMode {
    /** No memories. */
    Off,

    /** Today's memories are mixed into the normal order (default). */
    MixIn,

    /** Today's memories are shown first and repeat until the day ends. */
    First,
}

/** Optional date filter on when photos were taken (SRC-6). */
@Serializable
sealed interface DateFilter {

    /** No date filter. */
    @Serializable
    @SerialName("none")
    data object None : DateFilter

    /** Only photos taken in the last [days] days. */
    @Serializable
    @SerialName("lastDays")
    data class LastDays(val days: Int) : DateFilter

    /** Only photos taken between [from] and [to], both inclusive; either end may be open. */
    @Serializable
    @SerialName("between")
    data class Between(
        @Serializable(with = LocalDateSerializer::class) val from: LocalDate? = null,
        @Serializable(with = LocalDateSerializer::class) val to: LocalDate? = null,
    ) : DateFilter
}

/** Photo order (SLD-9). */
@Serializable
enum class PhotoOrder {
    /** Random order, stable across restarts (default). */
    Shuffle,

    /** Newest photo first (P2). */
    NewestFirst,
}

/** Transition between photos (SLD-3). */
@Serializable
enum class Transition {
    /** Crossfade (default). */
    Crossfade,

    /** Slide in from the side. */
    Slide,

    /** Instant swap. */
    None,
}

/** How a photo fills the screen (SLD-4). */
@Serializable
enum class FitMode {
    /** Whole photo, empty space filled with a blurred copy (default). */
    FitBlur,

    /** Fill the screen, cropping the photo. */
    FillCrop,
}

/** Background blur strength for [FitMode.FitBlur] (SLD-4). */
@Serializable
enum class BlurStrength {
    /** Light blur. */
    Light,

    /** Medium blur (default). */
    Medium,

    /** Strong blur. */
    Strong,
}

/** A screen corner, for overlay placement (OVL-4). */
@Serializable
enum class Corner {
    /** Top left. */
    TopLeft,

    /** Top right. */
    TopRight,

    /** Bottom left. */
    BottomLeft,

    /** Bottom right. */
    BottomRight,
}

/** Background behind overlay text (OVL-5). */
@Serializable
enum class OverlayStyle {
    /** Text with shadow only. */
    None,

    /** Dark rounded panel. */
    Solid,

    /** Panel filled with the blurred photo (default). */
    Blur,
}

/** Overlay text colour (cosmetic pass 2026-12-20, F06). */
@Serializable
enum class OverlayTextColor {
    /** White text with a dark shadow. */
    White,

    /**
     * Pastel colour picked per overlay block from the photo under it (light on dark areas,
     * deep on bright areas), keeping at least 4.5:1 contrast (default).
     */
    Auto,
}

/** Overlay text size (OVL-5). */
@Serializable
enum class TextSize {
    /** Small. */
    Small,

    /** Medium (default). */
    Medium,

    /** Large. */
    Large,
}

/** Weather units (WTH-5). */
@Serializable
enum class Units {
    /** Celsius (default). */
    Metric,

    /** Fahrenheit. */
    Imperial,
}

/**
 * A place for the weather (WTH-2).
 *
 * @property name display name, or `"lat, lon"` for typed coordinates.
 * @property admin1 region or state, if known.
 * @property country country name, if known.
 * @property lat latitude, -90..90.
 * @property lon longitude, -180..180.
 * @property timezone IANA time zone, or null to let the forecast use `timezone=auto`.
 */
@Serializable
data class Place(
    val name: String,
    val admin1: String? = null,
    val country: String? = null,
    val lat: Double,
    val lon: Double,
    val timezone: String? = null,
)

/**
 * Active time window of one day (SCH-1). If [end] is before [start] the window crosses
 * midnight (22:00 to 06:00 means active overnight).
 *
 * @property start start time, inclusive.
 * @property end end time, exclusive.
 */
@Serializable
data class ActiveWindow(
    @Serializable(with = LocalTimeSerializer::class) val start: LocalTime,
    @Serializable(with = LocalTimeSerializer::class) val end: LocalTime,
)

/** What happens outside active hours (SCH-1). */
@Serializable
enum class InactiveMode {
    /** Screen off (with root), or a black layer at lowest brightness (default). */
    ScreenOff,

    /** Keep showing photos at [Settings.Schedule.dimLevel]. */
    Dimmed,
}

/** Screen brightness while PFrame is in front (SCH-3). */
@Serializable
sealed interface Brightness {

    /** Use the system brightness (default). */
    @Serializable
    @SerialName("system")
    data object System : Brightness

    /** Fixed window brightness [level], [SettingsLimits.BRIGHTNESS]. */
    @Serializable
    @SerialName("manual")
    data class Manual(val level: Float) : Brightness

    /** From the light sensor (P2). */
    @Serializable
    @SerialName("auto")
    data object Auto : Brightness
}
