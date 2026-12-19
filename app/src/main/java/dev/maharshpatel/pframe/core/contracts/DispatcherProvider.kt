package dev.maharshpatel.pframe.core.contracts

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Coroutine dispatchers, injected so tests can swap them (F00 section 8). `io` is used only
 * inside repositories.
 */
interface DispatcherProvider {

    /** UI thread. */
    val main: CoroutineDispatcher

    /** Blocking I/O, inside repositories only. */
    val io: CoroutineDispatcher

    /** CPU work. */
    val default: CoroutineDispatcher
}

/** The real dispatchers. */
object DefaultDispatcherProvider : DispatcherProvider {
    /** [Dispatchers.Main]. */
    override val main: CoroutineDispatcher get() = Dispatchers.Main

    /** [Dispatchers.IO]. */
    override val io: CoroutineDispatcher get() = Dispatchers.IO

    /** [Dispatchers.Default]. */
    override val default: CoroutineDispatcher get() = Dispatchers.Default
}
