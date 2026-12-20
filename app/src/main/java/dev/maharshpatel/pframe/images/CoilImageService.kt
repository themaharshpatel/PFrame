package dev.maharshpatel.pframe.images

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.ImageLoader
import coil3.network.HttpException
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.toBitmap
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.FitMode
import dev.maharshpatel.pframe.core.model.LoadedPhoto
import dev.maharshpatel.pframe.core.model.OverlayStyle
import dev.maharshpatel.pframe.core.model.OverlayTextColor
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PhotoRef
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * F04's [ImageService] on the shared Coil [imageLoader] (built by [ImagesModule.newImageLoader]).
 *
 * - [load]: the preview at screen size (sections 2 and 6) plus, for `FitBlur` or Blur style
 *   overlays, a 64×40 blurred and darkened copy from the same disk cache entry.
 * - [prefetch]: the next photo into memory, photos 2 and 3 to disk only (section 4).
 * - [isCached], [clearCache], [cacheBytes]: the disk cache (sections 1 and 5).
 *
 * Requests for one photo id run one after another (a per-id lock), so `load` and `prefetch`
 * of the same photo download it once: the second request is a disk or memory cache hit.
 *
 * @param allowHardware hardware bitmaps for the sharp photo (on in the app; tests turn it off).
 * @param screenSize the screen in pixels in the current orientation, read for every sharp
 *   request (phones and tablets, 2026-12-20; it was a fixed 1280×800).
 * @param timeoutMs time limit of [load] (30 s, section 2 step 5).
 */
class CoilImageService(
    private val context: Context,
    override val imageLoader: ImageLoader,
    private val immich: ImmichRepository,
    private val settings: StateFlow<Settings>,
    private val appScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val allowHardware: Boolean = true,
    private val timeoutMs: Long = LOAD_TIMEOUT_MS,
    private val screenSize: () -> PixelSize = DisplayScreenSize(context),
) : ImageService {

    private val locks = KeyedMutex()
    private val prefetching = ConcurrentHashMap<String, Job>()

    /**
     * Loads the preview of [ref] at most screen size (1280×800 on the frame) with its blurred
     * background.
     * 404 gives [Failure.NotFound]; more than 30 s gives [Failure.Timeout]. A failed
     * background only leaves [LoadedPhoto.background] null.
     */
    override suspend fun load(ref: PhotoRef): Outcome<LoadedPhoto> {
        val url = immich.previewUrl(ref.id)
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            return Outcome.Err(Failure.BadResponse("server not configured"))
        }
        val radius = backgroundRadius()
        val result = withTimeoutOrNull(timeoutMs) {
            locks.withLock(ref.id) {
                when (val sharp = execute(sharpRequest(url, CachePolicy.ENABLED), url)) {
                    is Outcome.Err -> sharp
                    is Outcome.Ok -> {
                        val background = radius?.let { r ->
                            (execute(backgroundRequest(url, r), url) as? Outcome.Ok)?.value
                        }
                        val bitmap = sharp.value
                        Outcome.Ok(
                            LoadedPhoto(
                                id = ref.id,
                                sharp = bitmap.asImageBitmap(),
                                background = background?.asImageBitmap(),
                                isPortrait = bitmap.height > bitmap.width,
                            ),
                        )
                    }
                }
            }
        } ?: Outcome.Err(Failure.Timeout)
        if (result is Outcome.Err) Log.w(TAG, "load ${ref.id} failed: ${result.failure.javaClass.simpleName}")
        return result
    }

    /**
     * Prefetches up to the first 3 of [refs]: the first sharp (memory and disk) with its
     * background, the others to disk only through a cheap 64×40 decode. Returns at once;
     * a photo already being prefetched the same way is skipped.
     */
    override fun prefetch(refs: List<PhotoRef>) {
        refs.take(PREFETCH_COUNT).forEachIndexed { index, ref ->
            val next = index == 0
            val jobKey = (if (next) "next:" else "disk:") + ref.id
            if (prefetching[jobKey]?.isActive == true) return@forEachIndexed
            val job = appScope.launch(dispatchers.io) {
                val url = immich.previewUrl(ref.id)
                if (!url.startsWith("https://") && !url.startsWith("http://")) return@launch
                locks.withLock(ref.id) {
                    if (next) {
                        val sharp = execute(sharpRequest(url, CachePolicy.ENABLED), url)
                        val radius = backgroundRadius()
                        if (sharp is Outcome.Ok && radius != null) execute(backgroundRequest(url, radius), url)
                    } else {
                        execute(diskOnlyRequest(url), url)
                    }
                }
            }
            prefetching[jobKey] = job
            job.invokeOnCompletion { prefetching.remove(jobKey, job) }
        }
    }

    /** True if the preview of [id] is in the disk cache (a file check, no decode). */
    override suspend fun isCached(id: String): Boolean = withContext(dispatchers.io) {
        val diskCache = imageLoader.diskCache ?: return@withContext false
        diskCache.openSnapshot(previewKey(id))?.use { true } ?: false
    }

    /** Clears the memory cache and the disk cache. */
    override suspend fun clearCache() {
        imageLoader.memoryCache?.clear()
        withContext(dispatchers.io) { imageLoader.diskCache?.clear() }
        Log.i(TAG, "image cache cleared")
    }

    /** Bytes in the disk cache now. */
    override fun cacheBytes(): Long = imageLoader.diskCache?.size ?: 0L

    /**
     * Memory pressure (section 6): at `TRIM_MEMORY_RUNNING_LOW` or worse the memory cache is
     * cleared. The photo on screen survives because F05 holds a strong reference to it.
     */
    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            imageLoader.memoryCache?.clear()
        }
    }

    /** The disk cache key of photo [id]'s preview. */
    fun previewKey(id: String): String = ImageKeys.diskKey(immich.previewUrl(id))

    /** Blur radius when a background is needed (FitBlur, Blur overlays or Auto text colour), else null. */
    private fun backgroundRadius(): Int? {
        val s = settings.value
        val needed = s.slideshow.fitMode == FitMode.FitBlur ||
            s.overlays.style == OverlayStyle.Blur ||
            s.overlays.textColor == OverlayTextColor.Auto
        return if (needed) BlurTransformation.radiusFor(s.slideshow.blurStrength) else null
    }

    private fun baseRequest(url: String) = ImageRequest.Builder(context)
        .data(url)
        .diskCacheKey(ImageKeys.diskKey(url))
        .bitmapConfig(Bitmap.Config.ARGB_8888)

    /**
     * The sharp photo at most the current screen size. The size is also a memory cache key
     * extra, so after a rotation the photo is decoded again at the new size instead of
     * reusing a bitmap fitted to the old orientation (the disk copy is reused).
     */
    internal fun sharpRequest(url: String, memory: CachePolicy): ImageRequest {
        val screen = screenSize()
        return baseRequest(url)
            .size(screen.width, screen.height)
            .memoryCacheKeyExtra(SCREEN_KEY_EXTRA, screen.toString())
            .scale(Scale.FIT)
            .precision(Precision.INEXACT)
            .memoryCachePolicy(memory)
            .allowHardware(allowHardware)
            .build()
    }

    internal fun backgroundRequest(url: String, radius: Int): ImageRequest = baseRequest(url)
        .size(BACKGROUND_WIDTH, BACKGROUND_HEIGHT)
        .scale(Scale.FILL)
        .precision(Precision.EXACT)
        .transformations(BlurTransformation(radius))
        .allowHardware(false)
        .build()

    private fun diskOnlyRequest(url: String): ImageRequest = baseRequest(url)
        .size(BACKGROUND_WIDTH, BACKGROUND_HEIGHT)
        .scale(Scale.FILL)
        .precision(Precision.INEXACT)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .allowHardware(false)
        .build()

    private suspend fun execute(request: ImageRequest, url: String): Outcome<Bitmap> =
        when (val result = imageLoader.execute(request)) {
            is SuccessResult -> Outcome.Ok(result.image.toBitmap())
            is ErrorResult -> {
                val error = result.throwable
                if (error is CancellationException) throw error
                Outcome.Err(
                    if (error is HttpException) {
                        ImageFailures.fromHttp(error.response.code, error.response.headers["Content-Type"], url)
                    } else {
                        ImageFailures.fromThrowable(error)
                    },
                )
            }
        }

    /** Sizes and limits of F04. */
    companion object {
        private const val TAG = "images"

        /** Memory cache key extra holding the screen size of a sharp request. */
        const val SCREEN_KEY_EXTRA = "pframe.screen"

        /** Background bitmap width (blur radii are in pixels at this width). */
        const val BACKGROUND_WIDTH = 64

        /** Background bitmap height. */
        const val BACKGROUND_HEIGHT = 40

        /** [load] time limit. */
        const val LOAD_TIMEOUT_MS = 30_000L

        /** Photos [prefetch] looks at: next in memory, then two to disk only. */
        const val PREFETCH_COUNT = 3
    }
}

/** One [Mutex] per key, dropped when nobody holds or waits for it. */
internal class KeyedMutex {
    private class Entry {
        val mutex = Mutex()
        var users = 0
    }

    private val entries = HashMap<String, Entry>()

    suspend fun <T> withLock(key: String, block: suspend () -> T): T {
        val entry = synchronized(entries) {
            entries.getOrPut(key) { Entry() }.also { it.users++ }
        }
        try {
            return entry.mutex.withLock { block() }
        } finally {
            synchronized(entries) {
                entry.users--
                if (entry.users == 0) entries.remove(key)
            }
        }
    }
}
