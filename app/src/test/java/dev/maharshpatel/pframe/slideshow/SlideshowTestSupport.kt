package dev.maharshpatel.pframe.slideshow

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import coil3.ImageLoader
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImmichRepository
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.LoadedPhoto
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.SearchPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope

/** A bitmap with a size and no pixels, so the ViewModel tests run on the plain JVM. */
class TestBitmap(override val width: Int, override val height: Int) : ImageBitmap {
    override val colorSpace: ColorSpace get() = ColorSpaces.Srgb
    override val hasAlpha: Boolean get() = false
    override val config: ImageBitmapConfig get() = ImageBitmapConfig.Argb8888
    override fun prepareToDraw() = Unit
    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit
}

/**
 * [ImageService] for the slideshow tests: decodes instantly (or after [delays]), portrait-ness
 * from the ref sizes unless [decodedPortrait] says otherwise; ids in [missing] give `NotFound`.
 * Pass a real [bitmap] factory (`ImageBitmap(w, h)`) when the frame is drawn (Robolectric).
 */
class TestImages(private val bitmap: (Int, Int) -> ImageBitmap = ::TestBitmap) : ImageService {
    val missing = mutableSetOf<String>()
    val failures = mutableMapOf<String, Failure>()
    val delays = mutableMapOf<String, Long>()
    val decodedPortrait = mutableMapOf<String, Boolean>()
    val loads = mutableListOf<String>()
    val prefetched = mutableListOf<List<PhotoRef>>()

    override val imageLoader: ImageLoader get() = throw UnsupportedOperationException()

    override suspend fun load(ref: PhotoRef): Outcome<LoadedPhoto> {
        loads += ref.id
        delays[ref.id]?.let { delay(it) }
        if (ref.id in missing) return Outcome.Err(Failure.NotFound)
        failures[ref.id]?.let { return Outcome.Err(it) }
        val portrait = decodedPortrait[ref.id] ?: ref.isPortraitBySize
        val sharp = if (portrait) bitmap(6, 9) else bitmap(9, 6)
        return Outcome.Ok(LoadedPhoto(ref.id, sharp, bitmap(4, 4), portrait))
    }

    override fun prefetch(refs: List<PhotoRef>) {
        prefetched += refs
    }

    override suspend fun isCached(id: String): Boolean = true
    override suspend fun clearCache() = Unit
    override fun cacheBytes(): Long = 0
}

/** [FakeImmichRepository] that records the virtual time of each `searchPage` call. */
class RecordingImmich(
    private val scope: TestScope,
    val inner: FakeImmichRepository = FakeImmichRepository(),
) : ImmichRepository by inner {
    val searchTimes = mutableListOf<Long>()
    val pageSizes = mutableListOf<Int>()

    /** Ids whose details report a hidden person. */
    val hiddenPersonIds = mutableSetOf<String>()

    /** The fake only knows `SampleData` ids, so a hidden id gets a synthetic detail. */
    override suspend fun detail(id: String): Outcome<PhotoDetail> {
        if (id in hiddenPersonIds) return Outcome.Ok(PhotoDetail(id, hasHiddenPerson = true))
        return inner.detail(id)
    }

    override suspend fun searchPage(query: PoolQuery, cursor: String?, pageSize: Int): Outcome<SearchPage> {
        searchTimes += scope.testScheduler.currentTime
        pageSizes += pageSize
        return inner.searchPage(query, cursor, pageSize)
    }
}

/** Landscape photo [id]. */
fun landscape(id: String) = PhotoRef(id, 1600, 1200)

/** Portrait photo [id]. */
fun portrait(id: String) = PhotoRef(id, 1200, 1600)

/** Photo [id] with unknown size. */
fun unknownSize(id: String) = PhotoRef(id, 0, 0)

/** Ids of the photos on screen. */
val SlideshowUiState.ids: List<String> get() = current?.photos?.map { it.ref.id }.orEmpty()
