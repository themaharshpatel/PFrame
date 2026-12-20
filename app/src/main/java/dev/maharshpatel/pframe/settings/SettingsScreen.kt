package dev.maharshpatel.pframe.settings

import android.Manifest
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.WeatherNow
import dev.maharshpatel.pframe.pickers.SourcesPanel
import java.time.ZonedDateTime

/**
 * Route `settings` (F09): groups on the left, the selected group's settings on the right.
 * Back or Close applies the draft (after Test connection if the Server group changed) and
 * returns to the slideshow.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 */
@Composable
fun SettingsScreen(container: AppContainer, navigator: Navigator) {
    val appContext = LocalContext.current.applicationContext
    val platform = remember(container) { AndroidSettingsPlatform(appContext, container.rootShell, container.homeRole) }
    val vm: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                SettingsViewModel(
                    settingsRepository = container.settingsRepository,
                    immich = container.immichRepository,
                    photoPool = { container.photoPool },
                    imageService = container.imageService,
                    rootShell = container.rootShell,
                    homeRole = container.homeRole,
                    watchdog = container.watchdog,
                    platform = platform,
                    applyScope = container.appScope,
                    dispatchers = container.dispatchers,
                )
            }
        },
    )
    val now by remember(container) { container.appClock.ticks }.collectAsStateWithLifecycle(container.appClock.now())
    val weather by container.weatherRepository.now.collectAsStateWithLifecycle()
    LaunchedEffect(vm, navigator) {
        vm.navigation.collect { event ->
            when (event) {
                SettingsEvent.Leave -> navigator.back()
                SettingsEvent.ToSetup -> navigator.toSetup()
            }
        }
    }
    val activity = LocalActivity.current
    SettingsContent(
        vm = vm,
        platform = platform,
        now = now,
        weather = weather,
        onOpenLocation = navigator::toLocation,
        onViewLog = navigator::toLogs,
        onFinish = { activity?.finishAndRemoveTask() },
        sourcesPanel = { photos, onChange -> SourcesPanel(container, navigator, photos, onChange) },
    )
}

/**
 * The settings layout without the container, for tests and previews.
 *
 * @param sourcesPanel the Photos group's sources panel (F10).
 */
@Composable
internal fun SettingsContent(
    vm: SettingsViewModel,
    platform: SettingsPlatform,
    now: ZonedDateTime,
    weather: WeatherNow?,
    onOpenLocation: () -> Unit,
    onViewLog: () -> Unit,
    onFinish: () -> Unit,
    sourcesPanel: @Composable (Settings.Photos, (Settings.Photos) -> Unit) -> Unit,
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    BackHandler { vm.leave() }
    LifecycleResumeEffect(vm) {
        vm.onResume()
        onPauseOrDispose { }
    }
    StoragePrompt(state.storagePrompt != null, vm::onStoragePermissionResult)
    BrightnessPreview(state.draft.display.brightness.takeIf { state.group == SettingsGroup.Schedule })
    val deviceId = remember(platform) { platform.deviceId() }
    val ctx = GroupContext(
        state = state,
        vm = vm,
        now = now,
        weather = weather,
        appVersion = platform.appVersion,
        deviceId = deviceId,
        isDebug = platform.isDebug,
        settingsFilePath = remember(platform) { platform.settingsFile().path },
        onOpenLocation = onOpenLocation,
        onViewLog = onViewLog,
        onExit = { vm.exit(onFinish) },
        sourcesPanel = sourcesPanel,
    )
    // No Surface here, so set the content colour: a Text without a colour would otherwise be
    // black on the black background.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 32.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Text(
                    stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = vm::leave,
                    modifier = Modifier.size(width = 120.dp, height = 56.dp).testTag(SettingsTags.CLOSE),
                ) { Text(stringResource(R.string.settings_close), style = MaterialTheme.typography.titleSmall) }
            }
            Row(Modifier.fillMaxSize()) {
                GroupList(state.group, vm::selectGroup)
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .imePadding()
                        .verticalScroll(rememberScrollState(), key = state.group)
                        .padding(horizontal = 32.dp, vertical = 8.dp),
                ) {
                    Text(
                        stringResource(state.group.title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    GroupPane(state.group, ctx)
                }
            }
        }
    }
    Dialogs(state, vm)
}

/** `verticalScroll` that starts at the top again when [key] changes. */
@Composable
private fun Modifier.verticalScroll(state: androidx.compose.foundation.ScrollState, key: Any): Modifier {
    LaunchedEffect(key) { state.scrollTo(0) }
    return verticalScroll(state)
}

@Composable
private fun GroupList(selected: SettingsGroup, onSelect: (SettingsGroup) -> Unit) {
    Column(
        Modifier
            .width(280.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 8.dp),
    ) {
        SettingsGroup.entries.forEach { group ->
            val isSelected = group == selected
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .background(if (isSelected) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface)
                    .selectable(selected = isSelected, role = Role.Tab) { onSelect(group) }
                    .testTag(SettingsTags.group(group))
                    .padding(horizontal = 24.dp),
            ) {
                Text(
                    stringResource(group.title),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun Dialogs(state: SettingsUiState, vm: SettingsViewModel) {
    when (val leave = state.leave) {
        LeaveState.None -> Unit
        LeaveState.Testing -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(stringResource(R.string.settings_leave_testing)) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(32.dp))
                    Gap(16)
                    Text(stringResource(R.string.settings_leave_testing_text), style = MaterialTheme.typography.bodyLarge)
                }
            },
            modifier = Modifier.testTag(SettingsTags.LEAVE_DIALOG),
        )
        is LeaveState.Failed -> AlertDialog(
            onDismissRequest = vm::fixServer,
            title = { Text(stringResource(R.string.settings_leave_failed)) },
            text = { TestLines(leave.test) },
            confirmButton = {
                TextButton(onClick = vm::fixServer, modifier = Modifier.testTag(SettingsTags.LEAVE_FIX)) {
                    Text(stringResource(R.string.settings_leave_fix))
                }
            },
            dismissButton = {
                TextButton(onClick = vm::discardServerChanges, modifier = Modifier.testTag(SettingsTags.LEAVE_DISCARD)) {
                    Text(stringResource(R.string.settings_leave_discard))
                }
            },
            modifier = Modifier.testTag(SettingsTags.LEAVE_DIALOG),
        )
    }
    if (state.exportDialog) {
        var includeSecrets by rememberSaveable { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { vm.showExportDialog(false) },
            title = { Text(stringResource(R.string.settings_export)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.settings_export_secrets), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Switch(checked = includeSecrets, onCheckedChange = { includeSecrets = it })
                    }
                    Hint(stringResource(if (includeSecrets) R.string.settings_export_secrets_warning else R.string.settings_export_no_secrets))
                }
            },
            confirmButton = { TextButton(onClick = { vm.export(includeSecrets) }) { Text(stringResource(R.string.settings_export_button)) } },
            dismissButton = { TextButton(onClick = { vm.showExportDialog(false) }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
    state.pendingImport?.let { imported ->
        AlertDialog(
            onDismissRequest = vm::cancelImport,
            title = { Text(stringResource(R.string.settings_import_confirm)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.settings_import_text), style = MaterialTheme.typography.bodyLarge)
                    Hint(stringResource(R.string.settings_import_server, imported.server.url.ifEmpty { "–" }))
                    Hint(
                        stringResource(
                            if (imported.server.apiKey.isEmpty()) R.string.settings_import_no_secrets else R.string.settings_import_with_secrets,
                        ),
                    )
                }
            },
            confirmButton = { TextButton(onClick = vm::confirmImport) { Text(stringResource(R.string.settings_import_button)) } },
            dismissButton = { TextButton(onClick = vm::cancelImport) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
}

/** Shows Android's storage permission prompt while [pending] (F01: `MissingPermission("storage")`). */
@Composable
private fun StoragePrompt(pending: Boolean, onResult: (Boolean) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        onResult(result.isNotEmpty() && result.values.all { it })
    }
    LaunchedEffect(pending) {
        if (pending) {
            launcher.launch(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE))
        }
    }
}

/**
 * While the Schedule group shows a manual brightness, the settings window uses that level, so
 * the owner sees the slider's effect at once; otherwise settings use the system brightness.
 */
@Composable
private fun BrightnessPreview(brightness: Brightness?) {
    val activity = LocalActivity.current ?: return
    val level = (brightness as? Brightness.Manual)?.level ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    DisposableEffect(activity, level) {
        val window = activity.window
        window?.attributes = window.attributes.apply { screenBrightness = level }
        onDispose {
            window?.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }
}
