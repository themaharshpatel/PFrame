package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

/**
 * In-memory [PhotoPool] that cycles through [photos] in order, with a back stack.
 * [offline] and [poolState] can be set by tests.
 *
 * @param photos the pool, in display order.
 */
class FakePhotoPool(photos: List<PhotoRef> = SampleData.photos) : PhotoPool {

    private val items = photos.toMutableList()
    private var cursor = 0
    private val history = ArrayDeque<PhotoRef>()
    private var backSteps = 0

    /** Settable pool state. */
    val poolState = MutableStateFlow<PoolState>(
        if (items.isEmpty()) PoolState.Empty else PoolState.Ready(items.size, Instant.EPOCH),
    )

    /** Settable offline flag. */
    val offline = MutableStateFlow(false)

    /** Ids passed to [markShown], in order. */
    val shown = mutableListOf<String>()

    /** Ids passed to [drop], in order. */
    val dropped = mutableListOf<String>()

    /** Reasons passed to [rebuild]. */
    val rebuilds = mutableListOf<String>()

    /** Pool state. */
    override val state: StateFlow<PoolState> = poolState.asStateFlow()

    /** Offline flag. */
    override val offlineMode: StateFlow<Boolean> = offline.asStateFlow()

    /** Walks forward through the back stack first, then takes the next photo in order. */
    override suspend fun next(): PhotoRef? {
        if (backSteps > 0) {
            backSteps--
            return history[history.size - 1 - backSteps]
        }
        if (items.isEmpty()) return null
        val ref = items[cursor % items.size]
        cursor = (cursor + 1) % items.size
        history.addLast(ref)
        if (history.size > 50) history.removeFirst()
        return ref
    }

    /** Walks back through the photos returned by [next]. */
    override suspend fun previous(): PhotoRef? {
        if (backSteps + 1 >= history.size) return null
        backSteps++
        return history[history.size - 1 - backSteps]
    }

    /** The next [n] photos in order. */
    override suspend fun peekNext(n: Int): List<PhotoRef> =
        if (items.isEmpty()) emptyList() else List(minOf(n, items.size)) { items[(cursor + it) % items.size] }

    /** Records [id] in [shown]. */
    override suspend fun markShown(id: String) {
        shown += id
    }

    /** Removes [id] from the pool. */
    override suspend fun drop(id: String) {
        dropped += id
        val index = items.indexOfFirst { it.id == id }
        if (index < 0) return
        items.removeAt(index)
        if (index < cursor) cursor--
        if (items.isEmpty()) {
            cursor = 0
            poolState.value = PoolState.Empty
        } else {
            cursor %= items.size
        }
    }

    /** Records [reason] in [rebuilds]. */
    override suspend fun rebuild(reason: String) {
        rebuilds += reason
    }

    /** Does nothing. */
    override suspend fun refreshMemories() = Unit
}
