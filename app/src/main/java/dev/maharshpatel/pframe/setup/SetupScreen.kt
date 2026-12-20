package dev.maharshpatel.pframe.setup

import android.Manifest
import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.model.ServerInfo
import dev.maharshpatel.pframe.core.model.SemVer
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.store.SettingsDocuments
import dev.maharshpatel.pframe.core.store.SettingsFiles
import dev.maharshpatel.pframe.core.store.StoreModule
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import dev.maharshpatel.pframe.core.ui.AllScreensPreview
import dev.maharshpatel.pframe.core.ui.PFrameColors
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.pickers.SourcesPanel
import dev.maharshpatel.pframe.weather.LocationPicker

/** Key permissions listed on the welcome step (F02 section 2). */
private val NEEDED_PERMISSIONS = listOf("user.read", "album.read", "person.read", "asset.read", "asset.view", "memory.read")

/**
 * Route `setup` (F08): the first-run flow, one step at a time (`setup/welcome` to
 * `setup/location`), with Back and Next at the bottom right and "Step n of 6" at the top.
 * Finishing opens the slideshow and clears the back stack.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 */
@Composable
fun SetupScreen(container: AppContainer, navigator: Navigator) {
    val context = LocalContext.current.applicationContext
    val documents = remember(container) {
        StoreModule.createSettingsDocuments(context, container.settingsRepository, container.dispatchers)
    }
    val viewModel: SetupViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SetupViewModel(
                    settingsRepository = container.settingsRepository,
                    immich = container.immichRepository,
                    photoPool = { container.photoPool },
                    draftStore = DataStoreSetupDraftStore.of(context),
                    handle = createSavedStateHandle(),
                    appScope = container.appScope,
                    importFile = SettingsFiles::defaultFile,
                    documents = documents,
                )
            }
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) navigator.toSlideshow() }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        viewModel.onStoragePermissionResult(result.values.isNotEmpty() && result.values.all { it })
    }
    LaunchedEffect(state.askStoragePermission) {
        if (state.askStoragePermission) {
            permissionLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onDocumentPicked(uri?.toString())
    }
    LaunchedEffect(state.pickDocument) {
        if (state.pickDocument) {
            viewModel.onDocumentPickerOpened()
            // The picker is outside PFrame: tell F11's watchdog first.
            container.watchdog.exitOnPurpose()
            try {
                openDocument.launch(SettingsDocuments.OPEN_MIME_TYPES)
            } catch (_: ActivityNotFoundException) {
                viewModel.onDocumentPicked(null)
            }
        }
    }
    SetupContent(
        state = state,
        viewModel = viewModel,
        usePicker = documents.usePicker,
        photosPanel = { SourcesPanel(container, navigator, state.photos, viewModel::onPhotosChange) },
        locationPicker = { modifier -> LocationPicker(container, modifier, viewModel::onPlaceSaved) },
    )
}

/**
 * Setup's layout without the container, for tests and previews: the step frame, the current
 * step and the import dialog. [photosPanel] and [locationPicker] are F10's and F07's parts.
 */
@Composable
internal fun SetupContent(
    state: SetupUiState,
    viewModel: SetupViewModel,
    usePicker: Boolean,
    photosPanel: @Composable () -> Unit,
    locationPicker: @Composable (Modifier) -> Unit,
) {
    BackHandler(enabled = state.step.previous != null) { viewModel.back() }

    SetupFrame(
        state = state,
        onBack = viewModel::back,
        onNext = viewModel::next,
        onCancel = viewModel::cancel,
        onSkipLocation = viewModel::finish,
    ) {
        when (state.step) {
            SetupStep.Welcome -> WelcomeStep(state, usePicker, viewModel::importSettings)
            SetupStep.Server -> ServerStep(state, viewModel::onUrlChange, viewModel::next)
            SetupStep.Headers -> HeadersStep(state, viewModel)
            SetupStep.Key -> KeyStep(state, viewModel::onApiKeyChange, viewModel::testConnection)
            SetupStep.Photos -> ScrollingStep {
                StepText(stringResource(R.string.setup_photos_intro))
                photosPanel()
            }
            SetupStep.Location -> Column(Modifier.fillMaxSize()) {
                StepText(stringResource(R.string.setup_location_intro))
                state.placeName?.let { StepText(stringResource(R.string.setup_location_saved, it)) }
                locationPicker(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }

    state.pendingImport?.let { imported ->
        ImportDialog(imported, onConfirm = viewModel::confirmImport, onDismiss = viewModel::dismissImport)
    }
}

/**
 * The frame around every step: step indicator and title on top, [content] in the middle,
 * buttons at the bottom right. Pads for the on-screen keyboard.
 */
@Composable
private fun SetupFrame(
    state: SetupUiState,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onCancel: () -> Unit,
    onSkipLocation: () -> Unit,
    content: @Composable () -> Unit,
) {
    val compact = LocalWindowSize.current.isCompact
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = if (compact) 16.dp else 32.dp, vertical = 16.dp),
    ) {
        Text(
            stringResource(R.string.setup_step_of, state.step.number, SetupStep.COUNT),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(state.step.title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(16.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!state.loading) content()
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.step == SetupStep.Welcome && state.reconfigure) {
                TextButton(onClick = onCancel, modifier = Modifier.height(56.dp)) { Text(stringResource(R.string.setup_cancel)) }
            }
            if (state.step == SetupStep.Location) {
                TextButton(onClick = onSkipLocation, enabled = !state.finishing, modifier = Modifier.height(56.dp)) {
                    Text(stringResource(R.string.setup_location_skip))
                }
            }
            Spacer(Modifier.weight(1f))
            if (state.step.previous != null) {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.height(56.dp).widthIn(min = if (compact) 96.dp else 120.dp).testTag(SetupTags.BACK),
                ) { Text(stringResource(R.string.setup_back)) }
            }
            Button(
                onClick = onNext,
                enabled = state.canGoNext,
                modifier = Modifier.height(56.dp).widthIn(min = if (compact) 96.dp else 120.dp).testTag(SetupTags.NEXT),
            ) {
                Text(stringResource(nextLabel(state)))
            }
        }
    }
}

private fun nextLabel(state: SetupUiState): Int = when {
    state.step == SetupStep.Location -> R.string.setup_finish
    state.step == SetupStep.Headers && state.headers.isEmpty() -> R.string.setup_skip
    else -> R.string.setup_next
}

/**
 * [content] side by side (Medium and Expanded, as on the frame), or stacked in one column
 * below Medium width (phones).
 */
@Composable
private fun AdaptiveRow(content: @Composable AdaptiveScope.() -> Unit) {
    if (LocalWindowSize.current.isCompact) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { AdaptiveScope(null).content() }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            AdaptiveScope(this).content()
        }
    }
}

/** Scope of [AdaptiveRow]; [weight] works only in the row form. */
private class AdaptiveScope(private val row: RowScope?) {
    fun Modifier.weight(weight: Float): Modifier = row?.run { this@weight.weight(weight) } ?: this
}

@Composable
private fun ScrollingStep(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun StepText(text: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = color)
}

// ---- Step 1 ----

@Composable
private fun WelcomeStep(state: SetupUiState, usePicker: Boolean, onImport: () -> Unit) {
    ScrollingStep {
        StepText(stringResource(R.string.setup_welcome_intro))
        StepText("• " + stringResource(R.string.setup_welcome_need_url))
        StepText("• " + stringResource(R.string.setup_welcome_need_key))
        Text(
            NEEDED_PERMISSIONS.joinToString("   "),
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 24.dp),
        )
        Text(
            stringResource(R.string.setup_welcome_need_key_extra),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp),
        )
        StepText("• " + stringResource(R.string.setup_welcome_need_headers))
        Spacer(Modifier.height(8.dp))
        val hint = stringResource(if (usePicker) R.string.setup_import_hint_picker else R.string.setup_import_hint, SettingsFiles.FILE_NAME)
        AdaptiveRow {
            OutlinedButton(onClick = onImport, modifier = Modifier.heightIn(min = 56.dp).testTag(SetupTags.IMPORT)) {
                Text(stringResource(R.string.setup_import))
            }
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.message?.let { StepText(it.resolve(), MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun ImportDialog(imported: Settings, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val server = imported.server
    val hasSecrets = server.apiKey.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setup_import_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.setup_import_confirm_server, server.url.ifEmpty { "–" }))
                Text(stringResource(R.string.setup_import_confirm_headers, server.headers.size))
                Text(stringResource(if (hasSecrets) R.string.setup_import_confirm_key_yes else R.string.setup_import_confirm_key_no))
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.setup_import_apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.setup_cancel)) }
        },
    )
}

// ---- Step 2 ----

@Composable
private fun ServerStep(state: SetupUiState, onUrlChange: (String) -> Unit, onNext: () -> Unit) {
    ScrollingStep {
        val check = state.urlCheck
        OutlinedTextField(
            value = state.url,
            onValueChange = onUrlChange,
            label = { Text(stringResource(R.string.setup_server_label)) },
            placeholder = { Text(stringResource(R.string.setup_server_placeholder)) },
            singleLine = true,
            isError = check is UrlCheck.Invalid,
            supportingText = when (check) {
                is UrlCheck.Valid -> { { Text(stringResource(R.string.setup_server_preview, check.apiUrl)) } }
                is UrlCheck.Invalid -> { { Text(check.error.resolve()) } }
                UrlCheck.Empty -> null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onDone = { onNext() }),
            modifier = Modifier.fillMaxWidth().testTag(SetupTags.URL),
        )
    }
}

// ---- Step 3 ----

@Composable
private fun HeadersStep(state: SetupUiState, viewModel: SetupViewModel) {
    ScrollingStep {
        StepText(stringResource(R.string.setup_headers_intro), MaterialTheme.colorScheme.onSurfaceVariant)
        HeaderEditor(
            rows = state.headers,
            onNameChange = viewModel::onHeaderName,
            onValueChange = viewModel::onHeaderValue,
            onDelete = viewModel::removeHeader,
            onAdd = viewModel::addHeader,
            onDone = viewModel::next,
        )
    }
}

// ---- Step 4 ----

@Composable
private fun KeyStep(state: SetupUiState, onKeyChange: (String) -> Unit, onTest: () -> Unit) {
    var showKey by rememberSaveable { mutableStateOf(false) }
    val compact = LocalWindowSize.current.isCompact
    ScrollingStep {
        AdaptiveRow {
            OutlinedTextField(
                value = state.apiKey,
                onValueChange = onKeyChange,
                label = { Text(stringResource(R.string.setup_key_label)) },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = { ShowToggle(showKey) { showKey = !showKey } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onDone = { onTest() }),
                modifier = (if (compact) Modifier.fillMaxWidth() else Modifier.weight(1f)).testTag(SetupTags.API_KEY),
            )
            Button(
                onClick = onTest,
                enabled = state.canTest,
                modifier = Modifier.height(56.dp).testTag(SetupTags.TEST),
            ) {
                Text(
                    stringResource(if (state.test is TestState.Running) R.string.setup_key_testing else R.string.setup_key_test),
                )
            }
        }
        val lines = checklist(state.test)
        if (lines.isEmpty()) {
            StepText(stringResource(R.string.setup_key_test_hint), MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            lines.forEach { CheckRow(it) }
        }
        if (state.test is TestState.Passed) {
            StepText(stringResource(R.string.setup_check_passed), MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CheckRow(line: CheckLine) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            when (line.status) {
                CheckStatus.Pending -> Unit
                CheckStatus.Running -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                CheckStatus.Passed -> Icon(painterResource(R.drawable.setup_check), null, tint = MaterialTheme.colorScheme.primary)
                CheckStatus.Failed -> Icon(painterResource(R.drawable.setup_close), null, tint = MaterialTheme.colorScheme.error)
                CheckStatus.Warning -> Icon(painterResource(R.drawable.setup_warning), null, tint = PFrameColors.Amber)
            }
        }
        Column {
            Text(stringResource(line.check.label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            line.detail?.let {
                Text(
                    it.resolve(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = when (line.status) {
                        CheckStatus.Failed -> MaterialTheme.colorScheme.error
                        CheckStatus.Warning -> PFrameColors.Amber
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@AllScreensPreview
@Composable
private fun KeyStepPreview() {
    val state = SetupUiState(
        loading = false,
        step = SetupStep.Key,
        url = "photos.example.com",
        apiKey = "test-key",
        test = TestState.Passed(ServerInfo(SemVer(3, 4, 2), "Owner", "owner@example.com", listOf("asset.statistics"))),
    )
    PFrameTheme {
        SetupFrame(state = state, onBack = {}, onNext = {}, onCancel = {}, onSkipLocation = {}) {
            KeyStep(state, {}, {})
        }
    }
}
