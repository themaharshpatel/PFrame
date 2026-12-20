package dev.maharshpatel.pframe.app

import android.app.Application
import android.content.Context
import androidx.work.DelegatingWorkerFactory
import androidx.work.WorkerFactory
import coil3.ImageLoader
import dev.maharshpatel.pframe.core.contracts.AppWatchdog
import dev.maharshpatel.pframe.core.contracts.DeviceMode
import dev.maharshpatel.pframe.core.contracts.DefaultDispatcherProvider
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.HomeRole
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.RootShell
import dev.maharshpatel.pframe.core.contracts.ScheduleService
import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.contracts.SecretStore
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.WeatherRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.net.NetModule
import dev.maharshpatel.pframe.core.store.StoreModule
import dev.maharshpatel.pframe.images.ImagesModule
import dev.maharshpatel.pframe.immich.ImmichModule
import dev.maharshpatel.pframe.photos.PhotosModule
import dev.maharshpatel.pframe.schedule.ScheduleModule
import dev.maharshpatel.pframe.system.SystemModule
import dev.maharshpatel.pframe.weather.WeatherModule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

/**
 * Holds every shared object, each created once on first use (F00 section 4). Objects come
 * only from the `<Feature>Module` factories; this file is frozen after F00 (index rule 2).
 *
 * Classes receive dependencies as constructor parameters and never reach into the container.
 * Exceptions: screen composables read it only to build their ViewModel factory, and
 * framework-created classes (receivers, workers) reach it with [Context.appContainer].
 *
 * @param app the application.
 */
class AppContainer(private val app: Application) {

    /** App-lifetime scope for background work; never cancelled. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + DefaultDispatcherProvider.default)

    /** Coroutine dispatchers. */
    val dispatchers: DispatcherProvider = DefaultDispatcherProvider

    /** The only time source. */
    val appClock: AppClock by lazy { SystemAppClock() }

    /** Root access (F11). */
    val rootShell: RootShell by lazy { SystemModule.createRootShell(dispatchers) }

    /** Keystore encryption of secrets (F01). */
    val secretStore: SecretStore by lazy { StoreModule.createSecretStore(app) }

    /** Settings (F01). */
    val settingsRepository: SettingsRepository by lazy {
        StoreModule.createSettingsRepository(app, appScope, secretStore, Log.redactor, rootShell, dispatchers)
    }

    /** Base HTTP client; never used for requests directly (F02). */
    val baseHttp: OkHttpClient by lazy { NetModule.createBaseHttp(app) }

    /** Authenticated client for Immich and Coil (F02). */
    val immichHttp: OkHttpClient by lazy { NetModule.createImmichHttp(baseHttp, settingsRepository.settings) }

    /** Client for weather and geocoding, without secrets (F02). */
    val publicHttp: OkHttpClient by lazy { NetModule.createPublicHttp(baseHttp) }

    /** Immich API (F02). */
    val immichRepository: ImmichRepository by lazy {
        ImmichModule.createImmichRepository(baseHttp, immichHttp, settingsRepository.settings, appClock, dispatchers)
    }

    /** Image loading and cache (F04). */
    val imageService: ImageService by lazy {
        ImagesModule.createImageService(app, immichHttp, immichRepository, settingsRepository, appScope, dispatchers)
    }

    /** Shared Coil loader, from [imageService]. */
    val imageLoader: ImageLoader get() = imageService.imageLoader

    /** Photo pool (F03). */
    val photoPool: PhotoPool by lazy {
        PhotosModule.createPhotoPool(app, appScope, settingsRepository, immichRepository, imageService, appClock, dispatchers, deviceMode)
    }

    /** Weather (F07). */
    val weatherRepository: WeatherRepository by lazy {
        WeatherModule.createWeatherRepository(app, appScope, publicHttp, settingsRepository, appClock, dispatchers)
    }

    /** Home app role (F11). */
    val homeRole: HomeRole by lazy { SystemModule.createHomeRole(app, rootShell, settingsRepository, deviceMode) }

    /** Frame mode and exact alarm permission (F11, phones and tablets). */
    val deviceMode: DeviceMode by lazy { SystemModule.createDeviceMode(app, appScope, settingsRepository, rootShell) }

    /** Restart after crash or kill (F11). */
    val watchdog: AppWatchdog by lazy { SystemModule.createWatchdog(app, appScope, settingsRepository, appClock, rootShell, deviceMode) }

    /** Screen off, on and dim (F12). */
    val screenController: ScreenController by lazy {
        ScheduleModule.createScreenController(app, appScope, rootShell, settingsRepository, deviceMode)
    }

    /** Active hours (F12). */
    val scheduleService: ScheduleService by lazy {
        ScheduleModule.createScheduleService(app, appScope, settingsRepository, screenController, appClock, deviceMode)
    }

    /** WorkManager worker factory with every feature's workers. */
    val workerFactory: WorkerFactory by lazy {
        DelegatingWorkerFactory().apply {
            addFactory(PhotosModule.createWorkerFactory { photoPool })
        }
    }

    /**
     * Starts the app's background services. Called once by `PFrameApp.onCreate` after the
     * logger and crash handler. Creating the services starts their own background work in
     * [appScope]; nothing here blocks.
     */
    fun start() {
        settingsRepository
        SystemModule.onAppStart(app, appScope, rootShell, settingsRepository, deviceMode)
        photoPool
        weatherRepository
        scheduleService
    }
}

/**
 * The [AppContainer] of the running app. Only for classes Android creates itself
 * (broadcast receivers, workers); everything else gets dependencies as parameters.
 */
val Context.appContainer: AppContainer
    get() = (applicationContext as PFrameApp).container
