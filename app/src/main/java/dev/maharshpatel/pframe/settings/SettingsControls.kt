package dev.maharshpatel.pframe.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Minimum row height; every tap target is at least 48 dp. */
private val ROW_MIN_HEIGHT = 64.dp

/** A group's section title. */
@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 24.dp, bottom = 4.dp),
    )
}

/** Secondary text under a row (at least 20 sp on settings screens). */
@Composable
internal fun Hint(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)
}

/**
 * One catalog row: a title (and optional hint) on the left, [trailing] on the right, and
 * [below] under it. Carries the row's test tag.
 */
@Composable
internal fun SettingRow(
    id: String,
    title: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    enabled: Boolean = true,
    trailing: @Composable RowScope.() -> Unit = {},
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().testTag(SettingsTags.row(id))) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = ROW_MIN_HEIGHT),
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                val color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                Text(title, style = MaterialTheme.typography.bodyLarge, color = color)
                if (hint != null) Hint(hint)
            }
            trailing()
        }
        if (below != null) {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), content = below)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
    }
}

/** A row with a switch. */
@Composable
internal fun SwitchRow(
    id: String,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    hint: String? = null,
    enabled: Boolean = true,
) {
    SettingRow(id = id, title = title, hint = hint, enabled = enabled, trailing = {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = title },
        )
    })
}

/** Segmented single choice of [options] (value to label). */
@Composable
internal fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.RadioButton },
            ) { Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}

/** A row with a segmented choice under the title. */
@Composable
internal fun <T> ChoiceRow(
    id: String,
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    hint: String? = null,
    enabled: Boolean = true,
) {
    SettingRow(id = id, title = title, hint = hint, enabled = enabled, below = {
        Segmented(options, selected, onSelect, enabled = enabled)
    })
}

/** A row with a slider under the title and the current value on the right. */
@Composable
internal fun SliderRow(
    id: String,
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit = {},
    hint: String? = null,
    enabled: Boolean = true,
) {
    SettingRow(
        id = id,
        title = title,
        hint = hint,
        enabled = enabled,
        trailing = { Text(valueText, style = MaterialTheme.typography.bodyLarge) },
        below = {
            Slider(
                value = value,
                onValueChange = onChange,
                onValueChangeFinished = onFinished,
                valueRange = range,
                steps = steps,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
            )
        },
    )
}

/** A row whose action is a button on the right. */
@Composable
internal fun ButtonRow(
    id: String,
    title: String,
    buttonText: String,
    onClick: () -> Unit,
    hint: String? = null,
    enabled: Boolean = true,
    primary: Boolean = false,
    below: (@Composable ColumnScope.() -> Unit)? = null,
) {
    SettingRow(id = id, title = title, hint = hint, trailing = {
        Spacer(Modifier.width(16.dp))
        if (primary) {
            Button(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) { Text(buttonText) }
        } else {
            OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = 48.dp)) { Text(buttonText) }
        }
    }, below = below)
}

/** Buttons in a row with even spacing. */
@Composable
internal fun ButtonBar(content: @Composable RowScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

/** Fixed gap. */
@Composable
internal fun Gap(size: Int = 8) = Spacer(Modifier.size(size.dp))
