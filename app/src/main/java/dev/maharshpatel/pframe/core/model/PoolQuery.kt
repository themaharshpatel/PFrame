package dev.maharshpatel.pframe.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * What the photo search asks Immich for, built from [Settings.Photos] by [from]. F02 turns it
 * into a `SearchFilter` (F02 section 3); F03 hashes [toStableJson] to see if the pool must be
 * rebuilt; F10 counts its matches.
 *
 * All id lists are sorted and distinct so the same settings always give the same JSON.
 *
 * Sources are ORed: a photo matches if it is in any of [albumIds], shows any of [personIds], or
 * is a favorite when [favorites] is true. When [allPhotos] is true there are no sources and
 * every photo matches. Exclusions and filters are ANDed on top.
 *
 * @property allPhotos every photo is a source (SRC-1).
 * @property albumIds albums as sources (SRC-2); empty when [allPhotos].
 * @property personIds people as sources (SRC-3); empty when [allPhotos].
 * @property favorites favorites as a source (SRC-4); false when [allPhotos].
 * @property includeArchived also match archived photos (SRC-4).
 * @property excludedAlbumIds never match photos in these albums (SRC-5).
 * @property excludedPersonIds never match photos showing these people (SRC-11).
 * @property dateFilter date filter (SRC-6).
 * @property minRating minimum rating 1..5 or null (SRC-7).
 */
@Serializable
data class PoolQuery(
    val allPhotos: Boolean = true,
    val albumIds: List<String> = emptyList(),
    val personIds: List<String> = emptyList(),
    val favorites: Boolean = false,
    val includeArchived: Boolean = false,
    val excludedAlbumIds: List<String> = emptyList(),
    val excludedPersonIds: List<String> = emptyList(),
    val dateFilter: DateFilter = DateFilter.None,
    val minRating: Int? = null,
) {

    /** Stable JSON text of this query, the input of F03's `query_hash`. */
    fun toStableJson(): String = STABLE_JSON.encodeToString(serializer(), this)

    /** Companion with the pure builder. */
    companion object {
        private val STABLE_JSON = Json { encodeDefaults = true }

        /**
         * Builds the query for [photos]. Pure function.
         *
         * - [Settings.Photos.useAllPhotos] on gives [allPhotos] with no sources.
         * - [Settings.Photos.useAllPhotos] off with no album, person or favorites source also
         *   gives [allPhotos] (an empty source list would otherwise mean "nothing"; decision in
         *   `docs/DECISIONS.md`).
         * - [Settings.Photos.minRating] outside 1..5 is dropped.
         * - [Settings.Photos.order], memories and refresh hours do not change the query.
         */
        fun from(photos: Settings.Photos): PoolQuery {
            val hasSources = photos.albumIds.isNotEmpty() ||
                photos.personIds.isNotEmpty() || photos.favoritesOnly
            val all = photos.useAllPhotos || !hasSources
            return PoolQuery(
                allPhotos = all,
                albumIds = if (all) emptyList() else photos.albumIds.sortedDistinct(),
                personIds = if (all) emptyList() else photos.personIds.sortedDistinct(),
                favorites = !all && photos.favoritesOnly,
                includeArchived = photos.includeArchived,
                excludedAlbumIds = photos.excludedAlbumIds.sortedDistinct(),
                excludedPersonIds = photos.excludedPersonIds.sortedDistinct(),
                dateFilter = photos.dateFilter,
                minRating = photos.minRating?.takeIf { it in SettingsLimits.MIN_RATING },
            )
        }

        private fun Collection<String>.sortedDistinct(): List<String> =
            filter { it.isNotBlank() }.distinct().sorted()
    }
}
