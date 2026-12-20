package dev.maharshpatel.pframe.settings

import androidx.annotation.StringRes
import dev.maharshpatel.pframe.R

/** The settings groups, in the order the left pane lists them (F09 section 1). */
enum class SettingsGroup(@param:StringRes val title: Int) {
    /** Immich connection. */
    Server(R.string.settings_group_server),

    /** Photo sources and filters. */
    Photos(R.string.settings_group_photos),

    /** Slideshow timing and look. */
    Slideshow(R.string.settings_group_slideshow),

    /** Clock, date, weather and photo info overlays. */
    Overlays(R.string.settings_group_overlays),

    /** Weather place, units and service. */
    Weather(R.string.settings_group_weather),

    /** Active hours and brightness. */
    Schedule(R.string.settings_group_schedule),

    /** Startup, Home app, root, cache, files, log, exit. */
    System(R.string.settings_group_system),

    /** Versions, device ID, licences. */
    About(R.string.settings_group_about),
}

/**
 * One row of the product spec's settings catalog and the control that edits it.
 *
 * @property id control id; the control carries the test tag [tag].
 * @property group the group that shows it.
 */
data class CatalogRow(val id: String, val group: SettingsGroup) {
    /** Test tag of the row's control. */
    val tag: String get() = SettingsTags.row(id)
}

/** Test tags of the settings screens. */
object SettingsTags {
    /** Prefix of every catalog row's control. */
    const val ROW_PREFIX = "settings_row:"

    /** One-column layout: the list of groups. */
    const val GROUP_LIST = "settings_group_list"

    /** One-column layout: back arrow of a group's page. */
    const val GROUP_BACK = "settings_group_back"

    /** Close button. */
    const val CLOSE = "settings_close"

    /** Leave dialog (Test connection on leave). */
    const val LEAVE_DIALOG = "settings_leave_dialog"

    /** "Fix" in the leave dialog. */
    const val LEAVE_FIX = "settings_leave_fix"

    /** "Discard server changes" in the leave dialog. */
    const val LEAVE_DISCARD = "settings_leave_discard"

    /** Log viewer list. */
    const val LOG_LIST = "settings_log_list"

    /** Label of every segmented choice segment (also F10's Memories choice). */
    const val SEGMENT_LABEL = dev.maharshpatel.pframe.pickers.PickerTags.SEGMENT_LABEL

    /** Value bubble above a slider thumb while it is pressed or dragged. */
    const val SLIDER_BUBBLE = "settings_slider_bubble"

    /** Tag of the control of catalog row [id]. */
    fun row(id: String): String = ROW_PREFIX + id

    /** Tag of group [group] in the left pane. */
    fun group(group: SettingsGroup): String = "settings_group:${group.name}"
}

/**
 * Every row of the product spec's settings catalog, in group order (F09 section 3). Each id
 * must be rendered (as a test tag) by its group's pane; `SettingsCatalogTest` checks it.
 */
object SettingsCatalog {

    /** Row ids, grouped. */
    val rows: List<CatalogRow> = listOf(
        SettingsGroup.Server to listOf("server_url", "api_key", "custom_headers", "test_connection", "run_setup"),
        SettingsGroup.Photos to listOf("sources", "date_range", "min_rating", "order", "refresh_every", "refresh_now"),
        SettingsGroup.Slideshow to listOf(
            "interval", "transition", "transition_length", "fit_mode", "blur_strength", "split_portraits",
        ),
        SettingsGroup.Overlays to listOf(
            "clock", "date_format", "weather_overlay", "photo_date", "photo_place", "photo_people",
            "photo_description", "clock_corner", "info_corner", "overlay_style", "text_size", "text_color",
            "overlay_preview",
        ),
        SettingsGroup.Weather to listOf("location", "units", "weather_api_url"),
        SettingsGroup.Schedule to listOf("active_hours", "inactive_mode", "brightness"),
        SettingsGroup.System to listOf(
            "frame_mode", "start_on_boot", "boot_delay", "restart_after_crash", "use_as_home", "root_status", "cache_size",
            "open_android_settings", "open_home_chooser", "export_settings", "import_settings", "view_log", "exit",
        ),
        SettingsGroup.About to listOf("app_version", "immich_version", "device_id", "licences"),
    ).flatMap { (group, ids) -> ids.map { CatalogRow(it, group) } }

    /** Rows of [group], in order. */
    fun rowsOf(group: SettingsGroup): List<CatalogRow> = rows.filter { it.group == group }

    /** Date patterns offered for the date under the clock (OVL-1). */
    val DATE_PATTERNS: List<String> = listOf("EEE, d MMM", "EEEE, d MMMM", "d/M/yyyy", "M/d/yyyy", "yyyy-MM-dd")

    /** Interval slider steps in seconds: 10, 15, 20, 30, 45 s, 1, 2, 3, 5, 10 min. */
    val INTERVAL_STEPS: List<Int> = listOf(10, 15, 20, 30, 45, 60, 120, 180, 300, 600)

    /** Cache size slider steps in MB, 100 MB to 4 GB. */
    val CACHE_STEPS: List<Int> = listOf(100, 250, 500, 1000, 1500, 2000, 3000, 4096)

    /** "Refresh every" choices in hours. */
    val REFRESH_HOURS: List<Int> = listOf(6, 12, 24)

    /** Index of the step in [steps] closest to [value] (ties go to the lower step). */
    fun nearestStep(steps: List<Int>, value: Int): Int =
        steps.indices.minBy { kotlin.math.abs(steps[it] - value) }
}
