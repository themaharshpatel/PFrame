package dev.maharshpatel.pframe.photos

import androidx.room.withTransaction
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.MemoriesMode
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoOrder
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.PoolState
import dev.maharshpatel.pframe.core.model.SearchPage
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.isConnectivityProblem
import dev.maharshpatel.pframe.photos.db.ExcludedAssetEntity
import dev.maharshpatel.pframe.photos.db.PFrameDb
import dev.maharshpatel.pframe.photos.db.PoolAssetEntity
import dev.maharshpatel.pframe.photos.db.PoolMetaEntity
import dev.maharshpatel.pframe.photos.db.ShownEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.random.Random

/**
 * The Room-backed [PhotoPool] (F03). Call [start] once to begin its background work
 * (first build, settings collector, midnight memories, periodic refresh).
 *
 * Selection state that the spec keeps in memory (back stack, `First` memory round) lives in
 * this object; everything else is in [db].
 *
 * @param db the database.
 * @param scope app-lifetime scope for background work.
 * @param settingsRepository settings.
 * @param immich photo search and memories.
 * @param images cache checks in offline mode.
 * @param clock time source.
 * @param dispatchers dispatchers; database and network work run on `io`.
 * @param refreshScheduler periodic refresh (WorkManager).
 * @param midnightAlarm exact midnight alarm.
 * @param debounceMs wait after the last photo-settings change before rebuilding.
 */
class RoomPhotoPool(
    private val db: PFrameDb,
    private val scope: CoroutineScope,
    private val settingsRepository: SettingsRepository,
    private val immich: ImmichRepository,
    private val images: ImageService,
    private val clock: AppClock,
    private val dispatchers: DispatcherProvider,
    private val refreshScheduler: RefreshScheduler,
    private val midnightAlarm: MidnightAlarm,
    private val debounceMs: Long = DEBOUNCE_MS,
) : PhotoPool {

    private val dao = db.poolDao()
    private val buildMutex = Mutex()
    private val selectMutex = Mutex()
    private val memoriesMutex = Mutex()

    private val mutableState = MutableStateFlow<PoolState>(PoolState.Empty)

    /** Pool state for the UI (F03 section 6). */
    override val state: StateFlow<PoolState> = mutableState.asStateFlow()

    /** True while the last Immich call failed with a connectivity problem (OFF-2). */
    override val offlineMode: StateFlow<Boolean> = immich.lastCallFailure
        .map { it?.isConnectivityProblem == true }
        .stateIn(scope, SharingStarted.Eagerly, immich.lastCallFailure.value?.isConnectivityProblem == true)

    // Back stack: last BACK_STACK_SIZE shown photos; `cursor` is the one on screen.
    private val history = ArrayList<PhotoRef>()
    private var cursor = -1

    // `First` mode: memories shown in the current round (in memory, not in `shown`).
    private val memoryRound = mutableSetOf<String>()
    private var memoryRoundDate: String? = null

    private var retryJob: Job? = null
    private var retryDate: LocalDate? = null

    /** Number of completed or failed builds, for tests. */
    @Volatile
    internal var buildCount: Int = 0
        private set

    private val settings: Settings get() = settingsRepository.settings.value

    /** Starts the background work. Returns at once. */
    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            val first = settingsRepository.firstLoaded()
            loadState()
            refreshScheduler.schedule(first.photos.refreshHours, replace = false)
            midnightAlarm.scheduleAfter(clock.now())
            if (first.server.isConfigured) refreshMemories()

            launch { watchPhotoSettings() }
            launch {
                clock.ticks.map { it.toLocalDate() }.distinctUntilChanged().drop(1).collect {
                    midnightAlarm.scheduleAfter(clock.now())
                    refreshMemoriesIfNewDay()
                }
            }
            launch {
                settingsRepository.settings.map { it.photos.refreshHours }.distinctUntilChanged().drop(1).collect {
                    refreshScheduler.schedule(it, replace = true)
                }
            }
            launch {
                settingsRepository.settings.map { it.photos.memories }.distinctUntilChanged().drop(1).collect { mode ->
                    Log.i(TAG, "memories mode now $mode")
                    if (mode != MemoriesMode.Off) io { rebuildExclusions(settings.photos) }
                    refreshMemories()
                }
            }
        }
    }

    /** Rebuilds after a photo-settings change (debounced), at first setup and when empty. */
    @OptIn(FlowPreview::class)
    private suspend fun watchPhotoSettings() {
        settingsRepository.settings
            .map { it.server.isConfigured to queryHash(it.photos) }
            .distinctUntilChanged()
            .debounce(debounceMs)
            .collect { (configured, hash) ->
                if (!configured) return@collect
                val meta = io { meta() }
                val count = io { dao.countNormal(meta.generation) }
                when {
                    meta.queryHash != hash -> build("settings changed", wait = true)
                    count == 0 -> build("pool empty", wait = true)
                }
            }
    }

    // ---- State ----

    private suspend fun loadState() {
        val meta = io { meta() }
        val count = io { dao.countNormal(meta.generation) }
        mutableState.value = readyOrEmpty(count, meta.builtAt)
    }

    private fun readyOrEmpty(count: Int, builtAt: Long): PoolState =
        if (count > 0) PoolState.Ready(count, Instant.ofEpochMilli(builtAt)) else PoolState.Empty

    private suspend fun meta(): PoolMetaEntity = dao.meta() ?: PoolMetaEntity()

    // ---- Building (section 2) ----

    /** Rebuilds the pool; a call while a build runs is dropped. */
    override suspend fun rebuild(reason: String) = build(reason, wait = false)

    private suspend fun build(reason: String, wait: Boolean) {
        if (wait) {
            buildMutex.lock()
        } else if (!buildMutex.tryLock()) {
            Log.i(TAG, "rebuild ($reason) dropped: a build is running")
            return
        }
        try {
            io { buildLocked(reason) }
        } finally {
            buildCount++
            buildMutex.unlock()
        }
    }

    private suspend fun buildLocked(reason: String) {
        val photos = settings.photos
        val query = PoolQuery.from(photos)
        val hash = queryHash(photos)
        val meta = meta()
        val oldCount = dao.countNormal(meta.generation)
        val generation = meta.generation + 1
        val builtAt = clock.now().toInstant().toEpochMilli()
        val random = Random(builtAt)
        Log.i(TAG, "rebuild ($reason): generation $generation")
        mutableState.value = PoolState.Building(0f)
        dao.deleteGeneration(generation)

        val failure: Failure? = coroutineScope {
            // SearchPage.total is per page in Immich 3.4 (docs/DECISIONS.md, F02); progress
            // uses the match count when it arrives, else the old pool size.
            val total = async { immich.countMatches(query) }
            var cursor: String? = null
            var loaded = 0
            var error: Failure? = null
            do {
                when (val page = immich.searchPage(query, cursor, SearchPage.MAX_PAGE_SIZE)) {
                    is Outcome.Err -> error = page.failure
                    is Outcome.Ok -> {
                        val rows = page.value.items.map { ref ->
                            PoolAssetEntity(
                                id = ref.id,
                                width = ref.width,
                                height = ref.height,
                                takenAt = ref.takenAt?.toString(),
                                generation = generation,
                                sortKey = sortKeyFor(ref.takenAt, photos.order, random),
                                isMemory = false,
                                memoryDate = null,
                            )
                        }
                        db.withTransaction { dao.insertAssets(rows) }
                        loaded += rows.size
                        cursor = page.value.nextCursor
                        val expected = (total.takeIf { it.isCompleted }?.await() as? Outcome.Ok)?.value
                            ?: oldCount.takeIf { it > 0 }
                        val progress = if (expected == null) 0f else (loaded.toFloat() / expected).coerceIn(0f, 0.99f)
                        mutableState.value = PoolState.Building(progress)
                    }
                }
            } while (error == null && cursor != null)
            total.cancel()
            error
        }

        if (failure != null) {
            dao.deleteGeneration(generation)
            Log.w(TAG, "rebuild failed: $failure; keeping $oldCount photos")
            mutableState.value = PoolState.Failed(failure, oldCount)
            return
        }

        db.withTransaction {
            dao.deleteOtherGenerations(generation)
            dao.deleteOrphanShown()
            dao.putMeta(meta().copy(generation = generation, builtAt = builtAt, queryHash = hash))
        }
        val count = dao.countNormal(generation)
        Log.i(TAG, "rebuild done: $count photos")
        mutableState.value = readyOrEmpty(count, builtAt)

        if (photos.memories != MemoriesMode.Off) rebuildExclusions(photos)
        refreshMemories()
    }

    /** Step 6: assets in excluded albums or showing excluded people, to filter memories. */
    private suspend fun rebuildExclusions(photos: Settings.Photos): Boolean {
        val queries = buildList {
            if (photos.excludedAlbumIds.isNotEmpty()) {
                add(PoolQuery(allPhotos = false, albumIds = photos.excludedAlbumIds.sorted(), includeArchived = true))
            }
            if (photos.excludedPersonIds.isNotEmpty()) {
                add(PoolQuery(allPhotos = false, personIds = photos.excludedPersonIds.sorted(), includeArchived = true))
            }
        }
        val ids = mutableSetOf<String>()
        for (query in queries) {
            var cursor: String? = null
            do {
                when (val page = immich.searchPage(query, cursor, SearchPage.MAX_PAGE_SIZE)) {
                    is Outcome.Err -> {
                        Log.w(TAG, "exclusion search failed: ${page.failure}; keeping the old set")
                        return false
                    }
                    is Outcome.Ok -> {
                        page.value.items.mapTo(ids) { it.id }
                        cursor = page.value.nextCursor
                    }
                }
            } while (cursor != null)
        }
        db.withTransaction {
            dao.clearExcluded()
            ids.chunked(BATCH).forEach { chunk -> dao.insertExcluded(chunk.map { ExcludedAssetEntity(it) }) }
            dao.deleteExcludedMemories()
        }
        return true
    }

    // ---- Memories (section 3) ----

    /** Loads today's memories; on failure retries after 1, 5, 15, then every 60 minutes. */
    override suspend fun refreshMemories() {
        if (!refreshMemoriesOnce()) startMemoriesRetry()
    }

    /** Called by [MidnightReceiver]: refreshes only if today's memories are not loaded yet. */
    suspend fun onMidnightAlarm() {
        midnightAlarm.scheduleAfter(clock.now())
        refreshMemoriesIfNewDay()
    }

    private suspend fun refreshMemoriesIfNewDay() {
        val today = clock.now().toLocalDate()
        if (settings.photos.memories == MemoriesMode.Off) return
        if (io { meta() }.memoriesDate == today.toString()) return
        if (retryJob?.isActive == true && retryDate == today) return
        refreshMemories()
    }

    private suspend fun refreshMemoriesOnce(): Boolean = memoriesMutex.withLock {
        io {
            val today = clock.now().toLocalDate()
            val day = today.toString()
            val mode = settings.photos.memories
            if (mode == MemoriesMode.Off) {
                dao.deleteAllMemories()
                return@io true
            }
            dao.deleteMemoriesNotOf(day)
            if (!settings.server.isConfigured) return@io true
            when (val result = immich.memoriesFor(today)) {
                is Outcome.Err -> {
                    Log.w(TAG, "memories for $day failed: ${result.failure}")
                    false
                }
                is Outcome.Ok -> {
                    storeMemories(day, mode, result.value)
                    true
                }
            }
        }
    }

    private suspend fun storeMemories(day: String, mode: MemoriesMode, refs: List<PhotoRef>) {
        val excluded = dao.excludedIds().toSet()
        val wanted = refs.distinctBy { it.id }.filter { it.id !in excluded }
        val meta = meta()
        val existing = dao.memories(day).associateBy { it.id }
        val range = dao.unshownKeyRange(meta.generation, meta.cycle).takeIf { it.low != null }
            ?: dao.keyRange(meta.generation)
        val random = Random(clock.now().toInstant().toEpochMilli())
        val rows = wanted.map { ref ->
            val key = MEMORY_PREFIX + ref.id
            existing[key] ?: PoolAssetEntity(
                id = key,
                width = ref.width,
                height = ref.height,
                takenAt = ref.takenAt?.toString(),
                generation = 0,
                sortKey = memorySortKey(mode, range.low, range.high, random),
                isMemory = true,
                memoryDate = day,
            )
        }
        db.withTransaction {
            dao.deleteMemoriesNotOf(day)
            val keep = rows.map { it.id }.toSet()
            existing.keys.filter { it !in keep }.forEach { dao.deleteRows(it, it) }
            dao.insertAssets(rows.filter { it.id !in existing })
            dao.putMeta(meta().copy(memoriesDate = day))
        }
        Log.i(TAG, "memories for $day: ${rows.size} (${refs.size - wanted.size} excluded)")
    }

    private fun memorySortKey(mode: MemoriesMode, low: Long?, high: Long?, random: Random): Long =
        if (mode == MemoriesMode.MixIn && low != null && high != null && high > low) {
            random.nextLong(low, high)
        } else {
            random.nextLong()
        }

    private fun startMemoriesRetry() {
        val day = clock.now().toLocalDate()
        if (retryJob?.isActive == true && retryDate == day) return
        retryJob?.cancel()
        retryDate = day
        retryJob = scope.launch {
            var attempt = 0
            while (true) {
                delay(MEMORY_RETRY_MINUTES[minOf(attempt, MEMORY_RETRY_MINUTES.lastIndex)] * 60_000L)
                attempt++
                if (clock.now().toLocalDate() != day) return@launch
                if (refreshMemoriesOnce()) return@launch
            }
        }
    }

    // ---- Choosing (section 4) ----

    private data class Ctx(
        val generation: Int,
        val cycle: Int,
        val today: String,
        val mode: MemoriesMode,
        val order: PhotoOrder,
        val offline: Boolean,
    )

    private suspend fun ctx(): Ctx {
        val meta = meta()
        val photos = settings.photos
        return Ctx(
            generation = meta.generation,
            cycle = meta.cycle,
            today = clock.now().toLocalDate().toString(),
            mode = photos.memories,
            order = photos.order,
            offline = offlineMode.value,
        )
    }

    /** Next photo: forward in the back stack first, then the lowest unshown sort key. */
    override suspend fun next(): PhotoRef? = selectMutex.withLock {
        if (cursor < history.size - 1) return@withLock history[cursor + 1]
        io { pickNew(ctx()) }
    }

    private suspend fun pickNew(ctx: Ctx): PhotoRef? {
        firstModeMemory(ctx)?.let { return it.toRef() }
        val found = candidates(ctx, 1)
        if (found.isNotEmpty()) return found.first().toRef()
        val anyUnshown = dao.unshown(ctx.generation, ctx.today, ctx.cycle, ctx.withMemories, 1, 0).isNotEmpty()
        if (!anyUnshown) {
            if (dao.countNormal(ctx.generation) == 0 && dao.memories(ctx.today).isEmpty()) return null
            startNewCycle(ctx)
            val fresh = ctx.copy(cycle = ctx.cycle + 1)
            candidates(fresh, 1).firstOrNull()?.let { return it.toRef() }
            return if (ctx.offline) offlineFallback(fresh) else null
        }
        // Offline with nothing cached left in this cycle: repeat cached photos already shown.
        return if (ctx.offline) offlineFallback(ctx) else null
    }

    private val Ctx.withMemories: Boolean get() = mode == MemoriesMode.MixIn

    /** In `First` mode, the next memory of today's round, or null to use the pool. */
    private suspend fun firstModeMemory(ctx: Ctx): PoolAssetEntity? {
        if (ctx.mode != MemoriesMode.First) return null
        if (memoryRoundDate != ctx.today) {
            memoryRound.clear()
            memoryRoundDate = ctx.today
        }
        val all = dao.memories(ctx.today)
        if (all.isEmpty()) return null
        firstCached(ctx, all.filter { it.realId !in memoryRound })?.let { return it }
        // Every memory was shown: start a new round in a new random order.
        memoryRound.clear()
        val random = Random(clock.now().toInstant().toEpochMilli())
        val reshuffled = all.map { it.copy(sortKey = random.nextLong()) }.sortedWith(compareBy({ it.sortKey }, { it.id }))
        db.withTransaction { reshuffled.forEach { dao.setSortKey(it.id, it.generation, it.sortKey) } }
        return firstCached(ctx, reshuffled)
    }

    private suspend fun firstCached(ctx: Ctx, rows: List<PoolAssetEntity>): PoolAssetEntity? =
        if (!ctx.offline) rows.firstOrNull() else rows.firstOrNull { images.isCached(it.realId) }

    /** Up to [n] unshown rows in order; offline, only cached ones (checked 20 at a time). */
    private suspend fun candidates(ctx: Ctx, n: Int, skip: Set<String> = emptySet()): List<PoolAssetEntity> {
        if (!ctx.offline) {
            return dao.unshown(ctx.generation, ctx.today, ctx.cycle, ctx.withMemories, n + skip.size, 0)
                .filter { it.realId !in skip }
                .take(n)
        }
        val out = ArrayList<PoolAssetEntity>()
        var offset = 0
        while (out.size < n) {
            val batch = dao.unshown(ctx.generation, ctx.today, ctx.cycle, ctx.withMemories, OFFLINE_BATCH, offset)
            if (batch.isEmpty()) break
            for (row in batch) {
                if (row.realId !in skip && images.isCached(row.realId)) out += row
                if (out.size >= n) break
            }
            offset += OFFLINE_BATCH
        }
        return out
    }

    private suspend fun offlineFallback(ctx: Ctx): PhotoRef? {
        var offset = 0
        while (true) {
            val batch = dao.shownOldestFirst(ctx.generation, ctx.today, OFFLINE_BATCH, offset)
            if (batch.isEmpty()) return null
            batch.firstOrNull { images.isCached(it.realId) }?.let { return it.toRef() }
            offset += OFFLINE_BATCH
        }
    }

    private suspend fun startNewCycle(ctx: Ctx) {
        val recent = dao.lastShown(RECENT_AVOID).map { it.removePrefix(MEMORY_PREFIX) }.toSet()
        val cycle = ctx.cycle + 1
        if (ctx.order == PhotoOrder.Shuffle) reshuffle(ctx.generation, Random(clock.now().toInstant().toEpochMilli()))
        db.withTransaction {
            dao.clearShown()
            dao.putMeta(meta().copy(cycle = cycle))
        }
        Log.i(TAG, "cycle $cycle starts")
        if (ctx.order != PhotoOrder.Shuffle || recent.isEmpty()) return
        // Avoid starting the new cycle with any of the last shown photos.
        repeat(RECENT_AVOID) {
            val head = dao.unshown(ctx.generation, ctx.today, cycle, ctx.withMemories, RECENT_AVOID, 0)
            val bad = head.filter { it.realId in recent }
            if (bad.isEmpty() || head.size < RECENT_AVOID) return
            var key = (dao.maxSortKey() ?: 0L).coerceAtMost(Long.MAX_VALUE - RECENT_AVOID * 2) + 1
            db.withTransaction { bad.forEach { dao.setSortKey(it.id, it.generation, key++) } }
        }
    }

    private suspend fun reshuffle(generation: Int, random: Random) {
        var after = ""
        while (true) {
            val ids = dao.idsAfter(generation, after, BATCH)
            if (ids.isEmpty()) return
            db.withTransaction { ids.forEach { dao.setSortKey(it, generation, random.nextLong()) } }
            after = ids.last()
        }
    }

    /**
     * First cached photo among the next [STARTUP_CACHE_SCAN] unshown photos of this cycle, or
     * the forward back-stack entry if it is cached (NFR-5, first frame after start).
     */
    override suspend fun nextCached(): PhotoRef? = selectMutex.withLock {
        if (cursor < history.size - 1) {
            val forward = history[cursor + 1]
            return@withLock if (images.isCached(forward.id)) forward else null
        }
        io {
            val ctx = ctx()
            var offset = 0
            while (offset < STARTUP_CACHE_SCAN) {
                val batch = dao.unshown(ctx.generation, ctx.today, ctx.cycle, ctx.withMemories, OFFLINE_BATCH, offset)
                if (batch.isEmpty()) break
                batch.firstOrNull { images.isCached(it.realId) }?.let { return@io it.toRef() }
                offset += OFFLINE_BATCH
            }
            null
        }
    }

    /** Photo before the one on screen, from the back stack (max 50). */
    override suspend fun previous(): PhotoRef? = selectMutex.withLock {
        if (cursor <= 0) return@withLock null
        cursor--
        history[cursor]
    }

    /** The next [n] photos without taking them: forward back stack first, then the pool. */
    override suspend fun peekNext(n: Int): List<PhotoRef> = selectMutex.withLock {
        if (n <= 0) return@withLock emptyList()
        val out = ArrayList<PhotoRef>(n)
        for (i in cursor + 1 until history.size) {
            if (out.size >= n) break
            out += history[i]
        }
        if (out.size >= n) return@withLock out
        io {
            val ctx = ctx()
            val taken = out.mapTo(mutableSetOf()) { it.id }
            if (ctx.mode == MemoriesMode.First) {
                val all = dao.memories(ctx.today)
                if (all.isNotEmpty()) {
                    val round = if (memoryRoundDate == ctx.today) memoryRound else emptySet()
                    val ordered = all.filter { it.realId !in round } + all.filter { it.realId in round }
                    for (row in ordered) {
                        if (out.size >= n) break
                        if (row.realId in taken) continue
                        if (ctx.offline && !images.isCached(row.realId)) continue
                        out += row.toRef()
                        taken += row.realId
                    }
                    return@io out
                }
            }
            candidates(ctx, n - out.size, taken).mapTo(out) { it.toRef() }
            out
        }
    }

    /** Records that [id] is on screen: adds it to `shown` and to the back stack. */
    override suspend fun markShown(id: String) = selectMutex.withLock {
        // Replaying the back stack: the photo is already recorded.
        if (cursor + 1 < history.size && history[cursor + 1].id == id) {
            cursor++
            return@withLock
        }
        if (cursor + 1 < history.size && history[cursor].id == id) return@withLock
        io {
            val ctx = ctx()
            val rows = dao.rowsFor(id, MEMORY_PREFIX + id)
            val memoryRow = rows.firstOrNull { it.isMemory && it.memoryDate == ctx.today }
            val row = memoryRow ?: rows.firstOrNull { !it.isMemory && it.generation == ctx.generation } ?: rows.firstOrNull()
            if (row == null) {
                Log.w(TAG, "markShown: $id is not in the pool")
                return@io
            }
            val now = clock.now().toInstant().toEpochMilli()
            dao.insertShown(rows.map { it.id }.distinct().map { ShownEntity(it, ctx.cycle, now) })
            if (memoryRow != null && ctx.mode == MemoriesMode.First) {
                if (memoryRoundDate != ctx.today) {
                    memoryRound.clear()
                    memoryRoundDate = ctx.today
                }
                memoryRound += id
            }
            while (history.size > cursor + 1) history.removeAt(history.lastIndex)
            history += row.toRef()
            if (history.size > BACK_STACK_SIZE) history.removeAt(0)
            cursor = history.lastIndex
        }
    }

    /** Removes [id] (normal and memory rows, `shown`, back stack); used on a 404. */
    override suspend fun drop(id: String) = selectMutex.withLock {
        io {
            db.withTransaction {
                dao.deleteRows(id, MEMORY_PREFIX + id)
                dao.deleteShown(id, MEMORY_PREFIX + id)
            }
            val meta = meta()
            val current = mutableState.value
            if (current is PoolState.Ready) mutableState.value = readyOrEmpty(dao.countNormal(meta.generation), meta.builtAt)
        }
        var i = 0
        while (i < history.size) {
            if (history[i].id == id) {
                history.removeAt(i)
                if (i <= cursor) cursor--
            } else {
                i++
            }
        }
        if (cursor < 0 && history.isNotEmpty()) cursor = 0
        memoryRound -= id
        Log.i(TAG, "dropped $id")
    }

    // ---- Helpers ----

    private suspend fun <T> io(block: suspend CoroutineScope.() -> T): T = withContext(dispatchers.io, block)

    private val PoolAssetEntity.realId: String get() = if (isMemory) id.removePrefix(MEMORY_PREFIX) else id

    private fun PoolAssetEntity.toRef(): PhotoRef = PhotoRef(
        id = realId,
        width = width,
        height = height,
        takenAt = takenAt?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
        isMemory = isMemory,
    )

    /** Constants and pure helpers. */
    companion object {
        private const val TAG = "PhotoPool"

        /** Settings debounce before a rebuild (section 2). */
        const val DEBOUNCE_MS = 2_000L

        /** Key prefix of memory rows; never leaves this package. */
        internal const val MEMORY_PREFIX = "mem:"

        /** Size of the in-memory back stack. */
        const val BACK_STACK_SIZE = 50

        /** A new cycle does not start with any of this many last shown photos. */
        const val RECENT_AVOID = 10

        private const val BATCH = 1000
        private const val OFFLINE_BATCH = 20
        private const val STARTUP_CACHE_SCAN = 200
        private val MEMORY_RETRY_MINUTES = longArrayOf(1, 5, 15, 60)

        /**
         * `query_hash`: SHA-256 of [PoolQuery.toStableJson] plus the order, so a change of
         * sources, filters or order rebuilds the pool; other settings do not.
         */
        fun queryHash(photos: Settings.Photos): String {
            val text = PoolQuery.from(photos).toStableJson() + "\norder=" + photos.order.name
            return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        }

        /** `sort_key` of a normal row: random for shuffle, minus the taken time for newest first. */
        internal fun sortKeyFor(takenAt: LocalDateTime?, order: PhotoOrder, random: Random): Long = when (order) {
            PhotoOrder.Shuffle -> random.nextLong()
            PhotoOrder.NewestFirst -> takenAt?.let { -it.toEpochSecond(ZoneOffset.UTC) } ?: Long.MAX_VALUE
        }
    }
}
