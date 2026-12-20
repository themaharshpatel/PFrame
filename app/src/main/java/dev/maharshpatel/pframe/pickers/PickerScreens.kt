package dev.maharshpatel.pframe.pickers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.ImageLoader
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.contracts.fakes.SampleData
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.AllScreensPreview
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import dev.maharshpatel.pframe.core.ui.PFrameTheme

/**
 * Route `settings/albums?mode=` (F10): album picker. Done returns the edited draft with
 * [Navigator.backWithPhotos]; Back cancels with [Navigator.back].
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 * @param mode include or exclude.
 * @param draft photo-source draft of the screen that opened the picker.
 */
@Composable
fun AlbumPickerScreen(container: AppContainer, navigator: Navigator, mode: PickerMode, draft: Settings.Photos) {
    AlbumPicker(
        viewModel = pickerViewModel(container, PickerKind.Albums, mode, draft),
        imageLoader = container.imageLoader,
        onDone = navigator::backWithPhotos,
        onBack = navigator::back,
    )
}

/**
 * Route `settings/people?mode=` (F10): people picker. Same result rules as
 * [AlbumPickerScreen].
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 * @param mode include or exclude.
 * @param draft photo-source draft of the screen that opened the picker.
 */
@Composable
fun PeoplePickerScreen(container: AppContainer, navigator: Navigator, mode: PickerMode, draft: Settings.Photos) {
    PeoplePicker(
        viewModel = pickerViewModel(container, PickerKind.People, mode, draft),
        imageLoader = container.imageLoader,
        onDone = navigator::backWithPhotos,
        onBack = navigator::back,
    )
}

@Composable
private fun pickerViewModel(
    container: AppContainer,
    kind: PickerKind,
    mode: PickerMode,
    draft: Settings.Photos,
): PickerViewModel = viewModel(
    key = "pickers:$kind:$mode",
    factory = viewModelFactory {
        initializer { PickerViewModel(kind, mode, draft, container.immichRepository) }
    },
)

/**
 * Full-screen album picker (F10 section 2) driven by [viewModel].
 *
 * @param viewModel picker state, built with [PickerKind.Albums].
 * @param imageLoader the shared Coil loader (`ImageService.imageLoader`) for covers.
 * @param onDone called with the caller's draft, its album set replaced by the selection.
 * @param onBack called on Back; nothing is returned.
 */
@Composable
fun AlbumPicker(
    viewModel: PickerViewModel,
    imageLoader: ImageLoader,
    onDone: (Settings.Photos) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AlbumPickerContent(
        state = state,
        imageLoader = imageLoader,
        onQueryChange = viewModel::onQueryChange,
        onToggle = viewModel::onToggle,
        onRemove = viewModel::onRemove,
        onRetry = viewModel::onRetry,
        onDone = { onDone(viewModel.result()) },
        onBack = onBack,
    )
}

/**
 * Full-screen people picker (F10 section 3) driven by [viewModel].
 *
 * @param viewModel picker state, built with [PickerKind.People].
 * @param imageLoader the shared Coil loader (`ImageService.imageLoader`) for faces.
 * @param onDone called with the caller's draft, its people set replaced by the selection.
 * @param onBack called on Back; nothing is returned.
 */
@Composable
fun PeoplePicker(
    viewModel: PickerViewModel,
    imageLoader: ImageLoader,
    onDone: (Settings.Photos) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    PeoplePickerContent(
        state = state,
        imageLoader = imageLoader,
        onQueryChange = viewModel::onQueryChange,
        onToggle = viewModel::onToggle,
        onRemove = viewModel::onRemove,
        onRetry = viewModel::onRetry,
        onDone = { onDone(viewModel.result()) },
        onBack = onBack,
    )
}

/** Stateless album picker. */
@Composable
internal fun AlbumPickerContent(
    state: PickerUiState,
    imageLoader: ImageLoader,
    onQueryChange: (String) -> Unit,
    onToggle: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    PickerFrame(
        title = stringResource(
            if (state.mode == PickerMode.Include) R.string.pickers_albums_include_title else R.string.pickers_albums_exclude_title,
        ),
        searchHint = stringResource(R.string.pickers_search_albums),
        emptyText = stringResource(R.string.pickers_no_albums),
        state = state,
        onQueryChange = onQueryChange,
        onRemove = onRemove,
        onRetry = onRetry,
        onDone = onDone,
        onBack = onBack,
    ) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(state.rows, key = { it.item.id }) { row ->
                AlbumRow(row, imageLoader, onToggle)
            }
        }
    }
}

/** Stateless people picker. */
@Composable
internal fun PeoplePickerContent(
    state: PickerUiState,
    imageLoader: ImageLoader,
    onQueryChange: (String) -> Unit,
    onToggle: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    PickerFrame(
        title = stringResource(
            if (state.mode == PickerMode.Include) R.string.pickers_people_include_title else R.string.pickers_people_exclude_title,
        ),
        searchHint = stringResource(R.string.pickers_search_people),
        emptyText = stringResource(R.string.pickers_no_people),
        state = state,
        onQueryChange = onQueryChange,
        onRemove = onRemove,
        onRetry = onRetry,
        onDone = onDone,
        onBack = onBack,
    ) {
        // 200 dp cells give 5 columns on the frame's 1138 dp width; 112 dp cells give 3 on a
        // phone held upright.
        val cell = if (LocalWindowSize.current.isCompact) PERSON_CELL_MIN_COMPACT else PERSON_CELL_MIN
        LazyVerticalGrid(
            columns = GridCells.Adaptive(cell),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(state.rows, key = { it.item.id }) { row ->
                PersonCell(row, imageLoader, onToggle)
            }
        }
    }
}

@Composable
private fun PickerFrame(
    title: String,
    searchHint: String,
    emptyText: String,
    state: PickerUiState,
    onQueryChange: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRetry: () -> Unit,
    onDone: () -> Unit,
    onBack: () -> Unit,
    list: @Composable () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = if (LocalWindowSize.current.isCompact) 16.dp else 32.dp, vertical = 16.dp),
    ) {
        PickerTopBar(title, onBack, onDone)
        PickerSearchField(state.query, searchHint, onQueryChange)
        PickerChips(state.chips, onRemove)
        val failure = state.failure
        when {
            state.loading -> SkeletonRows()
            failure != null -> PickerError(failure, onRetry)
            state.rows.isEmpty() && state.query.isNotBlank() ->
                PickerMessage(stringResource(R.string.pickers_no_results, state.query.trim()))
            state.rows.isEmpty() -> PickerMessage(emptyText)
            else -> list()
        }
    }
}

@Composable
private fun AlbumRow(row: PickerRow, imageLoader: ImageLoader, onToggle: (String) -> Unit) {
    val enabled = row.selected || row.conflict == PickerConflict.None
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .toggleable(value = row.selected, enabled = enabled, role = Role.Checkbox) { onToggle(row.item.id) }
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .testTag(PickerTags.row(row.item.id)),
    ) {
        PickerImage(row.item.imageUrl, imageLoader, THUMB_SIZE, RoundedCornerShape(8.dp))
        Spacer(Modifier.size(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                row.item.name,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                albumDetail(row),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        if (row.item.shared) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(4.dp)) {
                Text(
                    stringResource(R.string.pickers_shared),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Spacer(Modifier.size(16.dp))
        }
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            if (row.selected) {
                Icon(
                    painterResource(R.drawable.pickers_check),
                    contentDescription = stringResource(R.string.pickers_selected),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun albumDetail(row: PickerRow): String {
    val count = row.item.photoCount ?: 0
    val photos = pluralStringResource(R.plurals.pickers_album_photos, count, formatCount(count))
    val conflict = conflictText(row.conflict) ?: return photos
    return "$photos · $conflict"
}

@Composable
private fun conflictText(conflict: PickerConflict): String? = when (conflict) {
    PickerConflict.None -> null
    PickerConflict.AlreadyIncluded -> stringResource(R.string.pickers_already_included)
    PickerConflict.AlreadyExcluded -> stringResource(R.string.pickers_already_excluded)
}

@Composable
private fun PersonCell(row: PickerRow, imageLoader: ImageLoader, onToggle: (String) -> Unit) {
    val enabled = row.selected || row.conflict == PickerConflict.None
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = row.selected, enabled = enabled, role = Role.Checkbox) { onToggle(row.item.id) }
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(vertical = 8.dp)
            .testTag(PickerTags.row(row.item.id)),
    ) {
        Box {
            PickerImage(row.item.imageUrl, imageLoader, FACE_SIZE, CircleShape)
            if (row.selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(32.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                ) {
                    Icon(
                        painterResource(R.drawable.pickers_check),
                        contentDescription = stringResource(R.string.pickers_selected),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            row.item.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        conflictText(row.conflict)?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

private const val DISABLED_ALPHA = 0.45f
private val FACE_SIZE = 96.dp
private val PERSON_CELL_MIN = 200.dp
private val PERSON_CELL_MIN_COMPACT = 112.dp

private fun previewState(kind: PickerKind, mode: PickerMode): PickerUiState {
    val rows = when (kind) {
        PickerKind.Albums -> SampleData.albums.map { PickerItem(it.id, it.name, null, it.assetCount, it.shared) }
        PickerKind.People -> SampleData.people.map { PickerItem(it.id, it.name, null) }
    }.mapIndexed { i, item ->
        PickerRow(item, selected = i == 0, conflict = if (i == 2) PickerConflict.AlreadyExcluded else PickerConflict.None)
    }
    return PickerUiState(kind, mode, loading = false, rows = rows, chips = listOf(PickerChip(rows[0].item.id, rows[0].item.name)))
}

@AllScreensPreview
@Composable
private fun AlbumPickerPreview() {
    PFrameTheme {
        AlbumPickerContent(
            previewState(PickerKind.Albums, PickerMode.Include),
            ImageLoader(LocalContext.current),
            {}, {}, {}, {}, {}, {},
        )
    }
}

@AllScreensPreview
@Composable
private fun PeoplePickerPreview() {
    PFrameTheme {
        PeoplePickerContent(
            previewState(PickerKind.People, PickerMode.Include),
            ImageLoader(LocalContext.current),
            {}, {}, {}, {}, {}, {},
        )
    }
}
