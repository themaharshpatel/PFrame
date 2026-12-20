package dev.maharshpatel.pframe.core.model

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * One photo in the pool (F03), as small as possible.
 *
 * @property id real Immich asset id (never F03's internal `mem:` key).
 * @property width original width in px, 0 if unknown.
 * @property height original height in px, 0 if unknown.
 * @property takenAt local date and time taken, if known.
 * @property isMemory true when this photo is one of today's "On this day" memories (SRC-13).
 */
@Serializable
data class PhotoRef(
    val id: String,
    val width: Int,
    val height: Int,
    @Serializable(with = LocalDateTimeSerializer::class) val takenAt: LocalDateTime? = null,
    val isMemory: Boolean = false,
) {
    /** True when both sizes are known and the photo is taller than wide. */
    val isPortraitBySize: Boolean get() = width > 0 && height > width
}

/**
 * The "N years ago" value of a memory photo (SRC-13): `today.year - takenAt.year`.
 *
 * @return null when [ref] is not a memory or has no date; otherwise the number of years
 *   (0 for a photo from this year, which F06 hides).
 */
fun yearsAgo(ref: PhotoRef, today: LocalDate): Int? {
    if (!ref.isMemory) return null
    val taken = ref.takenAt ?: return null
    return today.year - taken.year
}

/**
 * Details of one photo for the info overlay (F06), from `GET /assets/{id}` (F02).
 *
 * @property id asset id.
 * @property takenAt local date and time taken.
 * @property city city from EXIF reverse geocoding.
 * @property state state or region.
 * @property country country.
 * @property description EXIF or Immich description.
 * @property people names of people tagged, empty names dropped.
 * @property orientation EXIF orientation (1..8) if known.
 * @property hasHiddenPerson true if any person on the photo is hidden in Immich.
 */
data class PhotoDetail(
    val id: String,
    val takenAt: LocalDateTime? = null,
    val city: String? = null,
    val state: String? = null,
    val country: String? = null,
    val description: String? = null,
    val people: List<String> = emptyList(),
    val orientation: Int? = null,
    val hasHiddenPerson: Boolean = false,
)

/**
 * One album for the album picker (F10).
 *
 * @property id album id.
 * @property name album name.
 * @property assetCount number of assets.
 * @property coverAssetId asset id of the cover (`albumThumbnailAssetId`), if any.
 * @property shared true for an album shared with or by the owner.
 */
data class AlbumSummary(
    val id: String,
    val name: String,
    val assetCount: Int,
    val coverAssetId: String? = null,
    val shared: Boolean = false,
)

/**
 * One named, visible person for the people picker (F10).
 *
 * @property id person id.
 * @property name person name, never empty.
 */
data class PersonSummary(val id: String, val name: String)

/**
 * Result of a passed Test connection (CON-5).
 *
 * @property version Immich server version.
 * @property userName name of the key's user.
 * @property userEmail email of the key's user (never logged).
 * @property missingPermissions needed key permissions the server did not report; a warning only.
 */
data class ServerInfo(
    val version: SemVer,
    val userName: String,
    val userEmail: String,
    val missingPermissions: List<String> = emptyList(),
)

/**
 * One page of a photo search (F02 `searchPage`).
 *
 * @property items photos of this page, images only.
 * @property nextCursor cursor of the next page, null on the last page.
 * @property total number of matches over all pages if the server reports it.
 */
data class SearchPage(
    val items: List<PhotoRef>,
    val nextCursor: String?,
    val total: Int?,
) {
    /** Companion with page size limits. */
    companion object {
        /** Largest page size PFrame asks for (F02 assumption 3, F03 pool build). */
        const val MAX_PAGE_SIZE = 1000
    }
}

/** State of the photo pool for the UI (F03 section 6). */
sealed interface PoolState {

    /** No photos match the settings. */
    data object Empty : PoolState

    /** A build is running; [progress] is 0..1. */
    data class Building(val progress: Float) : PoolState

    /** The pool holds [count] photos, built at [builtAt]. */
    data class Ready(val count: Int, val builtAt: Instant) : PoolState

    /** The last build failed with [failure]; the old pool of [oldCount] photos still serves. */
    data class Failed(val failure: Failure, val oldCount: Int) : PoolState
}

/**
 * A decoded photo ready to draw (F04 `load`). Only F05's current, next and outgoing slots may
 * hold one (NFR-3).
 *
 * @property id asset id.
 * @property sharp the photo, at most 1280x800.
 * @property background small blurred copy for [FitMode.FitBlur], null for [FitMode.FillCrop].
 * @property isPortrait height > width of the decoded bitmap.
 */
data class LoadedPhoto(
    val id: String,
    val sharp: ImageBitmap,
    val background: ImageBitmap?,
    val isPortrait: Boolean,
)
