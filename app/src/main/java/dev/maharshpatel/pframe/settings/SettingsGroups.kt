package dev.maharshpatel.pframe.settings

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.model.ActiveWindow
import dev.maharshpatel.pframe.core.model.BlurStrength
import dev.maharshpatel.pframe.core.model.Brightness
import dev.maharshpatel.pframe.core.model.Corner
import dev.maharshpatel.pframe.core.model.DateFilter
import dev.maharshpatel.pframe.core.model.FitMode
import dev.maharshpatel.pframe.core.model.FrameMode
import dev.maharshpatel.pframe.core.model.HeaderPair
import dev.maharshpatel.pframe.core.model.InactiveMode
import dev.maharshpatel.pframe.core.model.OverlayStyle
import dev.maharshpatel.pframe.core.model.OverlayTextColor
import dev.maharshpatel.pframe.core.model.PhotoDetail
import dev.maharshpatel.pframe.core.model.PhotoOrder
import dev.maharshpatel.pframe.core.model.Place
import dev.maharshpatel.pframe.core.model.RootStatus
import dev.maharshpatel.pframe.core.model.Settings
import dev.maharshpatel.pframe.core.model.SettingsLimits
import dev.maharshpatel.pframe.core.model.TextSize
import dev.maharshpatel.pframe.core.model.Transition
import dev.maharshpatel.pframe.core.model.Units
import dev.maharshpatel.pframe.core.model.WeatherNow
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import dev.maharshpatel.pframe.overlays.OverlayDetails
import dev.maharshpatel.pframe.overlays.OverlayLayer
import dev.maharshpatel.pframe.overlays.OverlayPhoto
import dev.maharshpatel.pframe.pickers.failureText
import dev.maharshpatel.pframe.setup.CheckStatus
import dev.maharshpatel.pframe.setup.checklist
import dev.maharshpatel.pframe.setup.resolve
import dev.maharshpatel.pframe.setup.TestState as SetupTestState
import dev.maharshpatel.pframe.schedule.ActiveHours
import dev.maharshpatel.pframe.system.SystemStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.roundToInt

/** What the group panes need besides the ViewModel. */
internal class GroupContext(
    val state: SettingsUiState,
    val vm: SettingsViewModel,
    val now: ZonedDateTime,
    val weather: WeatherNow?,
    val appVersion: String,
    val deviceId: String,
    val isDebug: Boolean,
    val settingsFilePath: String,
    val usePicker: Boolean,
    val onOpenLocation: () -> Unit,
    val onViewLog: () -> Unit,
    val onExit: () -> Unit,
    val sourcesPanel: @Composable (Settings.Photos, (Settings.Photos) -> Unit) -> Unit,
)

/** The right pane's content for [group]. */
@Composable
internal fun GroupPane(group: SettingsGroup, ctx: GroupContext) {
    when (group) {
        SettingsGroup.Server -> ServerGroup(ctx)
        SettingsGroup.Photos -> PhotosGroup(ctx)
        SettingsGroup.Slideshow -> SlideshowGroup(ctx)
        SettingsGroup.Overlays -> OverlaysGroup(ctx)
        SettingsGroup.Weather -> WeatherGroup(ctx)
        SettingsGroup.Schedule -> ScheduleGroup(ctx)
        SettingsGroup.System -> SystemGroup(ctx)
        SettingsGroup.About -> AboutGroup(ctx)
    }
}

// ---------------------------------------------------------------- Server

@Composable
private fun ServerGroup(ctx: GroupContext) {
    val vm = ctx.vm
    val server = ctx.state.draft.server
    val urlError = SettingsDraft.urlError(server.url)
    SettingRow("server_url", stringResource(R.string.settings_server_url), below = {
        OutlinedTextField(
            value = server.url,
            onValueChange = { v -> vm.edit { it.copy(server = it.server.copy(url = v)) } },
            singleLine = true,
            isError = urlError != null,
            supportingText = urlError?.let { { Text(validationText(it)) } },
            placeholder = { Text(stringResource(R.string.settings_server_url_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
    })
    SettingRow("api_key", stringResource(R.string.settings_api_key), below = {
        SecretField(
            value = server.apiKey,
            onValueChange = { v -> vm.edit { it.copy(server = it.server.copy(apiKey = v)) } },
            label = stringResource(R.string.settings_api_key),
            error = if (server.apiKey.isBlank()) stringResource(R.string.settings_api_key_empty) else null,
        )
    })
    SettingRow(
        "custom_headers",
        stringResource(R.string.settings_headers),
        hint = stringResource(R.string.settings_headers_hint),
        below = {
            HeaderEditor(server.headers) { headers -> vm.edit { it.copy(server = it.server.copy(headers = headers)) } }
        },
    )
    ButtonRow(
        "test_connection",
        stringResource(R.string.settings_test_connection),
        buttonText = stringResource(R.string.settings_test_connection),
        onClick = vm::testConnection,
        enabled = ctx.state.test != TestState.Running,
        primary = true,
        below = { TestLines(ctx.state.test) },
    )
    ButtonRow(
        "run_setup",
        stringResource(R.string.settings_run_setup),
        buttonText = stringResource(R.string.settings_run_setup_button),
        hint = stringResource(R.string.settings_run_setup_hint),
        onClick = vm::runSetupAgain,
    )
}

/** A masked text field with a show/hide toggle. */
@Composable
internal fun SecretField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, error: String? = null) {
    var shown by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
        trailingIcon = {
            TextButton(onClick = { shown = !shown }) {
                Text(stringResource(if (shown) R.string.settings_hide else R.string.settings_show))
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

/** Custom header rows (CON-2, F08 section 2): name, masked value, delete; "Add header". */
@Composable
private fun HeaderEditor(headers: List<HeaderPair>, onChange: (List<HeaderPair>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        headers.forEachIndexed { i, header ->
            val error = SettingsDraft.headerError(header)
            val nameError = error?.takeIf { header.name.isBlank() || SettingsDraft.headerError(header.copy(value = "x")) != null }
            val valueError = error?.takeIf { it != nameError }
            val name: @Composable (Modifier) -> Unit = { m ->
                OutlinedTextField(
                    value = header.name,
                    onValueChange = { v -> onChange(headers.toMutableList().also { it[i] = header.copy(name = v) }) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_header_name)) },
                    isError = nameError != null,
                    supportingText = nameError?.let { { Text(validationText(it)) } },
                    modifier = m,
                )
            }
            val value: @Composable (Modifier) -> Unit = { m ->
                SecretField(
                    value = header.value,
                    onValueChange = { v -> onChange(headers.toMutableList().also { it[i] = header.copy(value = v) }) },
                    label = stringResource(R.string.settings_header_value),
                    error = valueError?.let { validationText(it) },
                    modifier = m,
                )
            }
            val delete: @Composable (Modifier) -> Unit = { m ->
                TextButton(
                    onClick = { onChange(headers.toMutableList().also { it.removeAt(i) }) },
                    modifier = m.heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.settings_header_delete)) }
            }
            if (LocalWindowSize.current.isCompact) {
                // One column on phones: the fields get the full width.
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    name(Modifier.fillMaxWidth())
                    value(Modifier.fillMaxWidth())
                    delete(Modifier)
                }
            } else {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    name(Modifier.weight(1f))
                    value(Modifier.weight(1f))
                    delete(Modifier.padding(top = 8.dp))
                }
            }
        }
        OutlinedButton(onClick = { onChange(headers + HeaderPair("", "")) }) {
            Text(stringResource(R.string.settings_header_add))
        }
    }
}

/** English text of a local validation failure (F01 rules). */
@Composable
internal fun validationText(failure: dev.maharshpatel.pframe.core.model.Failure): String {
    val detail = (failure as? dev.maharshpatel.pframe.core.model.Failure.BadResponse)?.detail
    return when (detail) {
        null -> failureText(failure)
        SettingsDraft.VALUE_NEEDED -> stringResource(R.string.settings_value_needed)
        else -> detail.replaceFirstChar { it.uppercase() }
    }
}

/**
 * The four Test connection lines (F08 section 3). Built by F08's [checklist] so setup and
 * settings show the same lines, failed step and texts (F13 removed F09's copy).
 */
@Composable
internal fun TestLines(test: TestState) {
    if (test == TestState.Idle) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
        if (test is TestState.Done && test.invalidInput) {
            val f = (test.result as dev.maharshpatel.pframe.core.model.Outcome.Err).failure
            TestLine(LineMark.Failed, stringResource(R.string.settings_test_input), validationText(f))
            return@Column
        }
        for (line in checklist(TestLines.asSetupState(test))) {
            TestLine(TestLines.mark(line.status), stringResource(line.check.label), line.detail?.resolve())
        }
    }
}

/** Maps F09's test state onto F08's checklist. */
internal object TestLines {
    /** F08's [SetupTestState] for a settings [TestState]. */
    fun asSetupState(test: TestState): SetupTestState = when (test) {
        TestState.Idle -> SetupTestState.Idle
        TestState.Running -> SetupTestState.Running
        is TestState.Done -> when (val r = test.result) {
            is dev.maharshpatel.pframe.core.model.Outcome.Ok -> SetupTestState.Passed(r.value)
            is dev.maharshpatel.pframe.core.model.Outcome.Err -> SetupTestState.Failed(r.failure)
        }
    }

    /** Icon of a checklist line. */
    fun mark(status: CheckStatus): LineMark = when (status) {
        CheckStatus.Pending -> LineMark.Pending
        CheckStatus.Running -> LineMark.Running
        CheckStatus.Passed -> LineMark.Ok
        CheckStatus.Warning -> LineMark.Warning
        CheckStatus.Failed -> LineMark.Failed
    }
}

internal enum class LineMark { Pending, Running, Ok, Warning, Failed }

@Composable
private fun TestLine(mark: LineMark, title: String, detail: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            when (mark) {
                LineMark.Running -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                LineMark.Pending -> Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant)
                LineMark.Ok -> Text("✓", color = MaterialTheme.colorScheme.primary)
                LineMark.Warning -> Text("!", color = dev.maharshpatel.pframe.core.ui.PFrameColors.Amber)
                LineMark.Failed -> Text("✗", color = MaterialTheme.colorScheme.error)
            }
        }
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (detail != null) {
                Hint(detail, color = if (mark == LineMark.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ---------------------------------------------------------------- Photos

@Composable
private fun PhotosGroup(ctx: GroupContext) {
    val vm = ctx.vm
    val photos = ctx.state.draft.photos
    SettingRow("sources", stringResource(R.string.settings_sources), below = {
        ctx.sourcesPanel(photos) { p -> vm.edit { it.copy(photos = p) } }
    })
    DateRangeRow(photos.dateFilter) { f -> vm.edit { it.copy(photos = it.photos.copy(dateFilter = f)) } }
    ChoiceRow(
        "min_rating",
        stringResource(R.string.settings_min_rating),
        options = listOf<Pair<Int?, String>>(null to stringResource(R.string.settings_off)) +
            SettingsLimits.MIN_RATING.map { it to stringResource(R.string.settings_stars, it) },
        selected = photos.minRating,
        onSelect = { r -> vm.edit { it.copy(photos = it.photos.copy(minRating = r)) } },
    )
    ChoiceRow(
        "order",
        stringResource(R.string.settings_order),
        options = listOf(
            PhotoOrder.Shuffle to stringResource(R.string.settings_order_shuffle),
            PhotoOrder.NewestFirst to stringResource(R.string.settings_order_newest),
        ),
        selected = photos.order,
        onSelect = { o -> vm.edit { it.copy(photos = it.photos.copy(order = o)) } },
    )
    ChoiceRow(
        "refresh_every",
        stringResource(R.string.settings_refresh_every),
        options = SettingsCatalog.REFRESH_HOURS.map { it to stringResource(R.string.settings_hours, it) },
        selected = photos.refreshHours,
        onSelect = { h -> vm.edit { it.copy(photos = it.photos.copy(refreshHours = h)) } },
    )
    ButtonRow(
        "refresh_now",
        stringResource(R.string.settings_refresh_now),
        buttonText = stringResource(R.string.settings_refresh_now),
        hint = poolLine(ctx.state.pool),
        enabled = ctx.state.pool !is dev.maharshpatel.pframe.core.model.PoolState.Building,
        onClick = vm::refreshPool,
    )
}

@Composable
private fun poolLine(pool: dev.maharshpatel.pframe.core.model.PoolState): String = when (pool) {
    dev.maharshpatel.pframe.core.model.PoolState.Empty -> stringResource(R.string.settings_pool_empty)
    is dev.maharshpatel.pframe.core.model.PoolState.Building ->
        stringResource(R.string.settings_pool_building, (pool.progress * 100).roundToInt())
    is dev.maharshpatel.pframe.core.model.PoolState.Ready -> stringResource(
        R.string.settings_pool_ready,
        SettingsFormat.count(pool.count),
        SettingsFormat.dateTime(pool.builtAt, LocalLocale.current.platformLocale),
    )
    is dev.maharshpatel.pframe.core.model.PoolState.Failed ->
        stringResource(R.string.settings_pool_failed, failureText(pool.failure), SettingsFormat.count(pool.oldCount))
}

private enum class DateKind { Off, LastDays, Between }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateRangeRow(filter: DateFilter, onChange: (DateFilter) -> Unit) {
    val kind = when (filter) {
        DateFilter.None -> DateKind.Off
        is DateFilter.LastDays -> DateKind.LastDays
        is DateFilter.Between -> DateKind.Between
    }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true = from, false = to
    SettingRow("date_range", stringResource(R.string.settings_date_range), below = {
        Segmented(
            options = listOf(
                DateKind.Off to stringResource(R.string.settings_off),
                DateKind.LastDays to stringResource(R.string.settings_date_last),
                DateKind.Between to stringResource(R.string.settings_date_between),
            ),
            selected = kind,
            onSelect = { k ->
                if (k != kind) {
                    onChange(
                        when (k) {
                            DateKind.Off -> DateFilter.None
                            DateKind.LastDays -> DateFilter.LastDays(DEFAULT_LAST_DAYS)
                            DateKind.Between -> DateFilter.Between()
                        },
                    )
                }
            },
        )
        when (filter) {
            DateFilter.None -> Unit
            is DateFilter.LastDays -> {
                var text by remember(filter.days) { mutableStateOf(filter.days.toString()) }
                val valid = text.toIntOrNull()?.takeIf { it >= 1 }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { v ->
                            text = v.filter { it.isDigit() }.take(5)
                            text.toIntOrNull()?.takeIf { it >= 1 }?.let { onChange(DateFilter.LastDays(it)) }
                        },
                        singleLine = true,
                        isError = valid == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        modifier = Modifier.width(160.dp).semantics { contentDescription = "days" },
                    )
                    Gap(12)
                    Text(stringResource(R.string.settings_days), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            is DateFilter.Between -> FlowRow(
                itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                DateEnd(R.string.settings_date_from, filter.from, { picking = true }) { onChange(filter.copy(from = null)) }
                DateEnd(R.string.settings_date_to, filter.to, { picking = false }) { onChange(filter.copy(to = null)) }
            }
        }
    })
    val from = picking
    if (from != null && filter is DateFilter.Between) {
        val initial = if (from) filter.from else filter.to
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial?.let { it.toEpochDay() * MS_PER_DAY })
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    val date = pickerState.selectedDateMillis?.let { LocalDate.ofEpochDay(Math.floorDiv(it, MS_PER_DAY)) }
                    onChange(if (from) filter.copy(from = date) else filter.copy(to = date))
                    picking = null
                }) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(stringResource(R.string.settings_cancel)) } },
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun DateEnd(label: Int, date: LocalDate?, onPick: () -> Unit, onClear: () -> Unit) {
    val text = date?.toString() ?: stringResource(R.string.settings_date_open)
    OutlinedButton(onClick = onPick, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(label, text))
    }
    if (date != null) {
        TextButton(onClick = onClear, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.settings_clear)) }
    }
}

// ---------------------------------------------------------------- Slideshow

@Composable
private fun SlideshowGroup(ctx: GroupContext) {
    val vm = ctx.vm
    val show = ctx.state.draft.slideshow
    val steps = SettingsCatalog.INTERVAL_STEPS
    val index = SettingsCatalog.nearestStep(steps, show.intervalSec)
    SliderRow(
        "interval",
        stringResource(R.string.settings_interval),
        valueText = durationText(steps[index]),
        value = index.toFloat(),
        range = 0f..(steps.size - 1).toFloat(),
        steps = steps.size - 2,
        onChange = { v -> vm.edit { it.copy(slideshow = it.slideshow.copy(intervalSec = steps[v.roundToInt()])) } },
    )
    ChoiceRow(
        "transition",
        stringResource(R.string.settings_transition),
        options = listOf(
            Transition.Crossfade to stringResource(R.string.settings_transition_crossfade),
            Transition.Slide to stringResource(R.string.settings_transition_slide),
            Transition.None to stringResource(R.string.settings_transition_none),
        ),
        selected = show.transition,
        onSelect = { t -> vm.edit { it.copy(slideshow = it.slideshow.copy(transition = t)) } },
    )
    SliderRow(
        "transition_length",
        stringResource(R.string.settings_transition_length),
        valueText = stringResource(R.string.settings_seconds_decimal, show.transitionMs / 1000f),
        value = show.transitionMs / 1000f,
        range = 0.5f..5f,
        steps = 8,
        enabled = show.transition != Transition.None,
        onChange = { v ->
            val ms = ((v * 2).roundToInt() * 500).coerceIn(SettingsLimits.TRANSITION_MS)
            vm.edit { it.copy(slideshow = it.slideshow.copy(transitionMs = ms)) }
        },
    )
    ChoiceRow(
        "fit_mode",
        stringResource(R.string.settings_fit_mode),
        options = listOf(
            FitMode.FitBlur to stringResource(R.string.settings_fit_blur),
            FitMode.FillCrop to stringResource(R.string.settings_fill_crop),
        ),
        selected = show.fitMode,
        onSelect = { f -> vm.edit { it.copy(slideshow = it.slideshow.copy(fitMode = f)) } },
    )
    ChoiceRow(
        "blur_strength",
        stringResource(R.string.settings_blur_strength),
        options = listOf(
            BlurStrength.Light to stringResource(R.string.settings_blur_light),
            BlurStrength.Medium to stringResource(R.string.settings_blur_medium),
            BlurStrength.Strong to stringResource(R.string.settings_blur_strong),
        ),
        selected = show.blurStrength,
        enabled = show.fitMode == FitMode.FitBlur,
        hint = if (show.fitMode == FitMode.FitBlur) null else stringResource(R.string.settings_blur_disabled),
        onSelect = { b -> vm.edit { it.copy(slideshow = it.slideshow.copy(blurStrength = b)) } },
    )
    SwitchRow(
        "split_portraits",
        stringResource(R.string.settings_split_portraits),
        checked = show.splitPortraits,
        onCheckedChange = { on -> vm.edit { it.copy(slideshow = it.slideshow.copy(splitPortraits = on)) } },
    )
}

/** "45 s" or "2 min". */
@Composable
internal fun durationText(seconds: Int): String =
    if (seconds < 60 || seconds % 60 != 0) {
        stringResource(R.string.settings_seconds, seconds)
    } else {
        stringResource(R.string.settings_minutes, seconds / 60)
    }

// ---------------------------------------------------------------- Overlays

@Composable
private fun OverlaysGroup(ctx: GroupContext) {
    val vm = ctx.vm
    val o = ctx.state.draft.overlays
    fun set(transform: (Settings.Overlays) -> Settings.Overlays) = vm.edit { it.copy(overlays = transform(it.overlays)) }
    val clockTitle = stringResource(R.string.settings_clock)
    SettingRow("clock", clockTitle, trailing = {
        Switch(
            checked = o.clock,
            onCheckedChange = { on -> set { it.copy(clock = on) } },
            modifier = Modifier.semantics { contentDescription = clockTitle },
        )
    }, below = {
        Segmented(
            options = listOf(false to stringResource(R.string.settings_12h), true to stringResource(R.string.settings_24h)),
            selected = o.use24h,
            onSelect = { h -> set { it.copy(use24h = h) } },
            enabled = o.clock,
        )
    })
    SettingRow("date_format", stringResource(R.string.settings_date_format), below = {
        val locale = LocalLocale.current.platformLocale
        SettingsCatalog.DATE_PATTERNS.forEach { pattern ->
            val sample = SettingsFormat.datePattern(pattern, ctx.now, locale) ?: pattern
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = o.datePattern == pattern, role = Role.RadioButton) { set { it.copy(datePattern = pattern) } },
            ) {
                RadioButton(selected = o.datePattern == pattern, onClick = null)
                Gap(12)
                // Example first in the normal text colour, then the pattern, small and muted.
                Text(sample, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Gap(16)
                Text(pattern, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    })
    SwitchRow("weather_overlay", stringResource(R.string.settings_weather_overlay), o.weather, { on -> set { it.copy(weather = on) } },
        hint = if (ctx.state.saved.weather.place == null) stringResource(R.string.settings_weather_needs_place) else null)
    SwitchRow("photo_date", stringResource(R.string.settings_photo_date), o.photoDate, { on -> set { it.copy(photoDate = on) } })
    SwitchRow("photo_place", stringResource(R.string.settings_photo_place), o.photoPlace, { on -> set { it.copy(photoPlace = on) } })
    SwitchRow("photo_people", stringResource(R.string.settings_photo_people), o.photoPeople, { on -> set { it.copy(photoPeople = on) } })
    SwitchRow(
        "photo_description",
        stringResource(R.string.settings_photo_description),
        o.photoDescription,
        { on -> set { it.copy(photoDescription = on) } },
    )
    SettingRow("clock_corner", stringResource(R.string.settings_clock_corner), trailing = {
        CornerPicker(o.clockCorner, stringResource(R.string.settings_clock_corner)) { c -> set { it.copy(clockCorner = c) } }
    })
    SettingRow("info_corner", stringResource(R.string.settings_info_corner), trailing = {
        CornerPicker(o.infoCorner, stringResource(R.string.settings_info_corner)) { c -> set { it.copy(infoCorner = c) } }
    })
    ChoiceRow(
        "overlay_style",
        stringResource(R.string.settings_overlay_style),
        options = listOf(
            OverlayStyle.None to stringResource(R.string.settings_style_none),
            OverlayStyle.Solid to stringResource(R.string.settings_style_solid),
            OverlayStyle.Blur to stringResource(R.string.settings_style_blur),
        ),
        selected = o.style,
        onSelect = { s -> set { it.copy(style = s) } },
    )
    ChoiceRow(
        "text_size",
        stringResource(R.string.settings_text_size),
        options = listOf(
            TextSize.Small to stringResource(R.string.settings_size_small),
            TextSize.Medium to stringResource(R.string.settings_size_medium),
            TextSize.Large to stringResource(R.string.settings_size_large),
        ),
        selected = o.textSize,
        onSelect = { s -> set { it.copy(textSize = s) } },
    )
    ChoiceRow(
        "text_color",
        stringResource(R.string.settings_text_color),
        options = listOf(
            OverlayTextColor.White to stringResource(R.string.settings_text_color_white),
            OverlayTextColor.Auto to stringResource(R.string.settings_text_color_auto),
        ),
        selected = o.textColor,
        hint = stringResource(R.string.settings_text_color_hint),
        onSelect = { c -> set { it.copy(textColor = c) } },
    )
    SettingRow("overlay_preview", stringResource(R.string.settings_overlay_preview), below = {
        OverlayPreviewCard(ctx.state.draft, ctx.now, ctx.weather)
    })
}

/** A 2×2 corner picker (OVL-4). */
@Composable
private fun CornerPicker(selected: Corner, title: String, onSelect: (Corner) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(listOf(Corner.TopLeft, Corner.TopRight), listOf(Corner.BottomLeft, Corner.BottomRight)).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { corner ->
                    val isSelected = corner == selected
                    Box(
                        Modifier
                            .size(width = 64.dp, height = 48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(6.dp))
                            .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(corner) }
                            .semantics { contentDescription = "$title ${corner.name}" },
                    )
                }
            }
        }
    }
}

/** Live overlay preview at 30 % of the screen (F09 section 3). */
@Composable
private fun OverlayPreviewCard(draft: Settings, now: ZonedDateTime, weather: WeatherNow?) {
    val sampleWeather = weather ?: WeatherNow(
        temp = if (draft.weather.units == Units.Metric) 18.0 else 64.0,
        high = if (draft.weather.units == Units.Metric) 21.0 else 70.0,
        low = if (draft.weather.units == Units.Metric) 11.0 else 52.0,
        unit = draft.weather.units,
        code = 2,
        isDay = true,
        fetchedAt = now.toInstant(),
    )
    val detail = PhotoDetail(
        id = "preview",
        takenAt = now.toLocalDateTime().minusYears(2),
        city = "Lisbon",
        country = "Portugal",
        description = stringResource(R.string.settings_preview_description),
        people = listOf("Ana", "Rui"),
    )
    Box(
        Modifier
            .size(width = SCREEN_W.dp * PREVIEW_SCALE, height = SCREEN_H.dp * PREVIEW_SCALE)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF35506B), Color(0xFF9C7B54), Color(0xFF2E3B2B)))),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .requiredSize(SCREEN_W.dp, SCREEN_H.dp)
                .graphicsLayer { scaleX = PREVIEW_SCALE; scaleY = PREVIEW_SCALE },
        ) {
            OverlayLayer(
                settings = draft.overlays,
                units = draft.weather.units,
                now = now,
                weather = sampleWeather,
                details = OverlayDetails.Single(OverlayPhoto(detail, yearsAgo = null)),
            )
        }
    }
}

// ---------------------------------------------------------------- Weather

@Composable
private fun WeatherGroup(ctx: GroupContext) {
    val vm = ctx.vm
    val w = ctx.state.draft.weather
    ButtonRow(
        "location",
        stringResource(R.string.settings_location),
        buttonText = stringResource(R.string.settings_change),
        hint = placeText(ctx.state.saved.weather.place),
        onClick = ctx.onOpenLocation,
    )
    ChoiceRow(
        "units",
        stringResource(R.string.settings_units),
        options = listOf(
            Units.Metric to stringResource(R.string.settings_units_metric),
            Units.Imperial to stringResource(R.string.settings_units_imperial),
        ),
        selected = w.units,
        onSelect = { u -> vm.edit { it.copy(weather = it.weather.copy(units = u)) } },
    )
    val urlValid = SettingsDraft.isValidServiceUrl(w.apiUrl)
    SettingRow("weather_api_url", stringResource(R.string.settings_weather_url), below = {
        OutlinedTextField(
            value = w.apiUrl,
            onValueChange = { v -> vm.edit { it.copy(weather = it.weather.copy(apiUrl = v)) } },
            singleLine = true,
            isError = !urlValid,
            supportingText = if (urlValid) null else ({ Text(stringResource(R.string.settings_weather_url_invalid)) }),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = { vm.edit { it.copy(weather = it.weather.copy(apiUrl = Settings.Weather.DEFAULT_API_URL)) } },
                enabled = w.apiUrl != Settings.Weather.DEFAULT_API_URL,
            ) { Text(stringResource(R.string.settings_weather_url_reset)) }
        }
        Hint(stringResource(R.string.settings_weather_url_note))
    })
}

@Composable
private fun placeText(place: Place?): String {
    if (place == null) return stringResource(R.string.settings_location_not_set)
    val name = listOfNotNull(place.name, place.admin1, place.country).distinct().joinToString(", ")
    return stringResource(R.string.settings_location_value, name, SettingsFormat.coordinate(place.lat), SettingsFormat.coordinate(place.lon))
}

// ---------------------------------------------------------------- Schedule

@Composable
private fun ScheduleGroup(ctx: GroupContext) {
    val vm = ctx.vm
    val sch = ctx.state.draft.schedule
    fun set(transform: (Settings.Schedule) -> Settings.Schedule) = vm.edit { it.copy(schedule = transform(it.schedule)) }
    val activeTitle = stringResource(R.string.settings_active_hours)
    SettingRow(
        "active_hours",
        activeTitle,
        hint = if (sch.enabled) nextChangeText(sch, ctx.now) else stringResource(R.string.settings_active_hours_off),
        trailing = {
            Switch(
                checked = sch.enabled,
                onCheckedChange = { on -> set { it.copy(enabled = on) } },
                modifier = Modifier.semantics { contentDescription = activeTitle },
            )
        },
        below = if (!sch.enabled) null else ({
            val locale = LocalLocale.current.platformLocale
            DayOfWeek.entries.forEach { day ->
                DayRow(day.getDisplayName(TextStyle.FULL, locale), sch.days[day]) { w ->
                    set { it.copy(days = it.days + (day to w)) }
                }
            }
            TextButton(onClick = { set { s -> s.copy(days = DayOfWeek.entries.associateWith { s.days[DayOfWeek.MONDAY] }) } }) {
                Text(stringResource(R.string.settings_copy_monday))
            }
        }),
    )
    ChoiceRow(
        "inactive_mode",
        stringResource(R.string.settings_inactive_mode),
        options = listOf(
            InactiveMode.ScreenOff to stringResource(R.string.settings_screen_off),
            InactiveMode.Dimmed to stringResource(R.string.settings_dimmed),
        ),
        selected = sch.inactiveMode,
        onSelect = { m -> set { it.copy(inactiveMode = m) } },
    )
    if (sch.inactiveMode == InactiveMode.Dimmed) {
        SliderRow(
            "dim_level",
            stringResource(R.string.settings_dim_level),
            valueText = SettingsFormat.percent(sch.dimLevel),
            value = sch.dimLevel,
            range = SettingsLimits.DIM_LEVEL,
            steps = 0,
            onChange = { v -> set { it.copy(dimLevel = (v * 100).roundToInt() / 100f) } },
        )
    }
    val b = ctx.state.draft.display.brightness
    SettingRow("brightness", stringResource(R.string.settings_brightness), hint = stringResource(R.string.settings_brightness_hint), below = {
        Segmented(
            options = listOf(
                BrightnessKind.System to stringResource(R.string.settings_brightness_system),
                BrightnessKind.Manual to stringResource(R.string.settings_brightness_manual),
                BrightnessKind.Auto to stringResource(R.string.settings_brightness_auto),
            ),
            selected = BrightnessKind.of(b),
            onSelect = { k ->
                vm.setBrightness(
                    when (k) {
                        BrightnessKind.System -> Brightness.System
                        BrightnessKind.Manual -> Brightness.Manual(DEFAULT_MANUAL_LEVEL)
                        BrightnessKind.Auto -> Brightness.Auto
                    },
                )
            },
        )
        if (b is Brightness.Manual) {
            val title = stringResource(R.string.settings_brightness_level)
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Slider(
                    value = b.level,
                    onValueChange = { v -> vm.setBrightness(Brightness.Manual((v * 100).roundToInt() / 100f), store = false) },
                    onValueChangeFinished = { vm.setBrightness(vm.uiState.value.draft.display.brightness) },
                    valueRange = SettingsLimits.BRIGHTNESS,
                    modifier = Modifier.weight(1f).semantics { contentDescription = title },
                )
                Gap(12)
                Text(SettingsFormat.percent(b.level), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    })
    // Android 12+ may deny exact alarms (phones and tablets, 2026-12-20).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val allowed = ctx.state.exactAlarmsAllowed
        SettingRow(
            "exact_timing",
            stringResource(R.string.settings_exact_timing),
            hint = stringResource(if (allowed) R.string.settings_exact_allowed else R.string.settings_exact_not_allowed),
            trailing = {
                if (!allowed) {
                    Gap(16)
                    OutlinedButton(onClick = vm::openExactAlarmSettings, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.settings_exact_allow))
                    }
                }
            },
        )
    }
}

private enum class BrightnessKind {
    System, Manual, Auto;

    companion object {
        fun of(b: Brightness): BrightnessKind = when (b) {
            Brightness.System -> System
            is Brightness.Manual -> Manual
            Brightness.Auto -> Auto
        }
    }
}

@Composable
private fun nextChangeText(schedule: Settings.Schedule, now: ZonedDateTime): String {
    val next = ActiveHours.nextChange(schedule, now) ?: return stringResource(R.string.settings_active_never_changes)
    val locale = LocalLocale.current.platformLocale
    val text = next.format(DateTimeFormatter.ofPattern("EEE HH:mm", locale))
    return if (ActiveHours.isActive(schedule, now)) {
        stringResource(R.string.settings_turns_off_at, text)
    } else {
        stringResource(R.string.settings_turns_on_at, text)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayRow(name: String, window: ActiveWindow?, onChange: (ActiveWindow?) -> Unit) {
    var editing by remember { mutableStateOf<Boolean?>(null) } // true = start, false = end
    val times: @Composable () -> Unit = {
        if (window != null) {
            OutlinedButton(onClick = { editing = true }) { Text(SettingsFormat.time(window.start)) }
            Text("  –  ", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            OutlinedButton(onClick = { editing = false }) { Text(SettingsFormat.time(window.end)) }
        } else {
            Hint(stringResource(R.string.settings_day_off))
        }
    }
    val compact = LocalWindowSize.current.isCompact
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = if (compact) Modifier.weight(1f) else Modifier.width(180.dp),
        )
        Switch(
            checked = window != null,
            onCheckedChange = { on -> onChange(if (on) DEFAULT_WINDOW else null) },
            modifier = Modifier.semantics { contentDescription = name },
        )
        if (!compact) {
            Gap(16)
            times()
        }
    }
    if (compact && window != null) {
        // Phones: the times go on their own line under the day.
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) { times() }
    }
    val start = editing
    if (start != null && window != null) {
        val t = if (start) window.start else window.end
        val pickerState = rememberTimePickerState(initialHour = t.hour, initialMinute = t.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editing = null },
            confirmButton = {
                TextButton(onClick = {
                    val picked = LocalTime.of(pickerState.hour, pickerState.minute)
                    onChange(if (start) window.copy(start = picked) else window.copy(end = picked))
                    editing = null
                }) { Text(stringResource(R.string.settings_ok)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.settings_cancel)) } },
            text = { TimePicker(state = pickerState) },
        )
    }
}

// ---------------------------------------------------------------- System

@Composable
private fun SystemGroup(ctx: GroupContext) {
    val vm = ctx.vm
    val state = ctx.state
    val sys = state.draft.system
    FrameModeRow(sys.frameMode, state.frameModeActive, vm::setFrameMode)
    // Kiosk rows only in frame mode (phones and tablets, 2026-12-20).
    if (state.frameModeActive) KioskRows(ctx)
    // Root rows only with root, except Grant when the owner turned frame mode On.
    if (state.rootStatus == RootStatus.Granted || sys.frameMode == FrameMode.On) {
        SettingRow(
            "root_status",
            stringResource(R.string.settings_root),
            hint = stringResource(SystemStatus.rootText(state.rootStatus)) + rootHint(state.rootStatus),
            trailing = {
                if (state.rootProbing) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                if (state.rootStatus != RootStatus.Granted) {
                    Gap(8)
                    OutlinedButton(onClick = vm::grantRoot, enabled = !state.rootProbing) { Text(stringResource(R.string.settings_root_grant)) }
                }
            },
        )
    }
    val cacheSteps = SettingsCatalog.CACHE_STEPS
    val cacheIndex = SettingsCatalog.nearestStep(cacheSteps, sys.cacheMb)
    SliderRow(
        "cache_size",
        stringResource(R.string.settings_cache_size),
        valueText = SettingsFormat.megabytes(cacheSteps[cacheIndex]),
        value = cacheIndex.toFloat(),
        range = 0f..(cacheSteps.size - 1).toFloat(),
        steps = cacheSteps.size - 2,
        hint = stringResource(
            R.string.settings_cache_hint,
            state.cacheBytes?.let { SettingsFormat.bytes(it) } ?: stringResource(R.string.settings_unknown),
        ),
        onChange = { v -> vm.edit { it.copy(system = it.system.copy(cacheMb = cacheSteps[v.roundToInt()])) } },
    )
    ButtonRow(
        "clear_cache",
        stringResource(R.string.settings_clear_cache),
        buttonText = stringResource(R.string.settings_clear_cache),
        hint = if (state.message == SystemMessage.CacheCleared) stringResource(R.string.settings_cache_cleared) else null,
        onClick = vm::clearCache,
    )
    ButtonRow("open_android_settings", stringResource(R.string.settings_open_android), stringResource(R.string.settings_open), vm::openAndroidSettings)
    if (state.frameModeActive || state.isHome) {
        ButtonRow("open_home_chooser", stringResource(R.string.settings_open_home_chooser), stringResource(R.string.settings_open), vm::openHomeChooser)
    }
    val fileHint = fileMessage(state.message)
    ButtonRow(
        "export_settings",
        stringResource(R.string.settings_export),
        buttonText = stringResource(R.string.settings_export_button),
        hint = if (ctx.usePicker) {
            stringResource(R.string.settings_file_hint_picker)
        } else {
            stringResource(R.string.settings_file_hint, ctx.settingsFilePath)
        },
        onClick = { vm.showExportDialog(true) },
    )
    ButtonRow(
        "import_settings",
        stringResource(R.string.settings_import),
        buttonText = stringResource(R.string.settings_import_button),
        hint = fileHint,
        onClick = vm::import,
    )
    ButtonRow("view_log", stringResource(R.string.settings_view_log), stringResource(R.string.settings_open), ctx.onViewLog)
    if (ctx.isDebug) {
        ButtonRow("test_crash", stringResource(R.string.settings_test_crash), stringResource(R.string.settings_test_crash_button), vm::testCrash,
            hint = stringResource(R.string.settings_test_crash_hint))
    }
    ButtonRow(
        "exit",
        stringResource(R.string.settings_exit),
        buttonText = stringResource(R.string.settings_exit_button),
        hint = if (state.message == SystemMessage.ExitWhileHome) stringResource(R.string.settings_exit_home) else null,
        onClick = ctx.onExit,
    )
}

/** "Dedicated frame mode": Auto, On, Off, with whether it is active now. */
@Composable
private fun FrameModeRow(mode: FrameMode, active: Boolean, onSelect: (FrameMode) -> Unit) {
    val status = stringResource(if (active) R.string.settings_frame_mode_active else R.string.settings_frame_mode_inactive)
    ChoiceRow(
        "frame_mode",
        stringResource(R.string.settings_frame_mode),
        options = listOf(
            FrameMode.Auto to stringResource(R.string.settings_frame_mode_auto),
            FrameMode.On to stringResource(R.string.settings_frame_mode_on),
            FrameMode.Off to stringResource(R.string.settings_off),
        ),
        selected = mode,
        onSelect = onSelect,
        hint = if (mode == FrameMode.Auto) status + " · " + stringResource(R.string.settings_frame_mode_auto_hint) else status,
    )
}

/** Start on boot, autostart, boot delay, restart after crash, Use as Home: frame mode only. */
@Composable
private fun KioskRows(ctx: GroupContext) {
    val vm = ctx.vm
    val state = ctx.state
    val sys = state.draft.system
    SwitchRow("start_on_boot", stringResource(R.string.settings_start_on_boot), sys.startOnBoot, vm::setStartOnBoot)
    val ready = SystemStatus.autostartReady(state.canDrawOverlays, state.rootStatus)
    SettingRow(
        "autostart",
        stringResource(R.string.settings_autostart),
        hint = stringResource(SystemStatus.autostartText(ready)),
        trailing = {
            if (!ready) {
                OutlinedButton(onClick = vm::openOverlaySettings) { Text(stringResource(SystemStatus.overlayButtonText)) }
            }
        },
    )
    SliderRow(
        "boot_delay",
        stringResource(R.string.settings_boot_delay),
        valueText = stringResource(R.string.settings_seconds, sys.bootDelaySec),
        value = sys.bootDelaySec.toFloat(),
        range = 0f..60f,
        steps = 11,
        onChange = { v -> vm.edit { it.copy(system = it.system.copy(bootDelaySec = (v / 5).roundToInt() * 5)) } },
    )
    SwitchRow(
        "restart_after_crash",
        stringResource(R.string.settings_restart_after_crash),
        sys.restartAfterCrash,
        { on -> vm.edit { it.copy(system = it.system.copy(restartAfterCrash = on)) } },
    )
    val homeTitle = stringResource(R.string.settings_use_as_home)
    val homeLine = if (state.isHome) {
        stringResource(R.string.system_home_is_pframe)
    } else {
        stringResource(R.string.system_home_other, state.homeLabel ?: stringResource(R.string.system_home_none))
    }
    SettingRow("use_as_home", homeTitle, hint = homeLine, trailing = {
        if (state.homeBusy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        Gap(8)
        Switch(
            checked = state.saved.system.useAsHome,
            onCheckedChange = vm::setUseAsHome,
            enabled = !state.homeBusy,
            modifier = Modifier.semantics { contentDescription = homeTitle },
        )
    }, below = (state.message as? SystemMessage.HomeFailed)?.let { m ->
        {
            Hint(stringResource(R.string.settings_home_failed, failureText(m.failure)), color = MaterialTheme.colorScheme.error)
            if (m.chooserOpened) Hint(stringResource(SystemStatus.chooserHintText))
        }
    })
}

@Composable
private fun rootHint(status: RootStatus): String = when (status) {
    RootStatus.Denied -> " · " + stringResource(R.string.settings_root_denied_hint)
    RootStatus.Missing -> " · " + stringResource(R.string.settings_root_missing_hint)
    else -> ""
}

@Composable
private fun fileMessage(message: SystemMessage?): String? = when (message) {
    is SystemMessage.Exported -> stringResource(R.string.settings_exported, message.path)
    SystemMessage.ExportedDocument -> stringResource(R.string.settings_exported_document)
    SystemMessage.Imported -> stringResource(R.string.settings_imported)
    is SystemMessage.FileFailed -> if (message.failure == dev.maharshpatel.pframe.core.model.Failure.NotFound && message.path.isNotEmpty()) {
        stringResource(R.string.settings_file_missing, message.path)
    } else {
        stringResource(R.string.settings_file_failed, validationText(message.failure))
    }
    SystemMessage.StorageDenied -> stringResource(R.string.settings_storage_denied)
    else -> null
}

// ---------------------------------------------------------------- About

@Composable
private fun AboutGroup(ctx: GroupContext) {
    SettingRow("app_version", stringResource(R.string.settings_app_version), hint = ctx.appVersion)
    SettingRow(
        "immich_version",
        stringResource(R.string.settings_immich_version),
        hint = ctx.state.serverVersion?.toString() ?: stringResource(R.string.settings_immich_version_unknown),
    )
    SettingRow("device_id", stringResource(R.string.settings_device_id), hint = ctx.deviceId.ifEmpty { stringResource(R.string.settings_unknown) })
    SettingRow("licences", stringResource(R.string.settings_licences), below = {
        listOf(
            R.string.settings_licence_androidx,
            R.string.settings_licence_kotlin,
            R.string.settings_licence_coil,
            R.string.settings_licence_okhttp,
            R.string.settings_licence_open_meteo,
            R.string.overlays_icons_license,
            R.string.settings_licence_outfit,
        ).forEach {
            Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Default)
        }
    })
}

/** Default length of "Last N days". */
private const val DEFAULT_LAST_DAYS = 30
private const val MS_PER_DAY = 86_400_000L
private const val DEFAULT_MANUAL_LEVEL = 0.5f
private val DEFAULT_WINDOW = ActiveWindow(LocalTime.of(7, 0), LocalTime.of(22, 0))
private const val SCREEN_W = 1138
private const val SCREEN_H = 711
private const val PREVIEW_SCALE = 0.3f
