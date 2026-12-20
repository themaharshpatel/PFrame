package dev.maharshpatel.pframe.pickers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.maharshpatel.pframe.core.contracts.ImmichRepository
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.model.Failure
import dev.maharshpatel.pframe.core.model.Outcome
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.map
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One album or person as a picker shows it.
 *
 * @property id album or person id.
 * @property name display name.
 * @property imageUrl absolute cover or face URL, null when the album has no cover.
 * @property photoCount number of photos (albums only).
 * @property shared shared album (albums only).
 */
data class PickerItem(
    val id: String,
    val name: String,
    val imageUrl: String?,
    val photoCount: Int? = null,
    val shared: Boolean = false,
)

/**
 * One visible row or grid cell.
 *
 * @property item the album or person.
 * @property selected checked.
 * @property conflict why it cannot be selected, if so.
 */
data class PickerRow(val item: PickerItem, val selected: Boolean, val conflict: PickerConflict)

/**
 * One chip under the search box.
 *
 * @property id selected id.
 * @property name its name, null if the server no longer lists it.
 */
data class PickerChip(val id: String, val name: String?)

/**
 * State of a picker screen.
 *
 * @property kind albums or people.
 * @property mode include or exclude.
 * @property loading first load (or retry) running: show skeleton rows.
 * @property failure load failed: show the error and Retry.
 * @property query search text.
 * @property rows items matching [query], sorted by name.
 * @property chips selected items in the order they were chosen.
 */
data class PickerUiState(
    val kind: PickerKind,
    val mode: PickerMode,
    val loading: Boolean = true,
    val failure: Failure? = null,
    val query: String = "",
    val rows: List<PickerRow> = emptyList(),
    val chips: List<PickerChip> = emptyList(),
)

/**
 * ViewModel of the album and people pickers (F10 sections 2, 3 and 5). Works on a copy of
 * the caller's [draft]; nothing is saved here. [result] gives the edited draft for Done.
 *
 * @param kind albums or people.
 * @param mode include or exclude.
 * @param draft photo-source draft of the screen that opened the picker.
 * @param immich source of albums, people and image URLs.
 */
class PickerViewModel(
    private val kind: PickerKind,
    private val mode: PickerMode,
    private val draft: Settings.Photos,
    private val immich: ImmichRepository,
) : ViewModel() {

    private var items: List<PickerItem> = emptyList()
    private var selected: List<String> = emptyList()
    private var loadJob: Job? = null
    private var loadedOnce = false

    private val mutableState = MutableStateFlow(PickerUiState(kind, mode))

    /** Screen state. */
    val state: StateFlow<PickerUiState> = mutableState.asStateFlow()

    init {
        selected = PickerRules.selectedIds(kind, mode, draft).toList()
        load(forceReload = false)
    }

    /** Filters the list by [text] as the owner types. */
    fun onQueryChange(text: String) {
        mutableState.update { it.copy(query = text) }
        publish()
    }

    /** Selects or unselects [id]; items with a conflict cannot be selected. */
    fun onToggle(id: String) {
        selected = PickerRules.toggle(selected, id, PickerRules.conflictOf(kind, mode, draft, id))
        publish()
    }

    /** Unselects [id] (chip close icon). */
    fun onRemove(id: String) {
        selected = selected - id
        publish()
    }

    /** Loads again, bypassing F02's 5 minute cache. */
    fun onRetry() = load(forceReload = true)

    /** The caller's draft with this picker's set replaced by the selection (Done). */
    fun result(): Settings.Photos = PickerRules.withSelection(kind, mode, draft, selected.toSet())

    private fun load(forceReload: Boolean) {
        loadJob?.cancel()
        mutableState.update { it.copy(loading = true, failure = null) }
        loadJob = viewModelScope.launch {
            when (val out = fetch(forceReload)) {
                is Outcome.Ok -> {
                    items = out.value.sortedWith(compareBy({ PickerSearch.normalize(it.name) }, { it.name }, { it.id }))
                    if (!loadedOnce) {
                        // Chips of the saved selection: by name, then ids the server no longer lists.
                        val order = items.withIndex().associate { it.value.id to it.index }
                        selected = selected.sortedBy { order[it] ?: Int.MAX_VALUE }
                        loadedOnce = true
                    }
                    mutableState.update { it.copy(loading = false, failure = null) }
                }
                is Outcome.Err -> {
                    Log.w(TAG, "Load failed: ${out.failure::class.simpleName}")
                    mutableState.update { it.copy(loading = false, failure = out.failure) }
                }
            }
            publish()
        }
    }

    private suspend fun fetch(forceReload: Boolean): Outcome<List<PickerItem>> = when (kind) {
        PickerKind.Albums -> immich.albums(forceReload).map { list ->
            list.map { PickerItem(it.id, it.name, it.coverAssetId?.let(immich::thumbnailUrl), it.assetCount, it.shared) }
        }
        PickerKind.People -> immich.people(forceReload).map { list ->
            list.map { PickerItem(it.id, it.name, immich.personFaceUrl(it.id)) }
        }
    }

    private fun publish() {
        val chosen = selected.toSet()
        val byId = items.associateBy { it.id }
        mutableState.update { current ->
            current.copy(
                rows = PickerSearch.filter(items, current.query) { it.name }.map {
                    PickerRow(it, it.id in chosen, PickerRules.conflictOf(kind, mode, draft, it.id))
                },
                chips = selected.map { PickerChip(it, byId[it]?.name) },
            )
        }
    }

    private companion object {
        const val TAG = "Picker"
    }
}
