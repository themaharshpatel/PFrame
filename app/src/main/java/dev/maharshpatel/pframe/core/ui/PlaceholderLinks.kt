package dev.maharshpatel.pframe.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A row of buttons for placeholder screens, so every route can be reached on the frame before
 * the real screens exist. Removed with the placeholders.
 *
 * @param links button label to click action, in order.
 */
@Composable
fun PlaceholderLinks(links: List<Pair<String, () -> Unit>>) {
    FlowRow(
        modifier = Modifier.padding(top = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        for ((label, action) in links) {
            OutlinedButton(onClick = action) { Text(label) }
        }
    }
}
