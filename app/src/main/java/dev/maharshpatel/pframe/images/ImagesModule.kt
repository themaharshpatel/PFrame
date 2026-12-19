package dev.maharshpatel.pframe.images

import android.content.Context
import coil3.ImageLoader
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakeImageService
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient

/**
 * Factory of F04's [ImageService]. Called only by `AppContainer`.
 * F00 stub: returns [FakeImageService] with a default Coil loader. F04 replaces the body.
 */
object ImagesModule {

    /**
     * Creates the Coil-backed [ImageService] (F04 sections 1 to 5).
     *
     * @param context application context (disk cache folder, trim-memory callbacks).
     * @param immichHttp authenticated client for Coil's network fetcher.
     * @param immich repository for preview URLs.
     * @param settingsRepository settings (cache size, fit mode, blur strength).
     * @param appScope app-lifetime scope for prefetch.
     * @param dispatchers dispatchers.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createImageService(
        context: Context,
        immichHttp: OkHttpClient,
        immich: ImmichRepository,
        settingsRepository: SettingsRepository,
        appScope: CoroutineScope,
        dispatchers: DispatcherProvider,
    ): ImageService = FakeImageService(ImageLoader.Builder(context).build())
}
