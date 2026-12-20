package dev.maharshpatel.pframe.pickers

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.core.model.Failure

/** Test tags of the pickers and the sources panel. */
object PickerTags {
    /** Search field. */
    const val SEARCH = "pickers:search"

    /** Done button. */
    const val DONE = "pickers:done"

    /** Back button. */
    const val BACK = "pickers:back"

    /** A skeleton row while loading. */
    const val SKELETON = "pickers:skeleton"

    /** Retry button of a load error. */
    const val RETRY = "pickers:retry"

    /** The live match line. */
    const val MATCH_LINE = "pickers:matchLine"

    /** Retry icon of the match line. */
    const val MATCH_RETRY = "pickers:matchRetry"

    /** Row or grid cell of item [id]. */
    fun row(id: String) = "pickers:row:$id"

    /** Chip of selected item [id]. */
    fun chip(id: String) = "pickers:chip:$id"

    /** Close icon of the chip of [id]. */
    fun chipRemove(id: String) = "pickers:chipRemove:$id"
}

/** Thumbnails are requested at this size in px (F10 section 5). */
internal const val THUMBNAIL_PX = 160

/**
 * Cover or face image through the shared Coil [imageLoader], over a grey box that also stands
 * in when [url] is null or fails.
 */
@Composable
internal fun PickerImage(url: String?, imageLoader: ImageLoader, size: Dp, shape: Shape) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        if (url != null) {
            val context = LocalPlatformContext.current
            AsyncImage(
                model = ImageRequest.Builder(context).data(url).size(THUMBNAIL_PX).build(),
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Title row: Back, title, Done. */
@Composable
internal fun PickerTopBar(title: String, onBack: () -> Unit, onDone: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = onBack, modifier = Modifier.testTag(PickerTags.BACK)) {
            Text(stringResource(R.string.pickers_back), style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.size(16.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onDone, modifier = Modifier.testTag(PickerTags.DONE)) {
            Text(stringResource(R.string.pickers_done), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Search box filtering as the owner types. */
@Composable
internal fun PickerSearchField(query: String, placeholder: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(painterResource(R.drawable.pickers_search), contentDescription = null) },
        textStyle = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(PickerTags.SEARCH),
    )
}

/** Selected items as removable chips in one horizontal row. */
@Composable
internal fun PickerChips(chips: List<PickerChip>, onRemove: (String) -> Unit) {
    if (chips.isEmpty()) return
    val missing = stringResource(R.string.pickers_missing_item)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        items(chips, key = { it.id }) { chip ->
            val name = chip.name ?: missing
            val removeLabel = stringResource(R.string.pickers_remove, name)
            InputChip(
                selected = true,
                onClick = { onRemove(chip.id) },
                label = { Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1) },
                trailingIcon = {
                    Icon(
                        painterResource(R.drawable.pickers_close),
                        contentDescription = removeLabel,
                        modifier = Modifier
                            .size(InputChipDefaults.IconSize)
                            .clickable { onRemove(chip.id) }
                            .testTag(PickerTags.chipRemove(chip.id)),
                    )
                },
                modifier = Modifier.testTag(PickerTags.chip(chip.id)),
            )
        }
    }
}

/** Eight grey placeholder rows for the first load (F10 section 5). */
@Composable
internal fun SkeletonRows() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
        repeat(SKELETON_ROWS) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ROW_HEIGHT)
                    .testTag(PickerTags.SKELETON),
            ) {
                Box(
                    Modifier
                        .size(THUMB_SIZE)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.size(16.dp))
                Box(
                    Modifier
                        .size(width = 320.dp, height = 24.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        }
    }
}

/** Load error: the F08 text for [failure] and a Retry button. */
@Composable
internal fun PickerError(failure: Failure, onRetry: () -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp),
    ) {
        Text(failureText(failure), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        Button(onClick = onRetry, modifier = Modifier.testTag(PickerTags.RETRY)) {
            Text(stringResource(R.string.pickers_retry), style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** A centred grey message such as "No albums on the server.". */
@Composable
internal fun PickerMessage(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(vertical = 32.dp),
    )
}

/** The F08 error text of [failure] (F08 section 3 table). */
@Composable
fun failureText(failure: Failure): String = when (failure) {
    is Failure.Unreachable -> stringResource(R.string.pickers_error_unreachable)
    is Failure.Tls -> stringResource(R.string.pickers_error_tls)
    Failure.Timeout -> stringResource(R.string.pickers_error_timeout)
    is Failure.RejectedBeforeImmich -> stringResource(R.string.pickers_error_rejected)
    Failure.InvalidApiKey -> stringResource(R.string.pickers_error_api_key)
    is Failure.MissingPermission ->
        stringResource(R.string.pickers_error_permission, failure.permission ?: failure.endpoint)
    is Failure.ServerTooOld ->
        stringResource(R.string.pickers_error_too_old, failure.found.toString(), failure.required.toString())
    is Failure.BadResponse -> stringResource(R.string.pickers_error_other, failure.detail)
    is Failure.Server -> stringResource(R.string.pickers_error_other, "HTTP ${failure.httpCode}")
    Failure.NotFound -> stringResource(R.string.pickers_error_other, "HTTP 404")
    Failure.RootUnavailable -> stringResource(R.string.pickers_error_other, "root")
    is Failure.Unknown ->
        stringResource(R.string.pickers_error_other, failure.cause?.javaClass?.simpleName ?: "unknown")
}

internal const val SKELETON_ROWS = 8
internal val ROW_HEIGHT = 72.dp
internal val THUMB_SIZE = 56.dp
