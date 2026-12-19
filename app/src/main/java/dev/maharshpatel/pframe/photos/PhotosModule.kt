package dev.maharshpatel.pframe.photos

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.contracts.fakes.FakePhotoPool
import dev.maharshpatel.pframe.core.model.AppClock
import kotlinx.coroutines.CoroutineScope

/**
 * Factory of F03's objects (photo pool, refresh worker). Called only by `AppContainer`.
 * F00 stub: returns [FakePhotoPool] and a worker factory that creates nothing.
 * F03 replaces the bodies.
 */
object PhotosModule {

    /**
     * Creates the Room-backed [PhotoPool] (F03). The constructor must not block; start
     * background work (memories at start and midnight, first build, worker enqueue) in
     * [appScope].
     *
     * @param context application context (Room, WorkManager, alarms).
     * @param appScope app-lifetime scope.
     * @param settingsRepository settings (photo sources, refresh hours).
     * @param immich photo search and memories.
     * @param imageService cache checks in offline mode.
     * @param clock time source (midnight, built-at).
     * @param dispatchers dispatchers; Room uses `io`.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createPhotoPool(
        context: Context,
        appScope: CoroutineScope,
        settingsRepository: SettingsRepository,
        immich: ImmichRepository,
        imageService: ImageService,
        clock: AppClock,
        dispatchers: DispatcherProvider,
    ): PhotoPool = FakePhotoPool()

    /**
     * Creates the [WorkerFactory] for F03's workers (`PoolRefreshWorker`). `PFrameApp` adds it
     * to WorkManager's configuration. Return null from `createWorker` for unknown class names.
     *
     * @param photoPool provider of the pool; called only when a worker runs.
     */
    @Suppress("UNUSED_PARAMETER")
    fun createWorkerFactory(photoPool: () -> PhotoPool): WorkerFactory = object : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker? = null
    }
}
