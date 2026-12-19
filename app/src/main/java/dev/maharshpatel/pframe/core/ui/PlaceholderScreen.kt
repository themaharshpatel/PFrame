package dev.maharshpatel.pframe.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * Placeholder for a screen whose feature is not built yet: shows [title] (the route) and an
 * optional [detail], centred. Each feature replaces its placeholder (F00 section 4).
 *
 * @param title route name, for example `slideshow`.
 * @param detail optional second line.
 * @param modifier modifier for the root.
 * @param content optional extra content under the text, for example debug buttons.
 */
@Composable
fun PlaceholderScreen(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    content: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("placeholder:$title"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

@FramePreview
@Composable
private fun PlaceholderScreenPreview() {
    PFrameTheme { PlaceholderScreen("slideshow", detail = "Placeholder") }
}
