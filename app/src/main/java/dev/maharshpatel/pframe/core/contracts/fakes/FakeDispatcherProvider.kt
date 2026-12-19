package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher

/**
 * [DispatcherProvider] that runs everything on [dispatcher], for example a
 * `StandardTestDispatcher` in tests.
 */
class FakeDispatcherProvider(private val dispatcher: CoroutineDispatcher) : DispatcherProvider {
    /** [dispatcher]. */
    override val main: CoroutineDispatcher get() = dispatcher

    /** [dispatcher]. */
    override val io: CoroutineDispatcher get() = dispatcher

    /** [dispatcher]. */
    override val default: CoroutineDispatcher get() = dispatcher
}
