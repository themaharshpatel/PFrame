package dev.maharshpatel.pframe.slideshow

import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoRef

/**
 * Keeps the details of the next photos in `ImmichRepository.detail`'s cache, so the hidden-person
 * check and the info overlay do not wait for the network.
 *
 * Loads the next [batch] photos; when only [lowWater] or fewer of the upcoming photos still have
 * their details, it loads the rest of the next [batch] again. Not thread safe: call from one
 * coroutine at a time (the slideshow cancels the previous run first).
 */
internal class DetailPrefetcher(
    private val immich: ImmichRepository,
    val batch: Int = BATCH,
    private val lowWater: Int = LOW_WATER,
) {
    private val loaded = LinkedHashSet<String>()

    /**
     * Tops up the details after a photo was shown.
     *
     * @param upcoming the next photos in pool order, at most [batch] of them.
     * @param shown ids now on screen; they are forgotten here (the cache keeps them).
     * @return the number of details requested.
     */
    suspend fun topUp(upcoming: List<PhotoRef>, shown: Set<String>): Int {
        loaded.removeAll(shown)
        if (loaded.size > MAX_TRACKED) loaded.clear()
        val ahead = upcoming.takeWhile { it.id in loaded }.size
        if (ahead > lowWater) return 0
        var requested = 0
        for (ref in upcoming) {
            if (ref.id in loaded) continue
            requested++
            // A failure (offline, server down) ends the run; the next photo tries again.
            if (immich.detail(ref.id) is Outcome.Err) break
            loaded += ref.id
        }
        return requested
    }

    /** Forgets everything, for example after the server changed. */
    fun reset() = loaded.clear()

    /** Constants. */
    companion object {
        /** Photos whose details are loaded ahead. */
        const val BATCH = 20

        /** Load again when this many or fewer upcoming photos still have details. */
        const val LOW_WATER = 5
        private const val MAX_TRACKED = 200
    }
}
