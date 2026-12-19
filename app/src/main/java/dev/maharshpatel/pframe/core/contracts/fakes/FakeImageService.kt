package dev.maharshpatel.pframe.core.contracts.fakes

import androidx.compose.ui.graphics.ImageBitmap
import coil3.ImageLoader
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.LoadedPhoto
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoRef

/**
 * [ImageService] that makes small blank bitmaps instead of downloading. Portrait-ness follows
 * the [PhotoRef] sizes. Ids in [missing] fail with `NotFound`; [cached] answers [isCached].
 *
 * @param imageLoader loader exposed to pickers; any Coil loader works for previews.
 * @param bitmap makes the sharp bitmap for a ref; defaults to a tiny blank bitmap with the
 *   ref's aspect (needs Android or Robolectric).
 */
class FakeImageService(
    override val imageLoader: ImageLoader,
    private val bitmap: (PhotoRef) -> ImageBitmap = { ref ->
        if (ref.isPortraitBySize) ImageBitmap(6, 9) else ImageBitmap(9, 6)
    },
) : ImageService {

    /** Ids that fail with `NotFound`. */
    val missing = mutableSetOf<String>()

    /** Ids reported as cached. */
    val cached = mutableSetOf<String>()

    /** Every list passed to [prefetch]. */
    val prefetched = mutableListOf<List<PhotoRef>>()

    /** Makes a blank [LoadedPhoto] for [ref]. */
    override suspend fun load(ref: PhotoRef): Outcome<LoadedPhoto> {
        if (ref.id in missing) return Outcome.Err(Failure.NotFound)
        val sharp = bitmap(ref)
        return Outcome.Ok(LoadedPhoto(ref.id, sharp, sharp, sharp.height > sharp.width))
    }

    /** Records [refs] in [prefetched]. */
    override fun prefetch(refs: List<PhotoRef>) {
        prefetched += refs
    }

    /** True if [id] is in [cached]. */
    override suspend fun isCached(id: String): Boolean = id in cached

    /** Empties [cached]. */
    override suspend fun clearCache() {
        cached.clear()
    }

    /** 1 MB per cached id. */
    override fun cacheBytes(): Long = cached.size * 1_000_000L
}
