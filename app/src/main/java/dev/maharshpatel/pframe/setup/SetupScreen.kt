package dev.maharshpatel.pframe.setup

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.maharshpatel.pframe.R
import dev.maharshpatel.pframe.app.AppContainer
import dev.maharshpatel.pframe.app.Routes
import dev.maharshpatel.pframe.core.contracts.Navigator
import dev.maharshpatel.pframe.core.ui.PlaceholderLinks
import dev.maharshpatel.pframe.core.ui.PlaceholderScreen

/**
 * Route `setup` (F08): the first-run flow. F08 hosts its steps (`setup/welcome` and so on)
 * in its own nested `NavHost` inside this composable. Opens pickers with
 * [Navigator.toAlbumPicker] and reads their results from [Navigator.photosResults].
 *
 * F00 placeholder; F08 replaces the body.
 *
 * @param container app dependencies, read only to build the ViewModel.
 * @param navigator navigation for this screen.
 */
@Composable
fun SetupScreen(container: AppContainer, navigator: Navigator) {
    PlaceholderScreen(Routes.SETUP, detail = stringResource(R.string.setup_placeholder)) {
        PlaceholderLinks(listOf("slideshow" to navigator::toSlideshow, "settings" to navigator::toSettings))
    }
}
