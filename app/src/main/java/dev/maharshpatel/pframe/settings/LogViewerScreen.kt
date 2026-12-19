package dev.maharshpatel.pframe.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.app.Routes
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.ui.PlaceholderLinks
import dev.maharshpatel.pframe.core.ui.PlaceholderScreen

/**
 * Route `settings/logs` (F09, NFR-12): the last 500 lines of the rolling log, read with
 * `Log.file?.lastLines(500)` off the main thread.
 *
 * F00 placeholder; F09 replaces the body.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 */
@Composable
fun LogViewerScreen(container: AppContainer, navigator: Navigator) {
    PlaceholderScreen(Routes.LOGS, detail = stringResource(R.string.settings_logs_placeholder)) {
        PlaceholderLinks(listOf("back" to navigator::back))
    }
}
