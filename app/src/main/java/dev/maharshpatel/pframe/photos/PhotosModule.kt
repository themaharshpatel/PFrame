package dev.maharshpatel.pframe.photos

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import dev.maharshpatel.pframe.core.contracts.DeviceMode
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.ImageService
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.photos.db.PFrameDb
import dev.maharshpatel.pframe.system.SystemModule
import kotlinx.coroutines.CoroutineScope

/**
 * Factory of F03's objects (photo pool, refresh worker). Called only by `AppContainer`.
 */
object PhotosModule {

    /**
     * Creates the Room-backed [PhotoPool] (F03) and starts its background work (memories at
     * start and midnight, first build, worker enqueue) in [appScope]. Does not block.
     *
     * @param context application context (Room, WorkManager, alarms).
     * @param appScope app-lifetime scope.
     * @param settingsRepository settings (photo sources, refresh hours).
     * @param immich photo search and memories.
     * @param imageService cache checks in offline mode.
     * @param clock time source (midnight, built-at).
     * @param dispatchers dispatchers; Room uses `io`.
     * @param deviceMode exact alarm permission (midnight alarm exact or inexact).
     */
    fun createPhotoPool(
        context: Context,
        appScope: CoroutineScope,
        settingsRepository: SettingsRepository,
        immich: ImmichRepository,
        imageService: ImageService,
        clock: AppClock,
        dispatchers: DispatcherProvider,
        deviceMode: DeviceMode,
    ): PhotoPool = RoomPhotoPool(
        db = PFrameDb.open(context),
        scope = appScope,
        settingsRepository = settingsRepository,
        immich = immich,
        images = imageService,
        clock = clock,
        dispatchers = dispatchers,
        refreshScheduler = WorkManagerRefreshScheduler(context.applicationContext),
        midnightAlarm = AlarmManagerMidnightAlarm(
            context.applicationContext,
            SystemModule.alarmSetter(context, deviceMode),
        ),
    ).also { it.start() }

    /**
     * Creates the [WorkerFactory] for F03's workers ([PoolRefreshWorker]). `PFrameApp` adds it
     * to WorkManager's configuration. Returns null from `createWorker` for unknown class names.
     *
     * @param photoPool provider of the pool; called only when a worker runs.
     */
    fun createWorkerFactory(photoPool: () -> PhotoPool): WorkerFactory = object : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker? = when (workerClassName) {
            PoolRefreshWorker::class.java.name -> PoolRefreshWorker(appContext, workerParameters, photoPool())
            else -> null
        }
    }
}
