package dev.maharshpatel.pframe.images

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowHardware
import coil3.request.bitmapConfig
import coil3.serviceLoaderEnabled
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.model.SettingsLimits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.io.File

/**
 * Factory of F04's [ImageService]. Called only by `AppContainer`.
 */
object ImagesModule {

    /** Memory cache limit (F04 section 1, NFR-3). */
    const val MEMORY_CACHE_BYTES = 48L * 1024 * 1024

    /** Disk cache folder under `getCacheDir()`. */
    const val DISK_CACHE_DIR = "images"

    private const val MB = 1024L * 1024

    /** How long building the disk cache waits for settings to be read from disk. */
    private const val SETTINGS_WAIT_MS = 2_000L

    /**
     * Creates the Coil-backed [ImageService] (F04 sections 1 to 6).
     *
     * @param context application context (disk cache folder, trim-memory callbacks).
     * @param immichHttp authenticated client for Coil's network fetcher.
     * @param immich repository for preview URLs.
     * @param settingsRepository settings (cache size, fit mode, blur strength).
     * @param appScope app-lifetime scope for prefetch.
     * @param dispatchers dispatchers.
     */
    fun createImageService(
        context: Context,
        immichHttp: OkHttpClient,
        immich: ImmichRepository,
        settingsRepository: SettingsRepository,
        appScope: CoroutineScope,
        dispatchers: DispatcherProvider,
    ): ImageService {
        val app = context.applicationContext
        val loader = newImageLoader(
            context = app,
            callFactory = { immichHttp },
            diskDir = File(app.cacheDir, DISK_CACHE_DIR),
            diskCacheBytes = {
                // The size is fixed when the cache is first used; a change applies after the
                // next app start (F04 section 1, F09 says so under the slider).
                val settings = runBlocking {
                    withTimeoutOrNull(SETTINGS_WAIT_MS) { settingsRepository.firstLoaded() }
                } ?: settingsRepository.settings.value
                settings.system.cacheMb.coerceIn(SettingsLimits.CACHE_MB) * MB
            },
        )
        val service = CoilImageService(app, loader, immich, settingsRepository.settings, appScope, dispatchers)
        app.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) = service.onTrimMemory(level)
            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = service.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        })
        return service
    }

    /**
     * Builds the one shared Coil [ImageLoader] (F04 section 1): network through [callFactory]
     * only (the service loader is off, so no unauthenticated default client is picked up),
     * 48 MB memory cache, disk cache in [diskDir] sized by [diskCacheBytes] on first use,
     * ARGB_8888 with hardware bitmaps allowed, no crossfade (Coil's default; F05 owns
     * transitions). Server cache headers are ignored: Coil 3's default `CacheStrategy` stores
     * every 2xx response and serves the disk copy without asking the server.
     *
     * @param extraComponents components added before the network fetcher (tests add fakes).
     */
    fun newImageLoader(
        context: Context,
        callFactory: () -> Call.Factory,
        diskDir: File,
        diskCacheBytes: () -> Long,
        extraComponents: ComponentRegistry.Builder.() -> Unit = {},
    ): ImageLoader = ImageLoader.Builder(context)
        .serviceLoaderEnabled(false)
        .components {
            extraComponents()
            add(OkHttpNetworkFetcherFactory(callFactory = callFactory))
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizeBytes(MEMORY_CACHE_BYTES)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(diskDir.toOkioPath())
                .maxSizeBytes(diskCacheBytes())
                .build()
        }
        .bitmapConfig(Bitmap.Config.ARGB_8888)
        .allowHardware(true)
        .build()
}
