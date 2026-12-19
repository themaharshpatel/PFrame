package dev.maharshpatel.pframe.core.contracts.fakes

import dev.maharshpatel.pframe.core.contracts.ScheduleService
import dev.maharshpatel.pframe.core.contracts.ScreenController
import dev.maharshpatel.pframe.core.model.ScreenState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-memory [ScreenController]. */
class FakeScreenController : ScreenController {

    /** Settable screen state. */
    val screenState = MutableStateFlow<ScreenState>(ScreenState.On)

    /** Last value passed to [setWindowBrightness]. */
    var brightness: Float? = null
        private set

    /** Screen state. */
    override val state: StateFlow<ScreenState> = screenState.asStateFlow()

    /** Sets state `Off`. */
    override suspend fun sleep() {
        screenState.value = ScreenState.Off
    }

    /** Sets state `On`. */
    override suspend fun wake() {
        screenState.value = ScreenState.On
    }

    /** Records [level]. */
    override fun setWindowBrightness(level: Float?) {
        brightness = level
    }
}

/** In-memory [ScheduleService], always active unless [activeState] is changed. */
class FakeScheduleService : ScheduleService {

    /** Settable active flag. */
    val activeState = MutableStateFlow(true)

    /** Values passed to [wakeForMinutes]. */
    val wakes = mutableListOf<Int>()

    /** Active flag. */
    override val active: StateFlow<Boolean> = activeState.asStateFlow()

    /** Records [n] and sets active. */
    override fun wakeForMinutes(n: Int) {
        wakes += n
        activeState.value = true
    }
}
