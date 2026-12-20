package dev.maharshpatel.pframe.core.store

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.ActiveWindow
import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.DateFilter
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.DayOfWeek

/**
 * The API key and header values, stored encrypted as one JSON object under
 * [SettingsKeys.SECRETS] (F01 section 2).
 *
 * @property apiKey Immich API key.
 * @property headerValues header values, in the order of `server.headerNames`.
 */
@Serializable
internal data class StoredSecrets(
    val apiKey: String = "",
    val headerValues: List<String> = emptyList(),
) {
    /** True when there is nothing to store. */
    val isEmpty: Boolean get() = apiKey.isEmpty() && headerValues.all { it.isEmpty() }

    /** Masks the values. */
    override fun toString(): String = "StoredSecrets(***)"

    /** Companion with the conversion from settings. */
    companion object {
        /** The secrets of [server]. */
        fun of(server: Settings.Server) = StoredSecrets(server.apiKey, server.headers.map { it.value })
    }
}

/** DataStore keys, one per leaf setting, named `group.field` (F01 section 2). */
internal object SettingsKeys {
    const val CURRENT_SCHEMA = 1

    val SCHEMA_VERSION = intPreferencesKey("schemaVersion")

    val SERVER_URL = stringPreferencesKey("server.url")
    val SERVER_HEADER_NAMES = stringPreferencesKey("server.headerNames")
    val SECRETS = stringPreferencesKey("server.secrets")
    val SERVER_IS_CONFIGURED = booleanPreferencesKey("server.isConfigured")

    val PHOTOS_USE_ALL = booleanPreferencesKey("photos.useAllPhotos")
    val PHOTOS_ALBUM_IDS = stringSetPreferencesKey("photos.albumIds")
    val PHOTOS_PERSON_IDS = stringSetPreferencesKey("photos.personIds")
    val PHOTOS_FAVORITES_ONLY = booleanPreferencesKey("photos.favoritesOnly")
    val PHOTOS_MEMORIES = stringPreferencesKey("photos.memories")
    val PHOTOS_INCLUDE_ARCHIVED = booleanPreferencesKey("photos.includeArchived")
    val PHOTOS_EXCLUDED_ALBUM_IDS = stringSetPreferencesKey("photos.excludedAlbumIds")
    val PHOTOS_EXCLUDED_PERSON_IDS = stringSetPreferencesKey("photos.excludedPersonIds")
    val PHOTOS_SKIP_HIDDEN_PEOPLE = booleanPreferencesKey("photos.skipHiddenPeople")
    val PHOTOS_DATE_FILTER = stringPreferencesKey("photos.dateFilter")
    val PHOTOS_MIN_RATING = intPreferencesKey("photos.minRating")
    val PHOTOS_ORDER = stringPreferencesKey("photos.order")
    val PHOTOS_REFRESH_HOURS = intPreferencesKey("photos.refreshHours")

    val SLIDESHOW_INTERVAL_SEC = intPreferencesKey("slideshow.intervalSec")
    val SLIDESHOW_TRANSITION = stringPreferencesKey("slideshow.transition")
    val SLIDESHOW_TRANSITION_MS = intPreferencesKey("slideshow.transitionMs")
    val SLIDESHOW_FIT_MODE = stringPreferencesKey("slideshow.fitMode")
    val SLIDESHOW_BLUR_STRENGTH = stringPreferencesKey("slideshow.blurStrength")
    val SLIDESHOW_SPLIT_PORTRAITS = booleanPreferencesKey("slideshow.splitPortraits")

    val OVERLAYS_CLOCK = booleanPreferencesKey("overlays.clock")
    val OVERLAYS_USE_24H = booleanPreferencesKey("overlays.use24h")
    val OVERLAYS_DATE_PATTERN = stringPreferencesKey("overlays.datePattern")
    val OVERLAYS_WEATHER = booleanPreferencesKey("overlays.weather")
    val OVERLAYS_PHOTO_DATE = booleanPreferencesKey("overlays.photoDate")
    val OVERLAYS_PHOTO_PLACE = booleanPreferencesKey("overlays.photoPlace")
    val OVERLAYS_PHOTO_PEOPLE = booleanPreferencesKey("overlays.photoPeople")
    val OVERLAYS_PHOTO_DESCRIPTION = booleanPreferencesKey("overlays.photoDescription")
    val OVERLAYS_CLOCK_CORNER = stringPreferencesKey("overlays.clockCorner")
    val OVERLAYS_INFO_CORNER = stringPreferencesKey("overlays.infoCorner")
    val OVERLAYS_STYLE = stringPreferencesKey("overlays.style")
    val OVERLAYS_TEXT_SIZE = stringPreferencesKey("overlays.textSize")
    val OVERLAYS_TEXT_COLOR = stringPreferencesKey("overlays.textColor")

    val WEATHER_PLACE = stringPreferencesKey("weather.place")
    val WEATHER_UNITS = stringPreferencesKey("weather.units")
    val WEATHER_API_URL = stringPreferencesKey("weather.apiUrl")
    val WEATHER_GEOCODING_URL = stringPreferencesKey("weather.geocodingUrl")

    val SCHEDULE_ENABLED = booleanPreferencesKey("schedule.enabled")
    val SCHEDULE_DAYS = stringPreferencesKey("schedule.days")
    val SCHEDULE_INACTIVE_MODE = stringPreferencesKey("schedule.inactiveMode")
    val SCHEDULE_DIM_LEVEL = floatPreferencesKey("schedule.dimLevel")

    val DISPLAY_BRIGHTNESS = stringPreferencesKey("display.brightness")

    val SYSTEM_START_ON_BOOT = booleanPreferencesKey("system.startOnBoot")
    val SYSTEM_BOOT_DELAY_SEC = intPreferencesKey("system.bootDelaySec")
    val SYSTEM_RESTART_AFTER_CRASH = booleanPreferencesKey("system.restartAfterCrash")
    val SYSTEM_USE_AS_HOME = booleanPreferencesKey("system.useAsHome")
    val SYSTEM_PREVIOUS_HOME = stringPreferencesKey("system.previousHome")
    val SYSTEM_CACHE_MB = intPreferencesKey("system.cacheMb")
    val SYSTEM_SETUP_HINT_SHOWN = booleanPreferencesKey("system.setupHintShown")
    val SYSTEM_FRAME_MODE = stringPreferencesKey("system.frameMode")

    /** Every non-secret key the codec writes; keys absent from an encoding are removed. */
    val PLAIN: List<Preferences.Key<*>> = listOf(
        SCHEMA_VERSION, SERVER_URL, SERVER_HEADER_NAMES, SERVER_IS_CONFIGURED,
        PHOTOS_USE_ALL, PHOTOS_ALBUM_IDS, PHOTOS_PERSON_IDS, PHOTOS_FAVORITES_ONLY, PHOTOS_MEMORIES,
        PHOTOS_INCLUDE_ARCHIVED, PHOTOS_EXCLUDED_ALBUM_IDS, PHOTOS_EXCLUDED_PERSON_IDS, PHOTOS_SKIP_HIDDEN_PEOPLE,
        PHOTOS_DATE_FILTER,
        PHOTOS_MIN_RATING, PHOTOS_ORDER, PHOTOS_REFRESH_HOURS,
        SLIDESHOW_INTERVAL_SEC, SLIDESHOW_TRANSITION, SLIDESHOW_TRANSITION_MS, SLIDESHOW_FIT_MODE,
        SLIDESHOW_BLUR_STRENGTH, SLIDESHOW_SPLIT_PORTRAITS,
        OVERLAYS_CLOCK, OVERLAYS_USE_24H, OVERLAYS_DATE_PATTERN, OVERLAYS_WEATHER, OVERLAYS_PHOTO_DATE,
        OVERLAYS_PHOTO_PLACE, OVERLAYS_PHOTO_PEOPLE, OVERLAYS_PHOTO_DESCRIPTION, OVERLAYS_CLOCK_CORNER,
        OVERLAYS_INFO_CORNER, OVERLAYS_STYLE, OVERLAYS_TEXT_SIZE, OVERLAYS_TEXT_COLOR,
        WEATHER_PLACE, WEATHER_UNITS, WEATHER_API_URL, WEATHER_GEOCODING_URL,
        SCHEDULE_ENABLED, SCHEDULE_DAYS, SCHEDULE_INACTIVE_MODE, SCHEDULE_DIM_LEVEL,
        DISPLAY_BRIGHTNESS,
        SYSTEM_START_ON_BOOT, SYSTEM_BOOT_DELAY_SEC, SYSTEM_RESTART_AFTER_CRASH, SYSTEM_USE_AS_HOME,
        SYSTEM_PREVIOUS_HOME, SYSTEM_CACHE_MB, SYSTEM_SETUP_HINT_SHOWN, SYSTEM_FRAME_MODE,
    )
}

/**
 * Converts [Settings] to and from DataStore preferences, without secrets (F01 section 2).
 * Sets as string sets, enums by `name`, `Place`, `schedule.days`, `photos.dateFilter` and
 * `display.brightness` as JSON strings. A missing key means the F00 default; an unknown enum
 * name or unreadable JSON falls back to the default with a warning.
 */
internal object SettingsCodec {

    private const val TAG = "SettingsCodec"

    /** JSON for values inside DataStore strings. */
    val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val headerNamesSerializer = ListSerializer(String.serializer())
    private val daysSerializer: KSerializer<Map<String, ActiveWindow?>> =
        MapSerializer(String.serializer(), ActiveWindow.serializer().nullable)

    /** Every non-secret value of [s] by key; null settings have no entry. */
    fun encode(s: Settings): Map<Preferences.Key<*>, Any> {
        val k = SettingsKeys
        val m = LinkedHashMap<Preferences.Key<*>, Any>()
        m[k.SCHEMA_VERSION] = SettingsKeys.CURRENT_SCHEMA
        m[k.SERVER_URL] = s.server.url
        m[k.SERVER_HEADER_NAMES] = json.encodeToString(headerNamesSerializer, s.server.headers.map { it.name })
        m[k.SERVER_IS_CONFIGURED] = s.server.isConfigured

        with(s.photos) {
            m[k.PHOTOS_USE_ALL] = useAllPhotos
            m[k.PHOTOS_ALBUM_IDS] = albumIds
            m[k.PHOTOS_PERSON_IDS] = personIds
            m[k.PHOTOS_FAVORITES_ONLY] = favoritesOnly
            m[k.PHOTOS_MEMORIES] = memories.name
            m[k.PHOTOS_INCLUDE_ARCHIVED] = includeArchived
            m[k.PHOTOS_EXCLUDED_ALBUM_IDS] = excludedAlbumIds
            m[k.PHOTOS_EXCLUDED_PERSON_IDS] = excludedPersonIds
            m[k.PHOTOS_SKIP_HIDDEN_PEOPLE] = skipHiddenPeople
            m[k.PHOTOS_DATE_FILTER] = json.encodeToString(DateFilter.serializer(), dateFilter)
            minRating?.let { m[k.PHOTOS_MIN_RATING] = it }
            m[k.PHOTOS_ORDER] = order.name
            m[k.PHOTOS_REFRESH_HOURS] = refreshHours
        }
        with(s.slideshow) {
            m[k.SLIDESHOW_INTERVAL_SEC] = intervalSec
            m[k.SLIDESHOW_TRANSITION] = transition.name
            m[k.SLIDESHOW_TRANSITION_MS] = transitionMs
            m[k.SLIDESHOW_FIT_MODE] = fitMode.name
            m[k.SLIDESHOW_BLUR_STRENGTH] = blurStrength.name
            m[k.SLIDESHOW_SPLIT_PORTRAITS] = splitPortraits
        }
        with(s.overlays) {
            m[k.OVERLAYS_CLOCK] = clock
            m[k.OVERLAYS_USE_24H] = use24h
            m[k.OVERLAYS_DATE_PATTERN] = datePattern
            m[k.OVERLAYS_WEATHER] = weather
            m[k.OVERLAYS_PHOTO_DATE] = photoDate
            m[k.OVERLAYS_PHOTO_PLACE] = photoPlace
            m[k.OVERLAYS_PHOTO_PEOPLE] = photoPeople
            m[k.OVERLAYS_PHOTO_DESCRIPTION] = photoDescription
            m[k.OVERLAYS_CLOCK_CORNER] = clockCorner.name
            m[k.OVERLAYS_INFO_CORNER] = infoCorner.name
            m[k.OVERLAYS_STYLE] = style.name
            m[k.OVERLAYS_TEXT_SIZE] = textSize.name
            m[k.OVERLAYS_TEXT_COLOR] = textColor.name
        }
        with(s.weather) {
            place?.let { m[k.WEATHER_PLACE] = json.encodeToString(Place.serializer(), it) }
            m[k.WEATHER_UNITS] = units.name
            m[k.WEATHER_API_URL] = apiUrl
            m[k.WEATHER_GEOCODING_URL] = geocodingUrl
        }
        with(s.schedule) {
            m[k.SCHEDULE_ENABLED] = enabled
            m[k.SCHEDULE_DAYS] = json.encodeToString(daysSerializer, days.mapKeys { it.key.name })
            m[k.SCHEDULE_INACTIVE_MODE] = inactiveMode.name
            m[k.SCHEDULE_DIM_LEVEL] = dimLevel
        }
        m[k.DISPLAY_BRIGHTNESS] = json.encodeToString(Brightness.serializer(), s.display.brightness)
        with(s.system) {
            m[k.SYSTEM_START_ON_BOOT] = startOnBoot
            m[k.SYSTEM_BOOT_DELAY_SEC] = bootDelaySec
            m[k.SYSTEM_RESTART_AFTER_CRASH] = restartAfterCrash
            m[k.SYSTEM_USE_AS_HOME] = useAsHome
            previousHome?.let { m[k.SYSTEM_PREVIOUS_HOME] = it }
            m[k.SYSTEM_CACHE_MB] = cacheMb
            m[k.SYSTEM_SETUP_HINT_SHOWN] = setupHintShown
            m[k.SYSTEM_FRAME_MODE] = frameMode.name
        }
        return m
    }

    /**
     * Writes [encoded] into [prefs], touching only keys whose value differs and removing
     * known keys that [encoded] lacks.
     *
     * @return number of keys changed.
     */
    fun applyDiff(prefs: MutablePreferences, encoded: Map<Preferences.Key<*>, Any>): Int {
        var changed = 0
        for (key in SettingsKeys.PLAIN) {
            val value = encoded[key]
            if (value == null) {
                if (prefs.contains(key)) {
                    prefs.remove(key)
                    changed++
                }
            } else if (prefs[key] != value) {
                @Suppress("UNCHECKED_CAST")
                prefs[key as Preferences.Key<Any>] = value
                changed++
            }
        }
        return changed
    }

    /** Reads [prefs] into [Settings], with [secrets] for the API key and header values. */
    fun decode(prefs: Preferences, secrets: StoredSecrets): Settings {
        val k = SettingsKeys
        val d = Settings()
        val names = prefs[k.SERVER_HEADER_NAMES]
            ?.let { readJson(it, headerNamesSerializer, "server.headerNames") } ?: emptyList()
        val server = Settings.Server(
            url = prefs[k.SERVER_URL] ?: d.server.url,
            headers = names.mapIndexed { i, n -> HeaderPair(n, secrets.headerValues.getOrElse(i) { "" }) },
            apiKey = secrets.apiKey,
            isConfigured = prefs[k.SERVER_IS_CONFIGURED] ?: d.server.isConfigured,
        )
        val photos = with(d.photos) {
            Settings.Photos(
                useAllPhotos = prefs[k.PHOTOS_USE_ALL] ?: useAllPhotos,
                albumIds = prefs[k.PHOTOS_ALBUM_IDS] ?: albumIds,
                personIds = prefs[k.PHOTOS_PERSON_IDS] ?: personIds,
                favoritesOnly = prefs[k.PHOTOS_FAVORITES_ONLY] ?: favoritesOnly,
                memories = enumOr(prefs, k.PHOTOS_MEMORIES, memories),
                includeArchived = prefs[k.PHOTOS_INCLUDE_ARCHIVED] ?: includeArchived,
                excludedAlbumIds = prefs[k.PHOTOS_EXCLUDED_ALBUM_IDS] ?: excludedAlbumIds,
                excludedPersonIds = prefs[k.PHOTOS_EXCLUDED_PERSON_IDS] ?: excludedPersonIds,
                skipHiddenPeople = prefs[k.PHOTOS_SKIP_HIDDEN_PEOPLE] ?: skipHiddenPeople,
                dateFilter = prefs[k.PHOTOS_DATE_FILTER]
                    ?.let { readJson(it, DateFilter.serializer(), "photos.dateFilter") } ?: dateFilter,
                minRating = prefs[k.PHOTOS_MIN_RATING] ?: minRating,
                order = enumOr(prefs, k.PHOTOS_ORDER, order),
                refreshHours = prefs[k.PHOTOS_REFRESH_HOURS] ?: refreshHours,
            )
        }
        val slideshow = with(d.slideshow) {
            Settings.Slideshow(
                intervalSec = prefs[k.SLIDESHOW_INTERVAL_SEC] ?: intervalSec,
                transition = enumOr(prefs, k.SLIDESHOW_TRANSITION, transition),
                transitionMs = prefs[k.SLIDESHOW_TRANSITION_MS] ?: transitionMs,
                fitMode = enumOr(prefs, k.SLIDESHOW_FIT_MODE, fitMode),
                blurStrength = enumOr(prefs, k.SLIDESHOW_BLUR_STRENGTH, blurStrength),
                splitPortraits = prefs[k.SLIDESHOW_SPLIT_PORTRAITS] ?: splitPortraits,
            )
        }
        val overlays = with(d.overlays) {
            Settings.Overlays(
                clock = prefs[k.OVERLAYS_CLOCK] ?: clock,
                use24h = prefs[k.OVERLAYS_USE_24H] ?: use24h,
                datePattern = prefs[k.OVERLAYS_DATE_PATTERN] ?: datePattern,
                weather = prefs[k.OVERLAYS_WEATHER] ?: weather,
                photoDate = prefs[k.OVERLAYS_PHOTO_DATE] ?: photoDate,
                photoPlace = prefs[k.OVERLAYS_PHOTO_PLACE] ?: photoPlace,
                photoPeople = prefs[k.OVERLAYS_PHOTO_PEOPLE] ?: photoPeople,
                photoDescription = prefs[k.OVERLAYS_PHOTO_DESCRIPTION] ?: photoDescription,
                clockCorner = enumOr(prefs, k.OVERLAYS_CLOCK_CORNER, clockCorner),
                infoCorner = enumOr(prefs, k.OVERLAYS_INFO_CORNER, infoCorner),
                style = enumOr(prefs, k.OVERLAYS_STYLE, style),
                textSize = enumOr(prefs, k.OVERLAYS_TEXT_SIZE, textSize),
                textColor = enumOr(prefs, k.OVERLAYS_TEXT_COLOR, textColor),
            )
        }
        val weather = with(d.weather) {
            Settings.Weather(
                place = prefs[k.WEATHER_PLACE]?.let { readJson(it, Place.serializer(), "weather.place") } ?: place,
                units = enumOr(prefs, k.WEATHER_UNITS, units),
                apiUrl = prefs[k.WEATHER_API_URL] ?: apiUrl,
                geocodingUrl = prefs[k.WEATHER_GEOCODING_URL] ?: geocodingUrl,
            )
        }
        val schedule = with(d.schedule) {
            Settings.Schedule(
                enabled = prefs[k.SCHEDULE_ENABLED] ?: enabled,
                days = prefs[k.SCHEDULE_DAYS]?.let { readDays(it) } ?: days,
                inactiveMode = enumOr(prefs, k.SCHEDULE_INACTIVE_MODE, inactiveMode),
                dimLevel = prefs[k.SCHEDULE_DIM_LEVEL] ?: dimLevel,
            )
        }
        val display = Settings.Display(
            brightness = prefs[k.DISPLAY_BRIGHTNESS]
                ?.let { readJson(it, Brightness.serializer(), "display.brightness") } ?: d.display.brightness,
        )
        val system = with(d.system) {
            Settings.System(
                startOnBoot = prefs[k.SYSTEM_START_ON_BOOT] ?: startOnBoot,
                bootDelaySec = prefs[k.SYSTEM_BOOT_DELAY_SEC] ?: bootDelaySec,
                restartAfterCrash = prefs[k.SYSTEM_RESTART_AFTER_CRASH] ?: restartAfterCrash,
                useAsHome = prefs[k.SYSTEM_USE_AS_HOME] ?: useAsHome,
                previousHome = prefs[k.SYSTEM_PREVIOUS_HOME] ?: previousHome,
                cacheMb = prefs[k.SYSTEM_CACHE_MB] ?: cacheMb,
                setupHintShown = prefs[k.SYSTEM_SETUP_HINT_SHOWN] ?: setupHintShown,
                frameMode = enumOr(prefs, k.SYSTEM_FRAME_MODE, frameMode),
            )
        }
        return SettingsRules.clamp(Settings(server, photos, slideshow, overlays, weather, schedule, display, system))
    }

    private inline fun <reified E : Enum<E>> enumOr(prefs: Preferences, key: Preferences.Key<String>, default: E): E {
        val name = prefs[key] ?: return default
        return enumValues<E>().firstOrNull { it.name == name } ?: default.also {
            Log.w(TAG, "unknown value for ${key.name}, using default ${default.name}")
        }
    }

    private fun <T> readJson(text: String, serializer: KSerializer<T>, what: String): T? = try {
        json.decodeFromString(serializer, text)
    } catch (e: Exception) {
        Log.w(TAG, "unreadable $what, using default: ${e.javaClass.simpleName}")
        null
    }

    private fun readDays(text: String): Map<DayOfWeek, ActiveWindow?>? {
        val raw = readJson(text, daysSerializer, "schedule.days") ?: return null
        val out = LinkedHashMap<DayOfWeek, ActiveWindow?>()
        for ((name, window) in raw) {
            val day = DayOfWeek.entries.firstOrNull { it.name == name }
            if (day == null) Log.w(TAG, "unknown day in schedule.days ignored") else out[day] = window
        }
        // Days missing from the stored map keep the default window.
        return Settings.Schedule.DEFAULT_DAYS + out
    }
}
