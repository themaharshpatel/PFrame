package dev.maharshpatel.pframe.settings

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.core.contracts.DispatcherProvider
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.log.Log
import dev.maharshpatel.pframe.core.ui.AllScreensPreview
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Log viewer state (NFR-12): the last [LINES] lines of the rolling log, already redacted
 * by the logger, oldest first.
 *
 * @param readLines reads the last n lines (blocking file I/O; called on the IO dispatcher).
 */
class LogViewerViewModel(
    private val readLines: (Int) -> List<String>,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val state = MutableStateFlow<List<String>?>(null)

    /** The lines, or null while loading. */
    val lines: StateFlow<List<String>?> = state.asStateFlow()

    init {
        reload()
    }

    /** Reads the log again. */
    fun reload() {
        viewModelScope.launch {
            state.value = withContext(dispatchers.io) { readLines(LINES) }
        }
    }

    /** Companion with the line count. */
    companion object {
        /** Lines shown. */
        const val LINES = 500

        /** The `adb pull` command for the log folder [dir], or the default folder (F00 section 7). */
        @SuppressLint("SdCardPath")
        fun pullCommand(dir: File?): String =
            "adb pull ${dir?.path ?: "/sdcard/Android/data/dev.maharshpatel.pframe/files/logs"}"
    }
}

/**
 * Route `settings/logs` (F09 section 5, NFR-12): the last 500 lines of the rolling log,
 * newest at the bottom, monospace 14 sp, with "Copy path" showing the `adb pull` command.
 * "Share" is shown disabled (the frame has no share targets).
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 */
@Composable
fun LogViewerScreen(container: AppContainer, navigator: Navigator) {
    val vm: LogViewerViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                LogViewerViewModel({ n -> Log.file?.lastLines(n).orEmpty() }, container.dispatchers)
            }
        },
    )
    val lines by vm.lines.collectAsStateWithLifecycle()
    LogViewerContent(lines, LogViewerViewModel.pullCommand(Log.logDirectory), navigator::back, vm::reload)
}

/** The log viewer layout, for tests and previews. */
@Composable
internal fun LogViewerContent(lines: List<String>?, pullCommand: String, onBack: () -> Unit, onReload: () -> Unit) {
    var showPath by remember { mutableStateOf(false) }
    val clipboard = LocalClipboard.current
    val listState = rememberLazyListState()
    LaunchedEffect(lines?.size) {
        val size = lines?.size ?: 0
        if (size > 0) listState.scrollToItem(size - 1)
    }
    val compact = LocalWindowSize.current.isCompact
    val buttons: @Composable () -> Unit = {
        OutlinedButton(onClick = onReload) { Text(stringResource(R.string.settings_log_reload)) }
        OutlinedButton(onClick = {
            showPath = true
            runCatching {
                clipboard.nativeClipboard.setPrimaryClip(android.content.ClipData.newPlainText("adb", pullCommand))
            }
        }) { Text(stringResource(R.string.settings_log_copy_path)) }
        OutlinedButton(onClick = {}, enabled = false) { Text(stringResource(R.string.settings_log_share)) }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(horizontal = if (compact) 16.dp else 32.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 56.dp)) {
                Text(stringResource(R.string.settings_back), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                stringResource(R.string.settings_log_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!compact) buttons()
        }
        if (compact) {
            // Phones: the buttons go on their own line, wrapping if needed.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
        }
        if (showPath) {
            SelectionContainer {
                Text(
                    stringResource(R.string.settings_log_path, pullCommand),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        when {
            lines == null -> Hint(stringResource(R.string.settings_log_loading))
            lines.isEmpty() -> Hint(stringResource(R.string.settings_log_empty))
            else -> SelectionContainer(Modifier.weight(1f)) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize().testTag(SettingsTags.LOG_LIST)) {
                    itemsIndexed(lines) { _, line ->
                        Text(
                            line,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@AllScreensPreview
@Composable
private fun LogViewerPreview() {
    PFrameTheme {
        LogViewerContent(
            lines = listOf("2026-12-20 09:00:00 I Settings: Settings applied", "2026-12-20 09:00:05 I Pool: 1234 photos"),
            pullCommand = LogViewerViewModel.pullCommand(null),
            onBack = {},
            onReload = {},
        )
    }
}
