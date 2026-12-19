package dev.maharshpatel.pframe.weather

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import dev.maharshpatel.pframe.core.log.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Emits each time the default network becomes available (`onAvailable`), including once at
 * registration when a network is already up. Empty if the connectivity service is missing.
 */
internal fun networkAvailableEvents(context: Context): Flow<Unit> = callbackFlow {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    if (manager == null) {
        close()
        return@callbackFlow
    }
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            trySend(Unit)
        }
    }
    try {
        manager.registerDefaultNetworkCallback(callback)
    } catch (e: RuntimeException) {
        Log.w("Weather", "Network callback not registered", e)
        close()
        return@callbackFlow
    }
    awaitClose {
        try {
            manager.unregisterNetworkCallback(callback)
        } catch (_: RuntimeException) {
            // Already unregistered.
        }
    }
}
