package dev.maharshpatel.pframe.app

import android.app.Application
import androidx.work.Configuration
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.system.SystemModule

/**
 * The application (F00 section 4): starts the logger, builds the one [AppContainer],
 * installs F11's crash handler and starts background services. Also supplies WorkManager's
 * configuration so workers get dependencies from [AppContainer.workerFactory] (the default
 * WorkManager initializer is removed in the manifest).
 */
class PFrameApp : Application(), Configuration.Provider {

    /** The app's dependency container. */
    lateinit var container: AppContainer
        private set

    /** Starts logging, builds the container, installs the crash handler, starts services. */
    override fun onCreate() {
        super.onCreate()
        Log.install(this)
        container = AppContainer(this)
        SystemModule.installCrashHandler(this, container.settingsRepository, container.watchdog)
        Log.i(TAG, "PFrame starting")
        container.start()
    }

    /** WorkManager configuration with the app's worker factory. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(container.workerFactory)
            .build()

    private companion object {
        const val TAG = "PFrameApp"
    }
}
