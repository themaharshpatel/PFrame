package dev.maharshpatel.pframe.pickers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.maharshpatel.pframe.R

/**
 * Single choice of [options] (value to label) that never wraps or cuts a label: equal-width
 * segments across the full width when every label fits its segment on one line, otherwise a
 * full-width dropdown (phones and tablets, 2026-12-20). On the frame every PFrame choice fits,
 * so it stays segmented as before.
 *
 * Shared by F10's Memories choice and F09's segmented rows.
 *
 * @param options value and label of each option, in order.
 * @param selected the selected value.
 * @param onSelect receives the chosen value.
 * @param modifier modifier for the root.
 * @param enabled false greys the control and ignores taps.
 * @param title accessibility name of the dropdown (the row title).
 * @param segmentRole semantics role of each segment.
 */
@Composable
fun <T> SegmentedChoice(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    title: String? = null,
    segmentRole: Role? = null,
) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val widest = remember(options, style, density) {
            options.maxOfOrNull { (_, label) -> measurer.measure(label, style, maxLines = 1).size.width } ?: 0
        }
        val needed = with(density) { widest + SEGMENT_OVERHEAD.roundToPx() }
        val fits = options.isEmpty() || !constraints.hasBoundedWidth || needed * options.size <= constraints.maxWidth
        if (fits) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { i, (value, label) ->
                    SegmentedButton(
                        selected = value == selected,
                        onClick = { onSelect(value) },
                        enabled = enabled,
                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(if (segmentRole != null) Modifier.semantics { role = segmentRole } else Modifier),
                    ) { SegmentLabel(label) }
                }
            }
        } else {
            ChoiceDropdown(options, selected, onSelect, enabled, title)
        }
    }
}

/** The dropdown form of [SegmentedChoice]: the selected label, a menu of every option. */
@Composable
private fun <T> ChoiceDropdown(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean,
    title: String?,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selected }?.second.orEmpty()
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(PickerTags.SEGMENT_DROPDOWN)
                .semantics {
                    role = Role.DropdownList
                    if (title != null) contentDescription = title
                    stateDescription = selectedLabel
                },
        ) {
            Text(
                selectedLabel,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).testTag(PickerTags.SEGMENT_LABEL),
            )
            Spacer(Modifier.width(8.dp))
            Icon(painterResource(R.drawable.pickers_arrow_drop_down), contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                    onClick = {
                        open = false
                        onSelect(value)
                    },
                    leadingIcon = {
                        Box(Modifier.width(24.dp)) {
                            if (value == selected) {
                                Icon(painterResource(R.drawable.pickers_check), contentDescription = stringResource(R.string.pickers_selected))
                            }
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag(PickerTags.segmentOption(label)),
                )
            }
        }
    }
}

/**
 * Space a segment needs besides its label: 12 dp padding each side, the 18 dp check icon of
 * the selected segment and its 8 dp gap, the border, and a little slack.
 */
private val SEGMENT_OVERHEAD = 60.dp
