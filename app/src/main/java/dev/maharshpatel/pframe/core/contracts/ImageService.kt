package dev.maharshpatel.pframe.core.contracts

import coil3.ImageLoader
import dev.maharshpatel.pframe.core.model.LoadedPhoto
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoRef

/**
 * Downloads, decodes, blurs and caches photos (implemented by F04 in `images`).
 */
interface ImageService {

    /** The one shared Coil loader (auth headers through `immichHttp`); pickers use it too. */
    val imageLoader: ImageLoader

    /** Loads [ref] at screen size with its blurred background (SLD-4, SLD-7). */
    suspend fun load(ref: PhotoRef): Outcome<LoadedPhoto>

    /** Starts downloading [refs] in the background (SLD-8). Returns at once. */
    fun prefetch(refs: List<PhotoRef>)

    /** True if the preview of photo [id] is in the disk cache (OFF-2). */
    suspend fun isCached(id: String): Boolean

    /** Clears the memory and disk cache. */
    suspend fun clearCache()

    /** Bytes used by the disk cache now. */
    fun cacheBytes(): Long
}
