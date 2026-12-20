package dev.maharshpatel.pframe.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.ui.AllScreensPreview
import dev.maharshpatel.pframe.core.ui.LocalWindowSize
import dev.maharshpatel.pframe.core.ui.PFrameTheme

/** Test tags of the setup screens. */
object SetupTags {
    /** "Add header" button. */
    const val ADD_HEADER = "setup:addHeader"

    /** Name field of header row [index]. */
    fun headerName(index: Int) = "setup:headerName:$index"

    /** Value field of header row [index]. */
    fun headerValue(index: Int) = "setup:headerValue:$index"

    /** Delete icon of header row [index]. */
    fun headerDelete(index: Int) = "setup:headerDelete:$index"

    /** Server URL field. */
    const val URL = "setup:url"

    /** API key field. */
    const val API_KEY = "setup:apiKey"

    /** Test connection button. */
    const val TEST = "setup:test"

    /** "Import settings" button. */
    const val IMPORT = "setup:import"

    /** Next button. */
    const val NEXT = "setup:next"

    /** Back button. */
    const val BACK = "setup:back"
}

/**
 * Header list editor (F08 section 2, CON-2): one row per header with a name field, a masked
 * value field with a show toggle and a delete icon, then "Add header". Names are checked live
 * with F01's rule; errors show under the fields. No presets.
 *
 * @param rows the rows.
 * @param onNameChange name of a row changed.
 * @param onValueChange value of a row changed.
 * @param onDelete delete icon of a row.
 * @param onAdd adds an empty row and returns its id; the editor focuses its name.
 * @param onDone Done on the last value field.
 * @param modifier modifier for the root column.
 */
@Composable
fun HeaderEditor(
    rows: List<HeaderRow>,
    onNameChange: (Long, String) -> Unit,
    onValueChange: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onAdd: () -> Long,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focusId by remember { mutableStateOf<Long?>(null) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (rows.isEmpty()) {
            Text(
                stringResource(R.string.setup_headers_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        rows.forEachIndexed { index, row ->
            key(row.id) {
                val requester = remember { FocusRequester() }
                if (row.id == focusId) {
                    LaunchedEffect(Unit) {
                        requester.requestFocus()
                        focusId = null
                    }
                }
                HeaderRowEditor(
                    index = index,
                    row = row,
                    problems = SetupRules.checkRow(row.name, row.value),
                    isLast = index == rows.lastIndex,
                    nameFocus = requester,
                    onNameChange = { onNameChange(row.id, it) },
                    onValueChange = { onValueChange(row.id, it) },
                    onDelete = { onDelete(row.id) },
                    onDone = onDone,
                )
            }
        }
        OutlinedButton(
            onClick = { focusId = onAdd() },
            modifier = Modifier.heightIn(min = 56.dp).testTag(SetupTags.ADD_HEADER),
        ) {
            Text(stringResource(R.string.setup_headers_add))
        }
    }
}

@Composable
private fun HeaderRowEditor(
    index: Int,
    row: HeaderRow,
    problems: RowProblems,
    isLast: Boolean,
    nameFocus: FocusRequester,
    onNameChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
) {
    var showValue by rememberSaveable(row.id) { mutableStateOf(false) }
    val name: @Composable (Modifier) -> Unit = { m ->
        OutlinedTextField(
            value = row.name,
            onValueChange = onNameChange,
            label = { Text(stringResource(R.string.setup_headers_name)) },
            singleLine = true,
            isError = problems.name != null,
            supportingText = problems.name?.let { { Text(it.resolve()) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next, autoCorrectEnabled = false),
            modifier = m.focusRequester(nameFocus).testTag(SetupTags.headerName(index)),
        )
    }
    val value: @Composable (Modifier) -> Unit = { m ->
        OutlinedTextField(
            value = row.value,
            onValueChange = onValueChange,
            label = { Text(stringResource(R.string.setup_headers_value)) },
            singleLine = true,
            isError = problems.value != null,
            supportingText = problems.value?.let { { Text(it.resolve()) } },
            visualTransformation = if (showValue) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = if (isLast) ImeAction.Done else ImeAction.Next,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            trailingIcon = { ShowToggle(showValue) { showValue = !showValue } },
            modifier = m.testTag(SetupTags.headerValue(index)),
        )
    }
    val delete: @Composable (Modifier) -> Unit = { m ->
        IconButton(onClick = onDelete, modifier = m.testTag(SetupTags.headerDelete(index))) {
            Icon(painterResource(R.drawable.setup_delete), contentDescription = stringResource(R.string.setup_headers_delete))
        }
    }
    if (LocalWindowSize.current.isCompact) {
        // Phones: name and value get the full width, the delete icon sits beside the name.
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                name(Modifier.weight(1f))
                delete(Modifier.padding(top = 8.dp))
            }
            value(Modifier.fillMaxWidth())
        }
    } else {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            name(Modifier.weight(1f))
            value(Modifier.weight(1.4f))
            delete(Modifier.padding(top = 8.dp))
        }
    }
}

/** Eye icon that shows or hides a secret field (48 dp target). */
@Composable
internal fun ShowToggle(shown: Boolean, onToggle: () -> Unit) {
    IconButton(onClick = onToggle) {
        Icon(
            painterResource(if (shown) R.drawable.setup_visibility_off else R.drawable.setup_visibility),
            contentDescription = stringResource(if (shown) R.string.setup_key_hide else R.string.setup_key_show),
        )
    }
}

/** Resolves a [UiText] with the current resources. */
@Composable
internal fun UiText.resolve(): String = stringResource(id, *args.toTypedArray())

@AllScreensPreview
@Composable
private fun HeaderEditorPreview() {
    PFrameTheme {
        HeaderEditor(
            rows = listOf(HeaderRow(1, "X-Gate-Id", "abc"), HeaderRow(2, "bad name", ""), HeaderRow(3, "X-Token", "")),
            onNameChange = { _, _ -> },
            onValueChange = { _, _ -> },
            onDelete = {},
            onAdd = { 4 },
            onDone = {},
        )
    }
}
