package dev.maharshpatel.pframe.core.contracts

import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolState
import kotlinx.coroutines.flow.StateFlow

/**
 * The list of photos to show and their order (implemented by F03 in `photos`).
 */
interface PhotoPool {

    /** Pool state for the UI. */
    val state: StateFlow<PoolState>

    /** True while the server is unreachable; only cached photos are returned then (OFF-2). */
    val offlineMode: StateFlow<Boolean>

    /** Next photo to show, or null if none can be shown now. Does not mark it shown. */
    suspend fun next(): PhotoRef?

    /**
     * Like [next], but only a photo whose preview is already in the image cache: the first
     * cached one among the next unshown photos in pool order (implementations may bound the
     * search, F03 checks at most 200). Null if none is cached. Does not mark the photo; call
     * [markShown] when it is shown. Used for the first frame after process start so a warm
     * start shows a photo without waiting for the network (NFR-5).
     */
    suspend fun nextCached(): PhotoRef? = null

    /** Photo shown before the current one, from the back stack, or null at its start. */
    suspend fun previous(): PhotoRef?

    /** The next [n] photos without taking or marking them (prefetch, split view). */
    suspend fun peekNext(n: Int): List<PhotoRef>

    /** Records that photo [id] is now on screen. */
    suspend fun markShown(id: String)

    /** Removes photo [id] from the pool (it was not found on the server). */
    suspend fun drop(id: String)

    /** Rebuilds the pool from the server; [reason] is logged. */
    suspend fun rebuild(reason: String)

    /** Reloads today's memories (SRC-13). */
    suspend fun refreshMemories()
}
