package dev.maharshpatel.pframe.pickers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PoolQuery
import dev.maharshpatel.pframe.core.model.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The live match line's state (F10 section 4).
 *
 * @property count last known count, null before the first answer.
 * @property loading a count is pending; the UI greys [count] meanwhile.
 * @property failed the last count failed ("Couldn't count photos").
 */
data class MatchCountState(
    val count: Int? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
)

/**
 * Counts photos matching a photo-source draft (SRC-12). Each change restarts a [debounceMs]
 * timer; only the last query is counted, and a newer query cancels a count still running
 * (F02's count can fall back to slow paging). Changes that give the same [PoolQuery] (for
 * example memories or order) do not count again.
 *
 * @param immich where counts come from.
 * @param scope scope of the counting job, for example `viewModelScope`.
 * @param debounceMs quiet time after the last change before counting.
 */
@OptIn(FlowPreview::class)
class MatchCounter(
    private val immich: ImmichRepository,
    scope: CoroutineScope,
    debounceMs: Long = DEBOUNCE_MS,
) {
    private data class Request(val query: PoolQuery, val attempt: Int)

    private val requests = MutableStateFlow<Request?>(null)
    private val mutableState = MutableStateFlow(MatchCountState())
    private var attempts = 0

    /** Current state of the match line. */
    val state: StateFlow<MatchCountState> = mutableState.asStateFlow()

    init {
        scope.launch {
            requests.filterNotNull().debounce(debounceMs).collectLatest { request ->
                when (val out = immich.countMatches(request.query)) {
                    is Outcome.Ok -> mutableState.value = MatchCountState(count = out.value)
                    is Outcome.Err -> {
                        Log.w(TAG, "Count failed: ${out.failure::class.simpleName}")
                        mutableState.update { it.copy(loading = false, failed = true) }
                    }
                }
            }
        }
    }

    /** Counts [photos] after the debounce, unless it gives the query already counted. */
    fun update(photos: Settings.Photos) {
        val query = PoolQuery.from(photos)
        val current = requests.value
        if (current != null && current.query == query) return
        requests.value = Request(query, attempts)
        mutableState.update { it.copy(loading = true, failed = false) }
    }

    /** Counts the last query again (retry icon). */
    fun retry() {
        val current = requests.value ?: return
        attempts++
        requests.value = current.copy(attempt = attempts)
        mutableState.update { it.copy(loading = true, failed = false) }
    }

    /** Companion with the debounce time. */
    companion object {
        /** Debounce of the live count (F10 section 4). */
        const val DEBOUNCE_MS = 500L
        private const val TAG = "MatchCounter"
    }
}

/**
 * ViewModel holding one [MatchCounter] for [SourcesPanel].
 *
 * @param immich where counts come from.
 */
class MatchCountViewModel(immich: ImmichRepository) : ViewModel() {

    /** The counter, running in `viewModelScope`. */
    val counter = MatchCounter(immich, viewModelScope)
}
