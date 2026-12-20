package dev.maharshpatel.pframe.pickers

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.model.MemoriesMode
import dev.maharshpatel.pframe.core.model.PickerMode
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.ui.FramePreview
import dev.maharshpatel.pframe.core.ui.PFrameColors
import dev.maharshpatel.pframe.core.ui.PFrameTheme

/**
 * Photo sources with the live match count, for setup step 5 (F08) and the settings Photos
 * group (F09). Edits only the caller's draft: every change goes to [onChange], nothing is
 * saved here.
 *
 * The album and people rows open the pickers through [navigator] with the current [photos]
 * as draft. This composable also collects [Navigator.photosResults] and passes each picker
 * result to [onChange], so **the caller must not collect `photosResults` itself**.
 *
 * Put it in a vertically scrolling container; it is a plain column.
 *
 * @param container app dependencies, read only to build the match count ViewModel.
 * @param navigator navigation of the hosting screen.
 * @param photos the caller's current draft.
 * @param onChange receives the edited draft.
 * @param modifier modifier for the root column.
 */
@Composable
fun SourcesPanel(
    container: AppContainer,
    navigator: Navigator,
    photos: Settings.Photos,
    onChange: (Settings.Photos) -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: MatchCountViewModel = viewModel(
        key = "pickers:matchCount",
        factory = viewModelFactory { initializer { MatchCountViewModel(container.immichRepository) } },
    )
    val counter = viewModel.counter
    val count by counter.state.collectAsStateWithLifecycle()
    val latestOnChange by rememberUpdatedState(onChange)
    LaunchedEffect(photos) { counter.update(photos) }
    LaunchedEffect(navigator) { navigator.photosResults.collect { latestOnChange(it) } }
    SourcesPanel(
        photos = photos,
        onChange = onChange,
        onOpenPicker = { kind, mode ->
            when (kind) {
                PickerKind.Albums -> navigator.toAlbumPicker(mode, photos)
                PickerKind.People -> navigator.toPeoplePicker(mode, photos)
            }
        },
        matchCount = count,
        onRetryCount = counter::retry,
        modifier = modifier,
    )
}

/**
 * Stateless sources panel (F10 section 1): All photos switch; Albums and People rows;
 * Favorites and Include archived switches; Memories; Excluded albums and people rows; the
 * live match line. With All photos on, the albums, people and favorites rows are disabled
 * with "Turn off All photos to choose"; excludes and archived stay active.
 *
 * @param photos the caller's current draft.
 * @param onChange receives the edited draft.
 * @param onOpenPicker opens the picker of a kind in a mode.
 * @param matchCount state of the live match line.
 * @param onRetryCount retry icon of a failed count.
 * @param modifier modifier for the root column.
 */
@Composable
fun SourcesPanel(
    photos: Settings.Photos,
    onChange: (Settings.Photos) -> Unit,
    onOpenPicker: (PickerKind, PickerMode) -> Unit,
    matchCount: MatchCountState,
    onRetryCount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sourcesEnabled = !photos.useAllPhotos
    val disabledHint = if (sourcesEnabled) null else stringResource(R.string.pickers_turn_off_all)
    Column(modifier = modifier.fillMaxWidth()) {
        SourceSwitchRow(
            title = stringResource(R.string.pickers_all_photos),
            checked = photos.useAllPhotos,
            onCheckedChange = { onChange(photos.copy(useAllPhotos = it)) },
        )
        SourceLinkRow(
            title = stringResource(R.string.pickers_albums_row, photos.albumIds.size),
            hint = disabledHint,
            enabled = sourcesEnabled,
            onClick = { onOpenPicker(PickerKind.Albums, PickerMode.Include) },
        )
        SourceLinkRow(
            title = stringResource(R.string.pickers_people_row, photos.personIds.size),
            hint = disabledHint,
            enabled = sourcesEnabled,
            onClick = { onOpenPicker(PickerKind.People, PickerMode.Include) },
        )
        SourceSwitchRow(
            title = stringResource(R.string.pickers_favorites),
            hint = disabledHint,
            checked = photos.favoritesOnly,
            enabled = sourcesEnabled,
            onCheckedChange = { onChange(photos.copy(favoritesOnly = it)) },
        )
        SourceSwitchRow(
            title = stringResource(R.string.pickers_archived),
            checked = photos.includeArchived,
            onCheckedChange = { onChange(photos.copy(includeArchived = it)) },
        )
        SourceSwitchRow(
            title = stringResource(R.string.pickers_skip_hidden_people),
            checked = photos.skipHiddenPeople,
            onCheckedChange = { onChange(photos.copy(skipHiddenPeople = it)) },
        )
        MemoriesSetting(
            mode = photos.memories,
            onChange = { onChange(photos.copy(memories = it)) },
            modifier = Modifier.padding(vertical = 8.dp),
        )
        SourceLinkRow(
            title = stringResource(R.string.pickers_excluded_albums_row, photos.excludedAlbumIds.size),
            onClick = { onOpenPicker(PickerKind.Albums, PickerMode.Exclude) },
        )
        SourceLinkRow(
            title = stringResource(R.string.pickers_excluded_people_row, photos.excludedPersonIds.size),
            onClick = { onOpenPicker(PickerKind.People, PickerMode.Exclude) },
        )
        MatchCountLine(
            state = matchCount,
            memories = photos.memories,
            onRetry = onRetryCount,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/**
 * Memories setting (SRC-13): its title, and under it a full-width segmented Off, Mix in,
 * Memories first (equal segments, labels on one line).
 *
 * @param mode current mode.
 * @param onChange receives the chosen mode.
 * @param modifier modifier for the root.
 */
@Composable
fun MemoriesSetting(mode: MemoriesMode, onChange: (MemoriesMode) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(
        MemoriesMode.Off to R.string.pickers_memories_off,
        MemoriesMode.MixIn to R.string.pickers_memories_mix_in,
        MemoriesMode.First to R.string.pickers_memories_first,
    )
    Column(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.pickers_memories),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = mode == value,
                    onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    SegmentLabel(stringResource(label))
                }
            }
        }
    }
}

/**
 * The label of one segment of a segmented choice: one line, tagged
 * [PickerTags.SEGMENT_LABEL] so layout tests can check it is not wrapped or clipped. Also
 * used by F09's segmented rows.
 *
 * @param text the label.
 */
@Composable
fun SegmentLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        modifier = Modifier.testTag(PickerTags.SEGMENT_LABEL),
    )
}

/**
 * Live match line (SRC-12): "About 12 345 photos match", greyed while a new count runs;
 * amber warning on 0; "Couldn't count photos" with a retry icon on failure. Memories are not
 * counted; a note says so for Mix in and Memories first.
 *
 * @param state count state from [MatchCounter].
 * @param memories memories mode of the draft, for the note.
 * @param onRetry retry icon.
 * @param modifier modifier for the root.
 */
@Composable
fun MatchCountLine(
    state: MatchCountState,
    memories: MemoriesMode,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = state.count
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(PickerTags.MATCH_LINE),
    ) {
        when {
            state.failed -> {
                Text(
                    stringResource(R.string.pickers_count_failed),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                IconButton(onClick = onRetry, modifier = Modifier.testTag(PickerTags.MATCH_RETRY)) {
                    Icon(
                        painterResource(R.drawable.pickers_refresh),
                        contentDescription = stringResource(R.string.pickers_count_retry),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            count == null -> Text(
                stringResource(R.string.pickers_count_loading),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                val text = if (count == 0) {
                    stringResource(R.string.pickers_count_none)
                } else {
                    val main = pluralStringResource(R.plurals.pickers_count_about, count, formatCount(count))
                    when (memories) {
                        MemoriesMode.Off -> main
                        MemoriesMode.MixIn -> "$main, ${stringResource(R.string.pickers_count_plus_memories)}"
                        MemoriesMode.First -> "$main, ${stringResource(R.string.pickers_count_memories_first)}"
                    }
                }
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (count == 0) PFrameColors.Amber else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.alpha(if (state.loading) LOADING_ALPHA else 1f),
                )
            }
        }
    }
}

/**
 * A settings row with a switch, used by the sources panel; F09 may reuse it for its other
 * switches to keep rows alike.
 *
 * @param title row text.
 * @param checked switch state.
 * @param onCheckedChange receives the new state.
 * @param modifier modifier for the row.
 * @param hint grey second line, if any.
 * @param enabled false greys the row and ignores taps.
 */
@Composable
fun SourceSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .alpha(if (enabled) 1f else DISABLED_ROW_ALPHA),
    ) {
        RowTexts(title, hint, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * A settings row that opens another screen (chevron at the end).
 *
 * @param title row text.
 * @param onClick opens the screen.
 * @param modifier modifier for the row.
 * @param hint grey second line, if any.
 * @param enabled false greys the row and ignores taps.
 */
@Composable
fun SourceLinkRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else DISABLED_ROW_ALPHA),
    ) {
        RowTexts(title, hint, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Icon(
            painterResource(R.drawable.pickers_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun RowTexts(title: String, hint: String?, modifier: Modifier) {
    Column(verticalArrangement = Arrangement.Center, modifier = modifier.padding(vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val DISABLED_ROW_ALPHA = 0.5f
private const val LOADING_ALPHA = 0.4f

@FramePreview
@Composable
private fun SourcesPanelPreview() {
    PFrameTheme {
        SourcesPanel(
            photos = Settings.Photos(useAllPhotos = false, albumIds = setOf("album-1", "album-2"), excludedPersonIds = setOf("p")),
            onChange = {},
            onOpenPicker = { _, _ -> },
            matchCount = MatchCountState(count = 12345),
            onRetryCount = {},
            modifier = Modifier.padding(32.dp),
        )
    }
}
