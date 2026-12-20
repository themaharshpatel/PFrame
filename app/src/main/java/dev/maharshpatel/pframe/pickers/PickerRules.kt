package dev.maharshpatel.pframe.pickers

import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import java.text.Normalizer
import java.util.Locale

/** What a picker chooses (F10 sections 2 and 3). */
enum class PickerKind {
    /** Albums: [Settings.Photos.albumIds] or [Settings.Photos.excludedAlbumIds]. */
    Albums,

    /** People: [Settings.Photos.personIds] or [Settings.Photos.excludedPersonIds]. */
    People,
}

/** Why a picker row cannot be selected in the current mode (F10 section 2, last rule). */
enum class PickerConflict {
    /** Selectable. */
    None,

    /** Exclude mode: the item is an include source ("Already included"). */
    AlreadyIncluded,

    /** Include mode: the item is excluded ("Already excluded"). */
    AlreadyExcluded,
}

/** Pure selection and conflict rules shared by both pickers. */
object PickerRules {

    /** The ids [photos] holds for [kind] in [mode]. */
    fun selectedIds(kind: PickerKind, mode: PickerMode, photos: Settings.Photos): Set<String> = when (kind) {
        PickerKind.Albums -> if (mode == PickerMode.Include) photos.albumIds else photos.excludedAlbumIds
        PickerKind.People -> if (mode == PickerMode.Include) photos.personIds else photos.excludedPersonIds
    }

    /** [photos] with the [kind] set of [mode] replaced by [ids]; every other field unchanged. */
    fun withSelection(kind: PickerKind, mode: PickerMode, photos: Settings.Photos, ids: Set<String>): Settings.Photos =
        when (kind) {
            PickerKind.Albums ->
                if (mode == PickerMode.Include) photos.copy(albumIds = ids) else photos.copy(excludedAlbumIds = ids)
            PickerKind.People ->
                if (mode == PickerMode.Include) photos.copy(personIds = ids) else photos.copy(excludedPersonIds = ids)
        }

    /**
     * Conflict of item [id] in [mode].
     *
     * - Include mode: an excluded item is [PickerConflict.AlreadyExcluded].
     * - Exclude mode: an included item is [PickerConflict.AlreadyIncluded], but only while
     *   "All photos" is off. With "All photos" on, the include lists are ignored by the pool
     *   (`PoolQuery.from`), so they do not block excluding (decision in `docs/DECISIONS.md`).
     */
    fun conflictOf(kind: PickerKind, mode: PickerMode, photos: Settings.Photos, id: String): PickerConflict =
        when (mode) {
            PickerMode.Include ->
                if (id in selectedIds(kind, PickerMode.Exclude, photos)) PickerConflict.AlreadyExcluded else PickerConflict.None
            PickerMode.Exclude ->
                if (!photos.useAllPhotos && id in selectedIds(kind, PickerMode.Include, photos)) {
                    PickerConflict.AlreadyIncluded
                } else {
                    PickerConflict.None
                }
        }

    /**
     * New selection after tapping [id]: selected items are always unselected; an unselected
     * item is added at the end unless it has a [conflict].
     */
    fun toggle(selected: List<String>, id: String, conflict: PickerConflict): List<String> = when {
        id in selected -> selected - id
        conflict != PickerConflict.None -> selected
        else -> selected + id
    }
}

/** Search helpers: case and accent insensitive matching (F10 section 2). */
object PickerSearch {

    private val MARKS = Regex("\\p{Mn}+")

    /** [text] lower-cased with accents removed, for comparing ("Zoë" gives "zoe"). */
    fun normalize(text: String): String =
        MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

    /** True if [name] contains [query], ignoring case, accents and surrounding blanks. */
    fun matches(name: String, query: String): Boolean {
        val q = normalize(query.trim())
        return q.isEmpty() || normalize(name).contains(q)
    }

    /** Items of [items] whose [nameOf] matches [query], order kept. */
    fun <T> filter(items: List<T>, query: String, nameOf: (T) -> String): List<T> {
        val q = normalize(query.trim())
        if (q.isEmpty()) return items
        return items.filter { normalize(nameOf(it)).contains(q) }
    }
}

/**
 * [count] with a space between groups of three digits, as the spec writes it ("12 345").
 * Uses a no-break space so a count never wraps.
 */
fun formatCount(count: Int): String {
    val digits = kotlin.math.abs(count.toLong()).toString()
    val grouped = digits.reversed().chunked(3).joinToString("\u00A0").reversed()
    return if (count < 0) "-$grouped" else grouped
}
