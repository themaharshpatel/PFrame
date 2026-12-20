package dev.maharshpatel.pframe.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.maharshpatel.pframe.core.ui.FramePreview
import dev.maharshpatel.pframe.core.ui.PFrameTheme
import dev.maharshpatel.pframe.pickers.SegmentLabel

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

/**
 * Segmented single choice of [options] (value to label). Takes the full width with
 * equal-width segments, so every label stays on one line (cosmetic pass 2026-12-20).
 */
@Composable
internal fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                modifier = Modifier.heightIn(min = 48.dp).semantics { role = Role.RadioButton },
            ) { SegmentLabel(label) }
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

/**
 * A row with a slider under the title and the current value on the right. While the thumb
 * is pressed or dragged, a bubble above it shows [valueText] too.
 */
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
        trailing = {
            Text(
                valueText,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        below = {
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val dragged by interaction.collectIsDraggedAsState()
            val colors = SliderDefaults.colors()
            val state = remember(steps, range) { SliderState(value, steps, range) }
            state.value = value
            Slider(
                state = state,
                onValueChange = onChange,
                onValueChangeFinished = onFinished,
                enabled = enabled,
                colors = colors,
                interactionSource = interaction,
                thumb = {
                    Box(contentAlignment = Alignment.Center) {
                        SliderDefaults.Thumb(interactionSource = interaction, colors = colors, enabled = enabled)
                        if (enabled && (pressed || dragged)) {
                            ValueBubble(valueText, Modifier.align(Alignment.TopCenter).above(BUBBLE_GAP))
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = title },
            )
        },
    )
}

/** The value bubble above a slider's thumb. */
@Composable
private fun ValueBubble(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onPrimary,
        maxLines = 1,
        modifier = modifier
            .testTag(SettingsTags.SLIDER_BUBBLE)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/**
 * Lays the element out at its own size but takes no space, centred horizontally on the
 * anchor point and [gap] above it, so the bubble neither moves the thumb nor is squeezed by it.
 */
private fun Modifier.above(gap: Dp): Modifier = layout { measurable, _ ->
    val placeable = measurable.measure(Constraints())
    layout(0, 0) { placeable.place(-placeable.width / 2, -placeable.height - gap.roundToPx()) }
}

private val BUBBLE_GAP = 8.dp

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

@FramePreview
@Composable
private fun SettingsControlsPreview() {
    PFrameTheme {
        Column(Modifier.background(MaterialTheme.colorScheme.background).padding(horizontal = 32.dp).width(794.dp)) {
            ChoiceRow("fit_mode", "Fit mode", listOf(1 to "Fit + blur", 2 to "Fill + crop"), selected = 1, onSelect = {})
            ChoiceRow(
                "text_color",
                "Text colour",
                listOf(1 to "White", 2 to "Auto"),
                selected = 2,
                onSelect = {},
                hint = "Auto picks a soft colour that stands out from the photo",
            )
            SliderRow("interval", "Interval", valueText = "45 s", value = 4f, range = 0f..9f, steps = 8, onChange = {})
        }
    }
}
