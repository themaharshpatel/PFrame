package dev.maharshpatel.pframe.weather

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.PlaceMatch
import dev.maharshpatel.pframe.core.ui.AllScreensPreview
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import dev.maharshpatel.pframe.core.ui.PFrameTheme

/**
 * Route `settings/location` (F07 section 3): a title row with Back, then [LocationPicker].
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 */
@Composable
fun LocationScreen(container: AppContainer, navigator: Navigator) {
    val compact = LocalWindowSize.current.isCompact
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = if (compact) 16.dp else 32.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onClick = navigator::back)
            Spacer(Modifier.size(16.dp))
            Text(
                stringResource(R.string.weather_location_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(16.dp))
        LocationPicker(container, Modifier.fillMaxSize())
    }
}

/**
 * The location picker without a title row; setup (F08) embeds it in its location step and
 * this screen shows it under its title. Saves the chosen place to settings at once.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param modifier modifier for the root.
 * @param onPlaceSaved called after the owner picks a result or saves coordinates.
 */
@Composable
fun LocationPicker(
    container: AppContainer,
    modifier: Modifier = Modifier,
    onPlaceSaved: (Place) -> Unit = {},
) {
    val viewModel: LocationViewModel = viewModel(
        factory = viewModelFactory {
            initializer { LocationViewModel(container.weatherRepository, container.settingsRepository) }
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    val latestOnSaved by rememberUpdatedState(onPlaceSaved)
    LaunchedEffect(viewModel) {
        viewModel.saved.collect { latestOnSaved(it) }
    }
    LocationContent(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onResultSelected = viewModel::onResultSelected,
        onToggleCoordinates = viewModel::onToggleCoordinates,
        onLatitudeChange = viewModel::onLatitudeChange,
        onLongitudeChange = viewModel::onLongitudeChange,
        onSaveCoordinates = viewModel::onSaveCoordinates,
        modifier = modifier,
    )
}

/**
 * Stateless content of the location picker: current place and coordinates on the left, search
 * and results on the right (landscape frame). Below Medium width (phones) one scrolling
 * column: current place, the search field above its results, then coordinates.
 */
@Composable
fun LocationContent(
    state: LocationUiState,
    onQueryChange: (String) -> Unit,
    onResultSelected: (PlaceMatch) -> Unit,
    onToggleCoordinates: () -> Unit,
    onLatitudeChange: (String) -> Unit,
    onLongitudeChange: (String) -> Unit,
    onSaveCoordinates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (LocalWindowSize.current.isCompact) {
        LazyColumn(modifier = modifier.testTag("weather:column"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item(key = "place") { CurrentPlaceCard(state.place) }
            item(key = "search") { SearchField(state.query, onQueryChange) }
            item(key = "status") { SearchStatus(state) }
            items(state.results, key = { it.id }) { match ->
                ResultRow(match, onClick = { onResultSelected(match) })
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
            }
            item(key = "coordinates") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CoordinatesSection(state, onToggleCoordinates, onLatitudeChange, onLongitudeChange, onSaveCoordinates)
                }
            }
        }
        return
    }
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CurrentPlaceCard(state.place)
            CoordinatesSection(state, onToggleCoordinates, onLatitudeChange, onLongitudeChange, onSaveCoordinates)
        }
        Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchField(state.query, onQueryChange)
            SearchStatus(state)
            LazyColumn(Modifier.fillMaxWidth()) {
                items(state.results, key = { it.id }) { match ->
                    ResultRow(match, onClick = { onResultSelected(match) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
        }
    }
}

/** "Enter coordinates" toggle and, when open, the two fields and Save. */
@Composable
private fun CoordinatesSection(
    state: LocationUiState,
    onToggleCoordinates: () -> Unit,
    onLatitudeChange: (String) -> Unit,
    onLongitudeChange: (String) -> Unit,
    onSaveCoordinates: () -> Unit,
) {
    TextButton(onClick = onToggleCoordinates) {
        Text(
            stringResource(if (state.coordinatesOpen) R.string.weather_hide_coordinates else R.string.weather_enter_coordinates),
            style = MaterialTheme.typography.labelLarge,
        )
    }
    if (state.coordinatesOpen) {
        CoordinateField(state.latitude, onLatitudeChange, R.string.weather_latitude, "weather:latitude")
        CoordinateField(state.longitude, onLongitudeChange, R.string.weather_longitude, "weather:longitude")
        state.coordinatesMessage?.let { InlineMessage(it) }
        Button(onClick = onSaveCoordinates) {
            Text(stringResource(R.string.weather_save_coordinates), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** The place search field. */
@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        label = { Text(stringResource(R.string.weather_search_label)) },
        supportingText = { Text(stringResource(R.string.weather_search_hint), style = MaterialTheme.typography.bodySmall) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("weather:search"),
    )
}

/** "Searching…" and the search message, under the field. */
@Composable
private fun SearchStatus(state: LocationUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.searching) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                Spacer(Modifier.size(12.dp))
                Text(stringResource(R.string.weather_searching), style = MaterialTheme.typography.bodyMedium)
            }
        }
        state.searchMessage?.let { InlineMessage(it) }
    }
}

@Composable
private fun CurrentPlaceCard(place: Place?) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.weather_current_place),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (place == null) {
                Text(stringResource(R.string.weather_no_place), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(place.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.testTag("weather:place"))
                regionLine(place.admin1, place.country)?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    stringResource(
                        R.string.weather_coordinates,
                        LocationViewModel.formatCoordinate(place.lat),
                        LocationViewModel.formatCoordinate(place.lon),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ResultRow(match: PlaceMatch, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 8.dp)
            .testTag("weather:result:${match.id}"),
    ) {
        Text(match.name, style = MaterialTheme.typography.bodyLarge)
        regionLine(match.admin1, match.country)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CoordinateField(value: String, onChange: (String) -> Unit, label: Int, tag: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        // Text keyboard: number pads often lack the minus sign.
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag),
    )
}

@Composable
private fun InlineMessage(message: LocationMessage) {
    val text = when (message) {
        LocationMessage.NoMatches -> stringResource(R.string.weather_no_matches)
        LocationMessage.Offline -> stringResource(R.string.weather_offline)
        LocationMessage.Tls -> stringResource(R.string.weather_tls)
        is LocationMessage.Service -> message.detail?.let { stringResource(R.string.weather_service_error_detail, it) }
            ?: stringResource(R.string.weather_service_error)
        LocationMessage.InvalidLatitude -> stringResource(R.string.weather_invalid_latitude)
        LocationMessage.InvalidLongitude -> stringResource(R.string.weather_invalid_longitude)
    }
    val color = if (message == LocationMessage.NoMatches) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.testTag("weather:message"))
}

/** Back button. */
@Composable
private fun BackButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(stringResource(R.string.weather_back), style = MaterialTheme.typography.labelLarge)
    }
}

/** `admin1, country` without empty parts, or null if both are missing. */
internal fun regionLine(admin1: String?, country: String?): String? =
    listOfNotNull(admin1?.takeIf { it.isNotBlank() }, country?.takeIf { it.isNotBlank() })
        .joinToString(", ")
        .ifEmpty { null }

@AllScreensPreview
@Composable
private fun LocationContentPreview() {
    PFrameTheme {
        LocationContent(
            state = LocationUiState(
                query = "Par",
                results = listOf(
                    PlaceMatch(2988507, "Paris", "Île-de-France Region", "France", 48.85341, 2.3488, "Europe/Paris"),
                    PlaceMatch(4717560, "Paris", "Texas", "United States", 33.66094, -95.55551, "America/Chicago"),
                ),
                place = Place("Lisbon", "Lisbon", "Portugal", 38.71667, -9.13333, "Europe/Lisbon"),
                coordinatesOpen = true,
            ),
            onQueryChange = {},
            onResultSelected = {},
            onToggleCoordinates = {},
            onLatitudeChange = {},
            onLongitudeChange = {},
            onSaveCoordinates = {},
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(32.dp),
        )
    }
}
