package dev.maharshpatel.pframe.photos

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeAppClock
import dev.maharshpatel.pframe.core.contracts.fakes.FakeDispatcherProvider
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImageService
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeSettingsRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.SearchPage
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.photos.db.PFrameDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime

/** Settings with a configured test server (index rule 9: no real URL or key). */
fun configuredSettings(photos: Settings.Photos = Settings.Photos()): Settings = Settings(
    server = Settings.Server(url = "https://immich.test", apiKey = "test-key", isConfigured = true),
    photos = photos,
)

/** `count` landscape photos `p0`, `p1`, ... with distinct dates. */
fun photos(count: Int, prefix: String = "p"): List<PhotoRef> = (0 until count).map {
    PhotoRef("$prefix$it", 4000, 3000, LocalDateTime.of(2020, 1, 1, 12, 0).plusHours(it.toLong()))
}

/**
 * [ImmichRepository] over [FakeImmichRepository] with: a search that can fail on one page, an
 * exclusion search answered from [albumAssets] and [personAssets], and memories per date.
 */
class PoolFakeImmich(val inner: FakeImmichRepository = FakeImmichRepository(photos = emptyList())) :
    ImmichRepository by inner {

    /** Failure returned for the page at this cursor ("1000" is page 2). */
    var failAtCursor: String? = null

    /** Failure used by [failAtCursor] and [memoriesFail]. */
    var failure: Failure = Failure.Unreachable(null)

    /** Assets of each album, for exclusion searches. */
    val albumAssets = mutableMapOf<String, List<String>>()

    /** Assets showing each person, for exclusion searches. */
    val personAssets = mutableMapOf<String, List<String>>()

    /** Memories returned per date. */
    val memories = mutableMapOf<LocalDate, List<PhotoRef>>()

    /** When true, [memoriesFor] fails. */
    var memoriesFail = false

    /** Dates passed to [memoriesFor]. */
    val memoryCalls = mutableListOf<LocalDate>()

    /** Number of normal pool searches (first pages). */
    var poolBuilds = 0

    /** Normal photos served by pool searches. */
    var photos: List<PhotoRef>
        get() = inner.photos
        set(value) {
            inner.photos = value
        }

    override suspend fun searchPage(query: PoolQuery, cursor: String?, pageSize: Int): Outcome<SearchPage> {
        if (!query.allPhotos) {
            val ids = query.albumIds.flatMap { albumAssets[it].orEmpty() } +
                query.personIds.flatMap { personAssets[it].orEmpty() }
            return Outcome.Ok(SearchPage(ids.distinct().map { PhotoRef(it, 1, 1) }, null, null))
        }
        if (cursor == null) poolBuilds++
        if (cursor != null && cursor == failAtCursor) return Outcome.Err(failure)
        return when (val page = inner.searchPage(query, cursor, pageSize)) {
            is Outcome.Ok -> Outcome.Ok(page.value.copy(total = null))
            is Outcome.Err -> page
        }
    }

    override suspend fun memoriesFor(date: LocalDate): Outcome<List<PhotoRef>> {
        memoryCalls += date
        if (memoriesFail) return Outcome.Err(failure)
        return Outcome.Ok(memories[date].orEmpty().map { it.copy(isMemory = true) })
    }
}

/** Records scheduler and alarm calls. */
class RecordingScheduling : RefreshScheduler, MidnightAlarm {
    /** (hours, replace) per call. */
    val schedules = mutableListOf<Pair<Int, Boolean>>()

    /** Times passed to [scheduleAfter]. */
    val alarms = mutableListOf<ZonedDateTime>()

    override fun schedule(hours: Int, replace: Boolean) {
        schedules += hours to replace
    }

    override fun scheduleAfter(now: ZonedDateTime) {
        alarms += now
    }
}

/** Everything a pool test needs. */
class PoolHarness(
    val scope: TestScope,
    settings: Settings = configuredSettings(),
    val clock: FakeAppClock = FakeAppClock(),
) {
    val context: Context = ApplicationProvider.getApplicationContext()
    private val dispatcher = StandardTestDispatcher(scope.testScheduler)
    val db: PFrameDb = Room.inMemoryDatabaseBuilder(context, PFrameDb::class.java)
        .allowMainThreadQueries()
        .setQueryCoroutineContext(dispatcher)
        .build()
    val settings = FakeSettingsRepository(settings)
    val immich = PoolFakeImmich()
    val images = FakeImageService(ImageLoader.Builder(context).build())
    val scheduling = RecordingScheduling()
    val pool = RoomPhotoPool(
        db = db,
        scope = scope.backgroundScope,
        settingsRepository = this.settings,
        immich = immich,
        images = images,
        clock = clock,
        dispatchers = FakeDispatcherProvider(dispatcher),
        refreshScheduler = scheduling,
        midnightAlarm = scheduling,
    )

    val today: LocalDate get() = clock.now().toLocalDate()

    /** `next()` then `markShown()`, one second later each time. */
    suspend fun take(): PhotoRef? {
        clock.advanceBy(java.time.Duration.ofSeconds(1))
        return pool.next()?.also { pool.markShown(it.id) }
    }

    /** Takes [n] photos. */
    suspend fun take(n: Int): List<PhotoRef> = (0 until n).map { take()!! }
}
