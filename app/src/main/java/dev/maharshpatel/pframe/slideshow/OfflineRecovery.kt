package dev.maharshpatel.pframe.slideshow

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.contracts.PhotoPool
import dev.maharshpatel.pframe.core.contracts.SettingsRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.AppClock
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.PoolState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import java.time.Duration

/**
 * Network recovery while offline (F05 section 7, OFF-3, NFR-7): probes Immich with a one-item
 * search with backoff 5 s, 10 s, 20 s, 40 s, then every 60 s, or at once when [kick] fires
 * (a network became available). A success clears F03's offline mode through
 * `ImmichRepository.lastCallFailure`; then [onRecovered] rebuilds a stale pool.
 *
 * @param pool the photo pool.
 * @param immich the Immich repository.
 * @param settings settings (photo query, refresh hours).
 * @param clock time source for the pool age.
 */
class OfflineRecovery(
    private val pool: PhotoPool,
    private val immich: ImmichRepository,
    private val settings: SettingsRepository,
    private val clock: AppClock,
) {

    /** Network-available signals; conflated, read by [recover]. */
    val kick = Channel<Unit>(Channel.CONFLATED)

    /**
     * Probes until one call succeeds, then calls [onRecovered]. Runs until cancelled
     * (callers cancel it when offline mode ends by itself).
     */
    suspend fun recover() {
        kick.tryReceive()
        var attempt = 0
        while (true) {
            waitOrKick(backoffMs(attempt))
            val query = PoolQuery.from(settings.settings.value.photos)
            when (val result = immich.searchPage(query, cursor = null, pageSize = 1)) {
                is Outcome.Ok -> {
                    Log.i(TAG, "Server reachable again after ${attempt + 1} probe(s)")
                    onRecovered()
                    return
                }
                is Outcome.Err -> Log.d(TAG, "Probe ${attempt + 1} failed: ${result.failure.javaClass.simpleName}")
            }
            attempt++
        }
    }

    /** Rebuilds the pool when it is empty, failed, or older than `refreshHours`. */
    suspend fun onRecovered() {
        if (isStale(pool.state.value)) {
            Log.i(TAG, "Pool stale after recovery, rebuilding")
            pool.rebuild("recovered")
        }
    }

    private fun isStale(state: PoolState): Boolean = when (state) {
        PoolState.Empty -> true
        is PoolState.Failed -> true
        is PoolState.Building -> false
        is PoolState.Ready -> {
            val hours = settings.settings.value.photos.refreshHours.toLong()
            Duration.between(state.builtAt, clock.now().toInstant()) > Duration.ofHours(hours)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun waitOrKick(ms: Long) {
        select {
            kick.onReceive { }
            onTimeout(ms) { }
        }
    }

    /** Backoff schedule. */
    companion object {
        private const val TAG = "OfflineRecovery"
        private val STEPS_MS = longArrayOf(5_000, 10_000, 20_000, 40_000)

        /** Steady interval after the first four probes. */
        const val STEADY_MS = 60_000L

        /** Wait before probe number [attempt] (0-based): 5 s, 10 s, 20 s, 40 s, then 60 s. */
        fun backoffMs(attempt: Int): Long = STEPS_MS.getOrElse(attempt) { STEADY_MS }
    }
}

/**
 * Emits each time the default network becomes available
 * (`ConnectivityManager.registerDefaultNetworkCallback`, F05 section 7).
 */
fun networkAvailableFlow(context: Context): Flow<Unit> {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return emptyFlow()
    return callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(Unit)
            }
        }
        val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        awaitClose { if (registered) runCatching { manager.unregisterNetworkCallback(callback) } }
    }
}
